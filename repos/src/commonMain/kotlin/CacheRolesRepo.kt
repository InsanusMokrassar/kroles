package dev.inmo.kroles.repos

import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kslog.common.e
import dev.inmo.kslog.common.logger
import dev.inmo.micro_utils.coroutines.*
import dev.inmo.micro_utils.pagination.Pagination
import dev.inmo.micro_utils.pagination.PaginationResult
import dev.inmo.micro_utils.pagination.utils.paginate
import dev.inmo.micro_utils.repos.cache.CacheRepo
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Serves reads from a snapshot of `originalRepo`'s direct grants and their transitive closure.
 * Construction queues the first refresh asynchronously. Await [invalidate] before relying on
 * initial reads, and keep `scope` active for the lifetime of this cache.
 *
 * Writes delegate to `originalRepo`. A `true` result waits for a refresh before returning.
 * A partial batch returning `false` has no such guarantee. Events from `originalRepo` also
 * trigger refreshes and are forwarded after the snapshot is rebuilt. Concurrent requests
 * can share a single refresh.
 *
 * The hierarchy must be acyclic. [GraphNode.allChildren] and [GraphNode.allParents] recurse
 * without cycle detection. Refresh failures are logged and retried under the write lock.
 * Persistent failures can block readers and callers waiting for a refresh.
 *
 * @param originalRepo the underlying repository this cache decorates and delegates writes to
 * @param scope coroutine scope used for the background cache-update job and event subscriptions
 * @param locker read/write lock protecting the cached state
 * @param onIdentifierRemovedFlow Identifiers whose cached direct grants should be revoked through
 * the backing repository, subject to its write policy.
 */
class CacheRolesRepo(
    private val originalRepo: RolesRepo,
    scope: CoroutineScope,
    private val locker: SmartRWLocker,
    private val onIdentifierRemovedFlow: Flow<BaseRolSubjectDirectIdentifier> = emptyFlow()
) : RolesRepo, CacheRepo {
    private val directSubjectRoles = mutableMapOf<BaseRoleSubject, MutableSet<BaseRole>>()
    private var currentTree: Map<BaseRoleSubject, Set<BaseRole>> = emptyMap()
    private var currentTreeLists: Map<BaseRoleSubject, List<BaseRole>> = emptyMap()
    private var currentRootNodesBySubject: Map<BaseRoleSubject, GraphNode<BaseRoleSubject>> = emptyMap()
    private var directRolesBySubjects: Map<BaseRoleSubject, List<BaseRole>> = emptyMap()
    private var directRolesSubjects: Map<BaseRole, List<BaseRoleSubject>> = emptyMap()
    private var rolesSubjects: Map<BaseRole, List<BaseRoleSubject>> = emptyMap()
    private var rolesBySubjects: Map<BaseRoleSubject, List<BaseRole>> = emptyMap()
//    private val customRoles = mutableListOf<BaseRole>()
//    private val allSubjectRoles = mutableMapOf<RoleSubject, Set<BaseRole>>()
//    private val directRoleSubjects = mutableMapOf<Role, MutableSet<RoleSubject>>()

    private val _roleIncluded = MutableSharedFlow<Pair<BaseRoleSubject, BaseRole>>()
    override val roleIncluded: Flow<Pair<BaseRoleSubject, BaseRole>> = _roleIncluded.asSharedFlow()

    private val _roleExcluded = MutableSharedFlow<Pair<BaseRoleSubject, BaseRole>>()
    override val roleExcluded: Flow<Pair<BaseRoleSubject, BaseRole>> = _roleExcluded.asSharedFlow()

    private val _roleCreated = MutableSharedFlow<BaseRole>()
    override val roleCreated: Flow<BaseRole> = _roleCreated.asSharedFlow()
    private val _roleRemoved = MutableSharedFlow<BaseRole>()
    override val roleRemoved: Flow<BaseRole> = _roleRemoved.asSharedFlow()
    private val updatesQueue = Channel<CompletableJob>(UNLIMITED)
    private val updatesJob = scope.launchSafelyWithoutExceptions {
        for (updateRequested in updatesQueue) {
            val pendingDeferreds = mutableListOf(updateRequested)
            do {
                pendingDeferreds.add(updatesQueue.tryReceive().getOrNull() ?: break)
            } while (currentCoroutineContext().isActive)
            locker.withWriteLock {
                try {
                    fullUpdate()

                    pendingDeferreds.forEach {
                        runCatchingLogging { it.complete() }
                    }
                } catch (e: Throwable) {
                    this@CacheRolesRepo.logger.e(e) { "Unable to update roles cache" }
                }
            }
        }
    }
    private suspend fun fullUpdate() {
        while (currentCoroutineContext().isActive) {
            try {
                currentTreeLists = originalRepo.getAll()
                currentTree = currentTreeLists.mapValues { it.value.toSet() }
                currentRootNodesBySubject = buildRolesNodesGraph(currentTree)

                val newDirectRolesSubjects = mutableMapOf<BaseRole, List<BaseRoleSubject>>()
                val newRolesSubjects = mutableMapOf<BaseRole, List<BaseRoleSubject>>()
                val newRolesBySubjects = mutableMapOf<BaseRoleSubject, List<BaseRole>>()
                val newDirectRolesBySubjects = mutableMapOf<BaseRoleSubject, List<BaseRole>>()
                currentRootNodesBySubject.forEach { (subject, node) ->
                    val subjectAsRole = (subject as? BaseRoleSubject.OtherRole) ?.role
                    subjectAsRole ?.let {
                        newDirectRolesSubjects[it] = node.parents.map { it.value }
                        newRolesSubjects[it] = node.allParents.map { it.value }
                    }
                    newRolesBySubjects[subject] = node.allChildren.mapNotNull { (it.value as? BaseRoleSubject.OtherRole) ?.role }
                    newDirectRolesBySubjects[subject] = node.children.mapNotNull { (it.value as? BaseRoleSubject.OtherRole) ?.role }
                }
                directRolesSubjects = newDirectRolesSubjects.toMap()
                rolesSubjects = newRolesSubjects.toMap()
                rolesBySubjects = newRolesBySubjects.toMap()
                directRolesBySubjects = newDirectRolesBySubjects.toMap()
                return
            } catch (e: Throwable) {
                this@CacheRolesRepo.logger.e(e) { "Unable to update roles cache" }
            }
        }
    }

    private fun requestUpdateCache(): Job {
        val deferred = Job()

        updatesQueue.trySend(deferred)

        return deferred
    }

    init {
        val initDeferred = requestUpdateCache()
        scope.launchSafelyWithoutExceptions {
            initDeferred.join()
            directSubjectRoles.filter { it.key is BaseRoleSubject.Direct }.map { (subject, roles) ->
                roles.forEach {
                    _roleIncluded.emit(subject to it)
                }
            }
        }

        originalRepo.roleIncluded.subscribeSafelyWithoutExceptions(scope) { (subject, role) ->
            requestUpdateCache().join()
            _roleIncluded.emit(subject to role)
        }
        originalRepo.roleExcluded.subscribeSafelyWithoutExceptions(scope) { (subject, role) ->
            requestUpdateCache().join()
            _roleExcluded.emit(subject to role)
        }
        originalRepo.roleCreated.subscribeSafelyWithoutExceptions(scope) { role ->
            requestUpdateCache().join()
            _roleCreated.emit(role)
        }
        originalRepo.roleRemoved.subscribeSafelyWithoutExceptions(scope) { role ->
            requestUpdateCache().join()
            _roleRemoved.emit(role)
        }
        onIdentifierRemovedFlow.subscribeSafelyWithoutExceptions(scope) {
            val subject = BaseRoleSubject.Direct(it)
            getDirectRoles(subject).forEach { role ->
                excludeDirect(subject, role)
            }
        }
    }

    override suspend fun getDirectSubjects(role: BaseRole): List<BaseRoleSubject> {
        return locker.withReadAcquire {
            directRolesSubjects[role] ?: emptyList()
        }
    }

    override suspend fun getDirectRoles(subject: BaseRoleSubject): List<BaseRole> {
        return locker.withReadAcquire {
            directRolesBySubjects[subject] ?: emptyList()
        }
    }

    /** Returns a snapshot of the backing repository's direct grants, without inherited roles. */
    override suspend fun getAll(): Map<BaseRoleSubject, List<BaseRole>> {
        return locker.withReadAcquire {
            currentTreeLists.toMap()
        }
    }

    /** Pages over all role nodes, including roles appearing only as grant values. */
    override suspend fun getAllRolesByPagination(pagination: Pagination, reversed: Boolean): PaginationResult<BaseRole> {
        return locker.withReadAcquire {
            rolesSubjects.keys
        }.paginate(pagination, reversed)
    }

    override suspend fun getAllRoles(subject: BaseRoleSubject): List<BaseRole> {
        return locker.withReadAcquire {
            rolesBySubjects[subject] ?: emptyList()
        }
    }

    /** Pages over all graph nodes, including role subjects with no outgoing grants. */
    override suspend fun getAllSubjectsByPagination(
        pagination: Pagination,
        reversed: Boolean
    ): PaginationResult<BaseRoleSubject> {
        return locker.withReadAcquire {
            directRolesBySubjects.keys.paginate(pagination, reversed)
        }
    }

    /** Checks for [role] among [subject]'s direct and inherited grants in the snapshot. */
    override suspend fun contains(subject: BaseRoleSubject, role: BaseRole): Boolean {
        return getAllRoles(subject).contains(role)
    }

    /** Checks for any of [roles] among [subject]'s direct and inherited grants in the snapshot. */
    override suspend fun containsAny(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean {
        return getAllRoles(subject).any { it in roles }
    }

    override suspend fun includeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean {
        val included = locker.withWriteLock {
            originalRepo.includeDirect(subject, role)
        }

        if (included) {
            requestUpdateCache().join()
        }

        return included
    }

    override suspend fun includeDirect(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean {
        val included = locker.withWriteLock {
            originalRepo.includeDirect(subject, roles)
        }

        if (included) {
            requestUpdateCache().join()
        }

        return included
    }

    override suspend fun excludeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean {
        val excluded = locker.withWriteLock {
            originalRepo.excludeDirect(subject, role)
        }

        if (excluded) {
            requestUpdateCache().join()
        }

        return excluded
    }

    override suspend fun excludeDirect(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean {
        val excluded = locker.withWriteLock {
            originalRepo.excludeDirect(subject, roles)
        }

        if (excluded) {
            requestUpdateCache().join()
        }

        return excluded
    }

    override suspend fun modifyDirect(subject: BaseRoleSubject, toExclude: List<BaseRole>, toInclude: List<BaseRole>): Boolean {
        val modified = locker.withWriteLock {
            originalRepo.modifyDirect(subject, toExclude, toInclude)
        }

        if (modified) {
            requestUpdateCache().join()
        }

        return modified
    }

    override suspend fun createRole(newRole: BaseRole): Boolean {
        val created = locker.withWriteLock {
            originalRepo.createRole(newRole)
        }

        if (created) {
            requestUpdateCache().join()
        }

        return created
    }

    override suspend fun removeRole(role: BaseRole): Boolean {
        val removed = locker.withWriteLock {
            originalRepo.removeRole(role)
        }

        if (removed) {
            requestUpdateCache().join()
        }

        return removed
    }

    /**
     * Returns direct and indirect holders of a role, including intermediate role subjects.
     * A direct [subject] has no parents in the graph and returns an empty set.
     */
    override suspend fun getAllSubjectsByPagination(subject: BaseRoleSubject): Set<BaseRoleSubject> {
        return locker.withReadAcquire {
            when (subject) {
                is BaseRoleSubject.Direct -> emptySet()
                is BaseRoleSubject.OtherRole -> rolesSubjects[subject.role] ?.toSet() ?: emptySet()
            }
        }
    }

    /**
     * Requests a full reload from [ReadRolesRepo.getAll] and suspends until the refresh completes.
     * Use after changes that bypass the backing repository's event flows. This requires an active
     * cache worker and can stay suspended if its scope has been cancelled.
     */
    override suspend fun invalidate() {
        requestUpdateCache().join()
    }
}