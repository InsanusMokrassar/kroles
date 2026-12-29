package dev.inmo.kroles.roles.rwm

import dev.inmo.kroles.roles.BaseRole


/**
 * Passes each [BaseRole] to [accessCheck] until a role passes. A combined checker must pass
 * on one role. Flags from different roles are never merged.
 *
 * @return `false` for an empty list or when all roles fail the check.
 */
suspend fun List<BaseRole>.isAccessAllowed(
    accessCheck: AccessChecker
): Boolean = any { accessCheck.check(it) }

/**
 * Tests [accessCheck] on the [RWMRole.AccessRights] of roles matching both [prefix] and [identifier].
 * Roles without an identifier are skipped.
 */
suspend fun List<BaseRole>.isIdentifierAllowed(
    prefix: String,
    identifier: RWMRole.Identifier,
    accessCheck: RightsChecker
): Boolean {
    val checker = AccessChecker.RWM(prefix = prefix, identifier = identifier) * AccessChecker.RWMRightsOnly(accessCheck)
    return isAccessAllowed(checker)
}

/**
 * Matches [prefix] and [identifier] exactly and accepts a role if all its flags occur in [requiredAccess].
 * For example, `"rw"` accepts a read-only role. See [RightsChecker.Default].
 */
suspend fun List<BaseRole>.isIdentifierAllowed(
    prefix: String,
    identifier: RWMRole.Identifier,
    requiredAccess: String
): Boolean {
    return isAccessAllowed(AccessChecker.RWM(prefix, RWMRole.AccessRights(requiredAccess), identifier))
}

/**
 * Matches [prefix] and [identifier] exactly and allows only the flags enabled by [read], [write]
 * and [manage]. To require a flag even when others are present, pass a [RightsChecker] predicate.
 */
suspend fun List<BaseRole>.isIdentifierAllowed(
    prefix: String,
    identifier: RWMRole.Identifier,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false
): Boolean {
    return isAccessAllowed(AccessChecker.RWM(prefix, read, write, manage, identifier))
}

/**
 * Tests [accessCheck] on the [RWMRole.AccessRights] of roles matching [prefix].
 * A single scoped grant can pass. Use [isIdentifierAllowed] to check a particular identifier.
 */
suspend fun List<BaseRole>.isAccessAllowed(
    prefix: String,
    accessCheck: RightsChecker
): Boolean {
    val checker = AccessChecker.RWM(prefix = prefix) * AccessChecker.RWMRightsOnly(accessCheck)
    return isAccessAllowed(checker)
}

/**
 * Accepts a role with [prefix] and any identifier if all its flags occur in [requiredAccess].
 * For example, `"r"` rejects a role with `rw`. Use `RightsChecker { it.r }` to require read access.
 */
suspend fun List<BaseRole>.isAccessAllowed(
    prefix: String,
    requiredAccess: String
): Boolean {
    return isAccessAllowed(AccessChecker.RWM(prefix, RWMRole.AccessRights(requiredAccess)))
}

/**
 * Accepts a role with [prefix] and any identifier if its flags are a subset of those enabled by
 * [read], [write] and [manage]. With all flags false only roles with no recognized flags pass.
 */
suspend fun List<BaseRole>.isAccessAllowed(
    prefix: String,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false
): Boolean {
    return isAccessAllowed(AccessChecker.RWM(prefix, read, write, manage))
}

/**
 * Collects identifiers for roles matching [prefix]. Calls [accessCheck] with the raw rights
 * string and stops at the first accepted role without an identifier.
 *
 * @return `null` for an unscoped match, an empty list for no matches, or the identifiers
 * in encounter order, including duplicates.
 */
suspend fun List<BaseRole>.getAllowedIdentifiers(
    prefix: String,
    accessCheck: RightsChecker
): List<RWMRole.Identifier>? {
    return mapNotNull {
        val rmw = it.rwmRoleOrNull()?.takeIf { it.prefix == prefix } ?: return@mapNotNull null
        rmw.takeIf { accessCheck(rmw.rightsString) } ?.let { it.identifier ?: return null }
    }
}

/**
 * Collects identifiers for roles with [prefix] whose flags are a subset of [requiredAccess].
 *
 * @return `null` for an unscoped match or the list of matching identifiers, possibly empty.
 */
suspend fun List<BaseRole>.getAllowedIdentifiers(
    prefix: String,
    requiredAccess: String
): List<RWMRole.Identifier>? = getAllowedIdentifiers(prefix, RightsChecker(requiredAccess))

/**
 * Collects identifiers for roles with [prefix] containing only flags enabled by [read], [write] and [manage].
 *
 * @return `null` for an unscoped match or the list of matching identifiers, possibly empty.
 */
suspend fun List<BaseRole>.getAllowedIdentifiers(
    prefix: String,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false,
): List<RWMRole.Identifier>? = getAllowedIdentifiers(prefix, RightsChecker(read, write, manage))


/**
 * For a parseable RWM [role], matches its prefix and optional identifier and checks whether a
 * stored role's flags are a subset of its flags. An absent identifier allows any identifier.
 * Other roles use exact [BaseRole] equality. Use `role in roles` for exact membership in all cases.
 */
suspend fun List<BaseRole>.includesBaseRole(role: BaseRole): Boolean {
    return role.rwmRoleOrNull()?.let {
        val identifier = it.identifier
        if (identifier == null) {
            isAccessAllowed(
                prefix = it.prefix,
                read = it.readAccess,
                write = it.writeAccess,
                manage = it.manageAccess
            )
        } else {
            isIdentifierAllowed(
                prefix = it.prefix,
                identifier = identifier,
                read = it.readAccess,
                write = it.writeAccess,
                manage = it.manageAccess
            )
        }
    } ?: contains(role)
}
