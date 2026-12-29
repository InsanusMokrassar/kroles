package dev.inmo.kroles.repos.ktor.repos.ktor.server

import dev.inmo.kroles.repos.*
import dev.inmo.kroles.roles.rwm.AccessChecker
import dev.inmo.kroles.roles.rwm.RWMRole
import dev.inmo.kroles.roles.rwm.RightsChecker
import dev.inmo.kroles.roles.rwm.rwmRoleOrNull
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*

/**
 * Tests [accessChecker] against the direct and inherited roles of [subject]. Resolve [subject]
 * from the authenticated caller before invoking this helper.
 *
 * @return `true` without sending a response if any one role passes. Otherwise sends [statusCode]
 * (default `204 No Content`) and returns `false`. Exit the route handler on `false`.
 */
suspend fun ApplicationCall.isAccessAllowedOrStatus(
    repo: ReadRolesRepo,
    subject: BaseRoleSubject,
    accessChecker: AccessChecker,
    statusCode: HttpStatusCode = HttpStatusCode.NoContent
): Boolean {
    val result = repo.isAccessAllowed(subject, accessChecker)

    if (!result) {
        respond(statusCode)
    }

    return result
}

/**
 * Tests [accessChecker] on the rights of [subject]'s effective roles with the exact [prefix] and
 * [identifier]. Unscoped roles are skipped. Pass the rights predicate as a trailing lambda.
 *
 * @return `true` on success, or `false` after sending [statusCode].
 */
suspend fun ApplicationCall.isIdentifierAllowedOrStatus(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    statusCode: HttpStatusCode = HttpStatusCode.NoContent,
    accessChecker: RightsChecker
): Boolean = isAccessAllowedOrStatus(
    repo = repo,
    subject = subject,
    accessChecker = AccessChecker.RWM(prefix = prefix, identifier = identifier) * AccessChecker.RWMRightsOnly(accessChecker),
    statusCode = statusCode
)

/**
 * Overload of [isIdentifierAllowedOrStatus] taking the [rightsChecker] before the [statusCode].
 *
 * @return `true` on success, or `false` after sending [statusCode].
 */
suspend fun ApplicationCall.isIdentifierAllowedOrStatus(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    rightsChecker: RightsChecker,
    statusCode: HttpStatusCode = HttpStatusCode.NoContent
): Boolean = isIdentifierAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    identifier = identifier,
    statusCode = statusCode,
    accessChecker = rightsChecker
)

/**
 * Accepts an effective role matching [prefix] and [identifier] when its flags are a subset of
 * [requiredRights]. For example, `"rw"` accepts a read-only role. See [RightsChecker.Default].
 *
 * @return `true` on success, or `false` after sending [statusCode].
 */
suspend fun ApplicationCall.isIdentifierAllowedOrStatus(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    requiredRights: String,
    statusCode: HttpStatusCode = HttpStatusCode.NoContent
): Boolean = isIdentifierAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    identifier = identifier,
    rightsChecker = RightsChecker(requiredRights),
    statusCode = statusCode
)

/**
 * Convenience form of [isIdentifierAllowedOrStatus] that responds with `NoContent` when [subject] is
 * not allowed on [identifier] under [prefix] for the given [rightsChecker].
 *
 * @return `true` on success, or `false` after sending `204 No Content`.
 */
suspend fun ApplicationCall.isIdentifierAllowedOrNoContent(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    rightsChecker: RightsChecker
): Boolean = isIdentifierAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    identifier = identifier,
    rightsChecker = rightsChecker
)

/**
 * Matches [prefix] and [identifier] exactly and accepts roles whose flags are a subset of
 * [requiredRights]. Responds with `NoContent` when access is denied.
 *
 * @return `true` on success, or `false` after sending `204 No Content`.
 */
suspend fun ApplicationCall.isIdentifierAllowedOrNoContent(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    requiredRights: String
): Boolean = isIdentifierAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    identifier = identifier,
    requiredRights = requiredRights
)

/**
 * Matches [prefix] and [identifier] exactly and allows only flags enabled by [read], [manage]
 * and [write]. Use a [RightsChecker] predicate to require particular flags.
 *
 * @return `true` on success, or `false` after sending `204 No Content`.
 */
suspend fun ApplicationCall.isIdentifierAllowedOrNoContent(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    identifier: RWMRole.Identifier,
    read: Boolean = false,
    manage: Boolean = false,
    write: Boolean = false
): Boolean = isIdentifierAllowedOrNoContent(
    repo = repo,
    prefix = prefix,
    subject = subject,
    identifier = identifier,
    rightsChecker = RightsChecker(
        read = read,
        write = write,
        manage = manage
    ),
)


/**
 * Tests [rightsChecker] on each effective role of [subject] matching [prefix] until one passes.
 * A scoped grant can pass. Use [isIdentifierAllowedOrStatus] for a specific resource.
 *
 * @return `true` on success, or `false` after sending [statusCode].
 */
suspend fun ApplicationCall.isAccessAllowedOrStatus(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    statusCode: HttpStatusCode = HttpStatusCode.NoContent,
    rightsChecker: RightsChecker
): Boolean = isAccessAllowedOrStatus(
    repo = repo,
    subject = subject,
    accessChecker = AccessChecker.RWM(prefix = prefix) * AccessChecker.RWMRightsOnly(rightsChecker),
    statusCode = statusCode
)

/**
 * Accepts any role under [prefix] whose flags are a subset of [requiredRights].
 * Defaults to `405 Method Not Allowed` on denial. To require a flag even on roles with
 * additional flags, pass a predicate such as `RightsChecker { it.r }`.
 *
 * @return `true` on success, or `false` after sending [statusCode].
 */
suspend fun ApplicationCall.isAccessAllowedOrStatus(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    requiredRights: String,
    statusCode: HttpStatusCode = HttpStatusCode.MethodNotAllowed
): Boolean = isAccessAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    statusCode = statusCode,
    rightsChecker = RightsChecker(requiredRights)
)

/**
 * Convenience form of [isAccessAllowedOrStatus] that responds with `MethodNotAllowed` when [subject]
 * has no access under [prefix] for the given [rightsChecker].
 *
 * @return `true` on success, or `false` after sending `405 Method Not Allowed`.
 */
suspend fun ApplicationCall.isAccessAllowedOrRespondNotAllowed(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    rightsChecker: RightsChecker
): Boolean = isAccessAllowedOrStatus(
    repo = repo,
    prefix = prefix,
    subject = subject,
    statusCode = HttpStatusCode.MethodNotAllowed,
    rightsChecker = rightsChecker
)

/**
 * Accepts any role under [prefix] whose flags are a subset of [requiredRights].
 * Responds with `MethodNotAllowed` when access is denied.
 *
 * @return `true` on success, or `false` after sending `405 Method Not Allowed`.
 */
suspend fun ApplicationCall.isAccessAllowedOrRespondNotAllowed(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    requiredRights: String,
): Boolean = isAccessAllowedOrRespondNotAllowed(
    repo = repo,
    prefix = prefix,
    subject = subject,
    rightsChecker = RightsChecker(requiredRights)
)

/**
 * Checks roles under [prefix] using [RightsChecker.Default] and responds with `MethodNotAllowed`
 * on denial. This overload currently passes [write] as the manage flag and [manage] as the
 * write flag. Use an explicit [RightsChecker] such as `RightsChecker { it.w }` to require write access.
 *
 * @return `true` on success, or `false` after sending `405 Method Not Allowed`.
 */
suspend fun ApplicationCall.isAccessAllowedOrRespondNotAllowed(
    repo: ReadRolesRepo,
    prefix: String,
    subject: BaseRoleSubject,
    read: Boolean = false,
    manage: Boolean = false,
    write: Boolean = false
): Boolean = isAccessAllowedOrRespondNotAllowed(
    repo = repo,
    prefix = prefix,
    subject = subject,
    rightsChecker = RightsChecker(
        read = read,
        manage = write,
        write = manage
    )
)

