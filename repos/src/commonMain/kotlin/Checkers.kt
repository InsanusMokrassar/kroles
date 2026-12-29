package dev.inmo.kroles.repos

import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kroles.roles.rwm.*


/**
 * Applies [accessCheck] to each direct or inherited [BaseRole] of [subject] until one passes.
 * All parts of a combined checker must be evaluated against the same role.
 *
 * @return `false` when [subject] has no roles or every role fails the check.
 */
suspend fun ReadRolesRepo.isAccessAllowed(
    subject: BaseRoleSubject,
    accessCheck: AccessChecker
): Boolean = getAllRoles(subject).isAccessAllowed(accessCheck)

/**
 * Checks [accessCheck] against the rights of an effective role of [subject] with the exact
 * [prefix] and [identifier]. Unscoped roles cannot satisfy this check.
 */
suspend fun ReadRolesRepo.isIdentifierAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    identifier: RWMRole.Identifier,
    accessCheck: RightsChecker
): Boolean = getAllRoles(subject).isIdentifierAllowed(
    prefix = prefix,
    identifier = identifier,
    accessCheck = accessCheck,
)

/**
 * Matches an effective role of [subject] with the exact [prefix] and [identifier] if its flags
 * are a subset of [requiredAccess]. For example, `"rw"` accepts a read-only role.
 */
suspend fun ReadRolesRepo.isIdentifierAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    identifier: RWMRole.Identifier,
    requiredAccess: String
): Boolean = getAllRoles(subject).isIdentifierAllowed(
    prefix = prefix,
    identifier = identifier,
    requiredAccess = requiredAccess,
)

/**
 * Matches an effective role of [subject] with the exact [prefix] and [identifier] if all
 * its flags are enabled by [read], [write] and [manage]. See [RightsChecker.Default].
 */
suspend fun ReadRolesRepo.isIdentifierAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    identifier: RWMRole.Identifier,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false
): Boolean = getAllRoles(subject).isIdentifierAllowed(
    prefix = prefix,
    identifier = identifier,
    read = read,
    write = write,
    manage = manage
)

/**
 * Tests [accessCheck] on the rights of [subject]'s effective roles with [prefix].
 * A scoped grant can pass. Use [isIdentifierAllowed] for a particular identifier.
 */
suspend fun ReadRolesRepo.isAccessAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    accessCheck: RightsChecker
): Boolean = getAllRoles(subject).isAccessAllowed(prefix = prefix, accessCheck = accessCheck)

/**
 * Matches any effective role of [subject] with [prefix] whose flags are a subset of [requiredAccess].
 * To require read access even on roles with additional flags, pass `RightsChecker { it.r }`.
 */
suspend fun ReadRolesRepo.isAccessAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    requiredAccess: String
): Boolean = getAllRoles(subject).isAccessAllowed(prefix = prefix, requiredAccess = requiredAccess)

/**
 * Matches any effective role of [subject] with [prefix] whose flags are a subset of those enabled
 * by [read], [write] and [manage]. The role's identifier is ignored.
 */
suspend fun ReadRolesRepo.isAccessAllowed(
    subject: BaseRoleSubject,
    prefix: String,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false
): Boolean = getAllRoles(subject).isAccessAllowed(prefix = prefix, read = read, write = write, manage = manage)

/**
 * Checks the raw rights strings of [subject]'s effective roles under [prefix] with [accessCheck].
 *
 * @return `null` if an unscoped role passes, an empty list if none pass, or matching identifiers
 * in encounter order. Different roles can contribute the same identifier.
 */
suspend fun ReadRolesRepo.getAllowedIdentifiers(
    subject: BaseRoleSubject,
    prefix: String,
    accessCheck: RightsChecker
): List<RWMRole.Identifier>? = getAllRoles(subject).getAllowedIdentifiers(prefix = prefix, accessCheck = accessCheck)

/**
 * Collects identifiers from [subject]'s effective roles with [prefix] whose flags are a subset of [requiredAccess].
 *
 * @return `null` for an unscoped match or the list of matching identifiers, possibly empty.
 */
suspend fun ReadRolesRepo.getAllowedIdentifiers(
    subject: BaseRoleSubject,
    prefix: String,
    requiredAccess: String
): List<RWMRole.Identifier>? = getAllRoles(subject).getAllowedIdentifiers(
    prefix = prefix,
    requiredAccess = requiredAccess
)

/**
 * Collects identifiers from [subject]'s effective roles with [prefix] containing only flags enabled
 * by [read], [write] and [manage].
 *
 * @return `null` for an unscoped match or the list of matching identifiers, possibly empty.
 */
suspend fun ReadRolesRepo.getAllowedIdentifiers(
    subject: BaseRoleSubject,
    prefix: String,
    read: Boolean = false,
    write: Boolean = false,
    manage: Boolean = false,
): List<RWMRole.Identifier>? = getAllRoles(subject).getAllowedIdentifiers(
    prefix = prefix,
    read = read,
    write = write,
    manage = manage
)


/**
 * Matches [role] against [subject]'s direct and inherited roles. For an RWM role, checks its
 * prefix, optional identifier and whether its flags contain the stored role's flags.
 * Other roles use exact equality. Use `role in getAllRoles(subject)` for literal membership.
 */
suspend fun ReadRolesRepo.includesBaseRole(subject: BaseRoleSubject, role: BaseRole): Boolean = getAllRoles(subject).includesBaseRole(
    role = role
)
