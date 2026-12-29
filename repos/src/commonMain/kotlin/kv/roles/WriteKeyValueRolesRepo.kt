package dev.inmo.kroles.repos.kv.roles

import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.ReadProtectedRolesRepo
import dev.inmo.kroles.repos.WriteRolesRepo
import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kslog.common.KSLog
import dev.inmo.kslog.common.TagLogger
import dev.inmo.kslog.common.w
import dev.inmo.micro_utils.pagination.utils.doForAllWithNextPaging
import dev.inmo.micro_utils.repos.KeyValuesRepo
import dev.inmo.micro_utils.repos.MapsReposDefaultMutableSharedFlow
import dev.inmo.micro_utils.repos.add
import dev.inmo.micro_utils.repos.pagination.maxPagePagination
import dev.inmo.micro_utils.repos.remove
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Mutating [WriteRolesRepo] implementation backed by a key-value store.
 *
 * Checks `protectedRolesRepo` before individual grants and revocations. A denial or a failure
 * accessing `keyValuesRepo` is logged and reported as `false`. Exceptions from the policy
 * check in [includeDirect] or [excludeDirect] can propagate. [removeRole] bypasses this policy.
 * Only operations through this adapter publish its events.
 *
 * @param keyValuesRepo Underlying key-values store mapping each subject to the roles granted to it.
 * @param protectedRolesRepo Direct grant and revocation policy. The default permits both.
 * @param logger Logger used to report protection denials and store failures.
 */
class WriteKeyValueRolesRepo(
    private val keyValuesRepo: KeyValuesRepo<BaseRoleSubject, BaseRole>,
    private val protectedRolesRepo: ReadProtectedRolesRepo = ReadProtectedRolesRepo.AlwaysUnprotected,
    private val logger: KSLog = TagLogger("WriteKeyValueRolesRepo")
) : WriteRolesRepo {
    private val _roleIncluded = MapsReposDefaultMutableSharedFlow<Pair<BaseRoleSubject, BaseRole>>()
    /** Emits each (subject, role) pair when a role is successfully granted to a subject. */
    override val roleIncluded: Flow<Pair<BaseRoleSubject, BaseRole>> = _roleIncluded.asSharedFlow()
    private val _roleExcluded = MapsReposDefaultMutableSharedFlow<Pair<BaseRoleSubject, BaseRole>>()
    /** Emits each successful revocation request, even when the grant was already absent. */
    override val roleExcluded: Flow<Pair<BaseRoleSubject, BaseRole>> = _roleExcluded.asSharedFlow()
    private val _roleCreated = MapsReposDefaultMutableSharedFlow<BaseRole>()
    /** Emits each role when it is successfully created (registered). */
    override val roleCreated: Flow<BaseRole> = _roleCreated.asSharedFlow()
    private val _roleRemoved = MapsReposDefaultMutableSharedFlow<BaseRole>()
    /** Emits each role when it is successfully removed. */
    override val roleRemoved: Flow<BaseRole> = _roleRemoved.asSharedFlow()

    /**
     * Grants [role] to [subject] directly.
     *
     * Refuses (and logs) if inclusion is not allowed by `protectedRolesRepo`. Does nothing if the
     * role is already present. On success emits to [roleIncluded].
     *
     * @return true if the role was newly added, false if it was denied, already present, or the
     * store operation failed.
     */
    override suspend fun includeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean {
        if (!protectedRolesRepo.allowInclude(subject)) {
            logger.w { "Unable to include role \"$role\" to the subject \"$subject\" (protected)" }
            return false
        }

        return runCatching {
            if (keyValuesRepo.contains(subject, role)) {
                false
            } else {
                keyValuesRepo.add(
                    subject,
                    role
                )
                true
            }
        }.getOrElse {
            logger.w(it) { "Unable to include role \"$role\" to the subject \"$subject\"" }
            false
        }.also {
            if (it) {
                _roleIncluded.emit(subject to role)
            }
        }
    }

    /**
     * Revokes [role] from [subject] directly.
     *
     * Refuses (and logs) if exclusion is not allowed by `protectedRolesRepo`. On success emits to
     * [roleExcluded].
     *
     * @return `true` if the storage call completed, even when the grant was absent.
     * Returns `false` on denial or storage failure.
     */
    override suspend fun excludeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean {
        if (!protectedRolesRepo.allowExclude(subject)) {
            logger.w { "Unable to exclude role \"$role\" to the subject \"$subject\" (protected)" }
            return false
        }

        return runCatching {
            keyValuesRepo.remove(
                subject,
                role
            )
            true
        }.getOrElse {
            logger.w(it) { "Unable to exclude role \"$role\" to the subject \"$subject\"" }
            false
        }.also {
            if (it) {
                _roleExcluded.emit(subject to role)
            }
        }
    }

    /**
     * Registers [newRole] as a known role.
     *
     * Grants [BaseRole.EMPTY] to the role subject via [includeDirect]. The marker is visible
     * in direct and inherited queries. Success emits [roleIncluded] for the marker followed by
     * [roleCreated] for [newRole]. A role can receive grants before registration.
     *
     * @return true if the role was newly registered, false if it already existed or the operation
     * failed.
     */
    override suspend fun createRole(newRole: BaseRole): Boolean {
        return runCatching {
            val registered = keyValuesRepo.contains(
                BaseRoleSubject(newRole),
                BaseRole.EMPTY
            )
            if (registered) {
                false
            } else {
                includeDirect(BaseRoleSubject.OtherRole(newRole), BaseRole.EMPTY)
            }
        }.getOrElse {
            logger.w(it) { "Unable to create role \"$newRole\"" }
            false
        }.also {
            if (it) {
                _roleCreated.emit(newRole)
            }
        }
    }

    /**
     * Removes [role] entirely.
     *
     * Clears the role subject's own grants and removes [role] from the holders found in the store.
     * These writes bypass `protectedRolesRepo` and can partially succeed. On success the adapter
     * emits [roleRemoved] without separate [roleExcluded] events.
     *
     * @return `true` if the storage calls completed, even for an unknown role, or `false` on failure.
     */
    override suspend fun removeRole(role: BaseRole): Boolean {
        return runCatching {
            val subject = BaseRoleSubject.OtherRole(role)

            val subjectsWithRole = mutableListOf<BaseRoleSubject>()

            val pagination = keyValuesRepo.maxPagePagination()

            doForAllWithNextPaging(pagination) {
                keyValuesRepo.keys(role, pagination).also { keysPagination ->
                    subjectsWithRole.addAll(keysPagination.results)
                }
            }

            val roleList = listOf(role)

            keyValuesRepo.clear(subject)
            keyValuesRepo.remove(subjectsWithRole.associateWith { roleList })
            true
        }.getOrElse {
            logger.w(it) { "Unable to remove role \"$role\"" }
            false
        }.also {
            if (it) {
                _roleRemoved.emit(role)
            }
        }
    }
}