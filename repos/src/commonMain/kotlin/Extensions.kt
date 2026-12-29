package dev.inmo.kroles.repos

import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kroles.roles.rwm.RWMRole
import dev.inmo.kroles.roles.rwm.rwmRoleOrNull
import dev.inmo.micro_utils.common.diff


/**
 * Returns the identifiers of direct subjects holding [role] directly or through inherited grants.
 * Intermediate role subjects are filtered out.
 */
suspend fun ReadRolesRepo.getDirects(
    role: BaseRole
): List<BaseRolSubjectDirectIdentifier> = getAllSubjectsByPagination(BaseRoleSubject(role)).mapNotNull { (it as? BaseRoleSubject.Direct) ?.identifier }
/**
 * Returns all roles effectively held by the given [role] acting as a subject.
 */
suspend fun ReadRolesRepo.getAllRoles(role: BaseRole): List<BaseRole> = getAllRoles(BaseRoleSubject.OtherRole(role))
/**
 * Returns all roles effectively held by the direct subject with the given [identifier].
 */
suspend fun ReadRolesRepo.getAllRoles(identifier: BaseRolSubjectDirectIdentifier): List<BaseRole> = getAllRoles(BaseRoleSubject.Direct(identifier))
/**
 * Checks [role] against all direct and inherited roles of [identifier], even when the
 * repository's subject-based [ReadRolesRepo.contains] checks direct grants only.
 */
suspend fun ReadRolesRepo.contains(
    identifier: BaseRolSubjectDirectIdentifier,
    role: BaseRole
): Boolean = getAllRoles(BaseRoleSubject(identifier)).contains(role)
/**
 * Delegates to [ReadRolesRepo.containsAny] for the direct subject with [identifier].
 * The key-value adapter checks only direct grants. [CacheRolesRepo] includes inherited grants.
 */
suspend fun ReadRolesRepo.containsAny(
    identifier: BaseRolSubjectDirectIdentifier,
    roles: List<BaseRole>
): Boolean = containsAny(BaseRoleSubject.Direct(identifier), roles)


/**
 * Adjusts [subject]'s existing direct RWM grants by prefix and identifier. For each matching
 * grant, removes the flags in [toExclude] before adding those in [toInclude]. A null identifier
 * matches only an unscoped grant. Removing every flag can leave a role with empty rights.
 *
 * New prefix and identifier combinations are ignored. To grant a new role, pass [RWMRole.role]
 * to [WriteRolesRepo.includeDirect]. Reading the current grants and writing the difference
 * are separate operations.
 *
 * @return The result of [WriteRolesRepo.modifyDirect], which may be true for an empty difference.
 */
suspend fun RolesRepo.modifyDirect(subject: BaseRoleSubject, toExclude: List<RWMRole>, toInclude: List<RWMRole>): Boolean {
    val toExcludeByPrefix = toExclude.groupBy { it.prefix }
    val toIncludeByPrefix = toInclude.groupBy { it.prefix }
    val changesByPrefixes: Map<String, (RWMRole) -> RWMRole?> = (toExcludeByPrefix.keys + toIncludeByPrefix.keys).toSet().associateWith {
        val toExcludeByIdentifier = toExcludeByPrefix[it] ?.groupBy { it.identifier } ?: emptyMap()
        val toIncludeByIdentifier = toIncludeByPrefix[it] ?.groupBy { it.identifier } ?: emptyMap()


        return@associateWith {
            val identifier = it.identifier
            val afterExclude = toExcludeByIdentifier[identifier] ?.fold(it.rights) { rights, role ->
                rights - role.rights
            } ?: it.rights
            val resultRights = toIncludeByIdentifier[identifier] ?.fold(afterExclude) { rights, role ->
                rights + role.rights
            } ?: afterExclude

            RWMRole(it.prefix, resultRights, it.identifier)
        }
    }

    val directRoles = getDirectRoles(subject)

    val newDirectRoles = directRoles.mapNotNull {
        val rwm = it.rwmRoleOrNull() ?: return@mapNotNull it
        (changesByPrefixes[rwm.prefix] ?: return@mapNotNull it).invoke(rwm) ?.role
    }

    val diff = directRoles.sortedBy { it.plain }.diff(newDirectRoles.sortedBy { it.plain })

    return modifyDirect(
        subject,
        toExclude = diff.removed.map { it.value },
        toInclude = diff.added.map { it.value }
    )
}


/**
 * Removes flags from [subject]'s existing direct grants matching [rwmRoles] by prefix and identifier.
 * Returns the result of [modifyDirect]. A grant with no remaining flags can still be stored.
 */
suspend fun RolesRepo.excludeDirect(subject: BaseRoleSubject, rwmRoles: List<RWMRole>): Boolean {
    return modifyDirect(subject, toExclude = rwmRoles, toInclude = emptyList())
}


/**
 * Subtracts [rwmRole]'s flags from matching direct grants of [subject] and returns the update result.
 * To revoke the whole grant, pass its exact [BaseRole] to [WriteRolesRepo.excludeDirect].
 */
suspend fun RolesRepo.excludeDirect(subject: BaseRoleSubject, rwmRole: RWMRole): Boolean {
    return excludeDirect(subject, listOf(rwmRole))
}


/**
 * Adds flags to [subject]'s existing direct grants matching [rwmRoles] by prefix and identifier.
 * Returns the result of [modifyDirect], even if no grants match.
 */
suspend fun RolesRepo.includeDirect(subject: BaseRoleSubject, rwmRoles: List<RWMRole>): Boolean {
    return modifyDirect(subject, toExclude = emptyList(), toInclude = rwmRoles)
}


/**
 * Adds [rwmRole]'s flags to matching direct grants of [subject] and returns the update result.
 * For an initial grant, pass [RWMRole.role] to [WriteRolesRepo.includeDirect].
 */
suspend fun RolesRepo.includeDirect(subject: BaseRoleSubject, rwmRole: RWMRole): Boolean {
    return includeDirect(subject, listOf(rwmRole))
}
