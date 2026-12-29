package dev.inmo.kroles.repos

import dev.inmo.kroles.roles.BaseRole
import dev.inmo.micro_utils.pagination.Pagination
import dev.inmo.micro_utils.pagination.PaginationResult
import dev.inmo.micro_utils.pagination.utils.getAllByWithNextPaging
import kotlinx.coroutines.flow.Flow


/**
 * Queries direct grants and follows role inheritance in either direction.
 * Use [getDirectRoles] for immediate grants and `getAllRoles(subject)` for effective roles.
 * The membership shortcuts [contains] and [containsAny] depend on the implementation.
 */
interface ReadRolesRepo {
    /**
     * Returns the subjects that are granted the given [role] directly (without traversing the hierarchy).
     */
    suspend fun getDirectSubjects(role: BaseRole): List<BaseRoleSubject>
    /**
     * Returns the roles granted to the given [subject] directly (without traversing the hierarchy).
     */
    suspend fun getDirectRoles(subject: BaseRoleSubject): List<BaseRole>
    /**
     * Returns the whole mapping of every subject to the list of roles directly granted to it.
     */
    suspend fun getAll(): Map<BaseRoleSubject, List<BaseRole>>
    /**
     * Returns the distinct direct and inherited roles of [subject]. The default traversal expands
     * each granted role as a [BaseRoleSubject.OtherRole] and tracks visited roles to handle cycles.
     * The subject role itself is included only if reachable through grants.
     */
    suspend fun getAllRoles(subject: BaseRoleSubject): List<BaseRole> = when (subject) {
        is BaseRoleSubject.OtherRole -> {
            val toCheck = linkedSetOf<BaseRole>()
            val roles = mutableSetOf<BaseRole>()
            toCheck.addAll(getDirectRoles(subject))
            roles.addAll(toCheck)

            while (toCheck.isNotEmpty()) {
                val current = toCheck.first()
                roles.add(current)

                toCheck.addAll(
                    getDirectRoles(BaseRoleSubject.OtherRole(current)).filter {
                        it !in roles
                    }
                )

                toCheck.remove(current)
            }

            roles.toList()
        }
        is BaseRoleSubject.Direct -> {
            val roles = getDirectRoles(subject)
            roles.flatMap {
                getAllRoles(BaseRoleSubject.OtherRole(it)) + it
            }.distinct()
        }
    }
    /**
     * Follows grants backwards from a role to its direct and indirect holders.
     * Use [getDirects] to keep only concrete identifiers.
     *
     * @return A set including intermediate role subjects. For a direct [subject], the default
     * implementation returns that subject alone and [CacheRolesRepo] returns an empty set.
     */
    suspend fun getAllSubjectsByPagination(subject: BaseRoleSubject): Set<BaseRoleSubject> {
        val visitedSubjects = mutableSetOf<BaseRoleSubject>()
        val subjectsToVisit = mutableListOf<BaseRoleSubject>(subject)
        while (subjectsToVisit.isNotEmpty()) {
            when (val current = subjectsToVisit.removeFirst()) {
                is BaseRoleSubject.OtherRole -> {
                    val directSubjects = getDirectSubjects(current.role)
                    directSubjects.forEach {
                        if (visitedSubjects.add(it)) {
                            subjectsToVisit.add(it)
                        }
                    }
                }
                is BaseRoleSubject.Direct -> visitedSubjects.add(current)
            }
        }
        return visitedSubjects.toSet()
    }
    /**
     * Returns a page of known roles, optionally [reversed]. The key-value adapter lists roles
     * used as subject keys. [CacheRolesRepo] also lists roles appearing only as grant values.
     */
    suspend fun getAllRolesByPagination(pagination: Pagination, reversed: Boolean = false): PaginationResult<BaseRole>
    /**
     * Iterates over every page of [getAllRolesByPagination] to list roles across the repository.
     * Use the overload taking a subject for that subject's effective roles.
     */
    suspend fun getAllRoles() = getAllByWithNextPaging {
        getAllRolesByPagination(it)
    }
    /**
     * Returns a page of all known subjects according to the given [pagination], optionally [reversed].
     */
    suspend fun getAllSubjectsByPagination(pagination: Pagination, reversed: Boolean = false): PaginationResult<BaseRoleSubject>
    /**
     * Tests [subject] for [role]. The key-value adapter checks direct grants only.
     * [CacheRolesRepo] includes inherited grants. Use `role in getAllRoles(subject)`
     * for an exact check including inheritance across implementations.
     */
    suspend fun contains(subject: BaseRoleSubject, role: BaseRole): Boolean
    /**
     * Tests [subject] for any of [roles] using the same membership rules as [contains].
     * Use `getAllRoles(subject).any { it in roles }` to include inherited grants consistently.
     */
    suspend fun containsAny(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean
}


/**
 * Changes direct grants and publishes operation events. A successful operation can leave the
 * stored grants unchanged. Implementations define how duplicate grants and missing roles are handled.
 */
interface WriteRolesRepo {
    /**
     * Emits a subject/role pair whenever a role is directly granted to a subject.
     */
    val roleIncluded: Flow<Pair<BaseRoleSubject, BaseRole>>
    /**
     * Emits the subject and role reported by a direct revocation. The key-value adapter can
     * report a successful revocation even when the grant was absent.
     */
    val roleExcluded: Flow<Pair<BaseRoleSubject, BaseRole>>
    /**
     * Emits a role whenever a new role is created.
     */
    val roleCreated: Flow<BaseRole>
    /**
     * Emits a role whenever a role is removed.
     */
    val roleRemoved: Flow<BaseRole>

    /**
     * Grants [role] directly to [subject].
     *
     * @return Whether the repository accepted the grant. The key-value adapter rejects duplicates.
     */
    suspend fun includeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean
    /**
     * Revokes the direct grant of [role] to [subject]. Inherited grants can still provide the role.
     *
     * @return Whether the repository reports success, even if the grant was already absent.
     */
    suspend fun excludeDirect(subject: BaseRoleSubject, role: BaseRole): Boolean
    /**
     * Registers [newRole]. The key-value adapter registers a role by granting [BaseRole.EMPTY]
     * to its role subject. This marker can appear in queries.
     *
     * @return Whether registration succeeded.
     */
    suspend fun createRole(newRole: BaseRole): Boolean
    /**
     * Requests removal of [role]. Implementations may remove its grants without emitting
     * a separate [roleExcluded] event for each holder.
     *
     * @return Whether the repository reports success.
     */
    suspend fun removeRole(role: BaseRole): Boolean

    /**
     * Grants [roles] to [subject]. The default implementation continues after a `false` result.
     *
     * @return `true` if every grant succeeds or [roles] is empty. Earlier grants are retained on failure.
     */
    suspend fun includeDirect(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean {
        return roles.map {
            includeDirect(subject, it)
        }.all { it }
    }
    /**
     * Revokes [roles] from [subject]. The default implementation continues after a `false` result.
     *
     * @return `true` if every revocation succeeds or [roles] is empty. Earlier revocations are retained on failure.
     */
    suspend fun excludeDirect(subject: BaseRoleSubject, roles: List<BaseRole>): Boolean {
        return roles.map {
            excludeDirect(subject, it)
        }.all { it }
    }
    /**
     * Changes direct grants for [subject]. The default implementation processes [toExclude] first
     * and skips [toInclude] if exclusion returns `false`. It does not roll back partial changes.
     *
     * @return `true` if both operations succeed.
     */
    suspend fun modifyDirect(subject: BaseRoleSubject, toExclude: List<BaseRole>, toInclude: List<BaseRole>): Boolean {
        return excludeDirect(subject, toExclude) && includeDirect(subject, toInclude)
    }
}

/**
 * Full roles repository combining the read ([ReadRolesRepo]) and write ([WriteRolesRepo]) sides.
 */
interface RolesRepo : ReadRolesRepo, WriteRolesRepo
