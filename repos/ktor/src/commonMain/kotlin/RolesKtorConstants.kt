package dev.inmo.kroles.repos.repos.ktor

import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.roles.BaseRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Relative paths, query parameter names and serializable request bodies for the roles API.
 *
 * Direct grant changes use the wrappers below. Role creation and removal take a [BaseRole]
 * as the body. All write endpoints return the repository's Boolean result. Client and server
 * must agree on how [BaseRoleSubject] variants are encoded for HTTP and WebSockets.
 */
object RolesKtorConstants {
    /**
     * Serializer for a list of subjects, used when reading/writing collections of
     * [dev.inmo.kroles.repos.BaseRoleSubject] values over the wire.
     */
    val RoleSubjectsSerializer = ListSerializer(BaseRoleSubject.serializer())

    /**
     * Body for [IncludeDirectPathPart] and [ExcludeDirectPathPart].
     *
     * @property subject Direct identifier or role receiving the change.
     * @property role Exact role to grant or revoke.
     */
    @Serializable
    data class IncludeExcludeWrapper(
        val subject: BaseRoleSubject,
        val role: BaseRole
    )

    /**
     * Body for [IncludeDirectsPathPart] and [ExcludeDirectsPathPart].
     *
     * @property subject Direct identifier or role receiving the changes.
     * @property roles Direct grants to add or revoke in one request.
     */
    @Serializable
    data class IncludesExcludesWrapper(
        val subject: BaseRoleSubject,
        val roles: List<BaseRole>
    )

    /**
     * Body for [ModifyDirectPathPart]. The default repository implementation processes exclusions
     * first and skips inclusions if exclusion fails. A single request does not guarantee atomicity.
     *
     * @property subject Direct identifier or role receiving the changes.
     * @property toExclude Direct grants to revoke.
     * @property toInclude Direct grants to add.
     */
    @Serializable
    data class ModifyWrapper(
        val subject: BaseRoleSubject,
        val toExclude: List<BaseRole>,
        val toInclude: List<BaseRole>
    )

    /** Default root path part under which the roles API routes are registered. */
    const val DefaultRolesRootPathPart = "roles"

    /** Carries the full [BaseRole.plain] value. Repeat the parameter for [ContainsAnyPathPart]. */
    const val RoleQueryParameterName = "role"
    /** Query-parameter name carrying a direct subject identifier. */
    const val SubjectIdentifierQueryParameterName = "subject_identifier"
    /** Role subject parameter. The server prefers this over [SubjectIdentifierQueryParameterName]. */
    const val SubjectRoleQueryParameterName = "subject_role"

    /** Path part for retrieving the direct subjects of a role. */
    const val GetDirectSubjectsPathPart = "getSubjectsByRole"
    /** Path part for retrieving the direct roles of a subject. */
    const val GetDirectRolesPathPart = "getDirectSubjectRoles"
    /** Path for all direct grants. The server returns a map and the client expects a list of pairs. */
    const val GetAllPathPart = "getAll"
    /** Path part for retrieving all roles of a subject (direct and inherited). */
    const val GetAllRolesPathPart = "getAllRoles"
    /** Path part for retrieving all roles as a pagination page. */
    const val GetAllRolesByPaginationPathPart = "getRolesPage"
    /** Path part for retrieving all subjects as a pagination page. */
    const val GetAllSubjectsRolesByPaginationPathPart = "getSubjects"
    /** Path part for checking whether a subject contains a role. */
    const val ContainsPathPart = "contains"
    /** Path part for checking whether a subject contains any of several roles. */
    const val ContainsAnyPathPart = "containsAny"

    /** Path part for directly including a single role into a subject. */
    const val IncludeDirectPathPart = "includeDirect"
    /** Path part for directly including several roles into a subject. */
    const val IncludeDirectsPathPart = "includeDirects"
    /** Path part for directly excluding a single role from a subject. */
    const val ExcludeDirectPathPart = "excludeDirect"
    /** Path part for directly excluding several roles from a subject. */
    const val ExcludeDirectsPathPart = "excludeDirects"
    /** Path part for a combined include/exclude modification of a subject's direct roles. */
    const val ModifyDirectPathPart = "modifyDirect"
    /** Path part for creating a new role. */
    const val CreateRolePathPart = "createRole"
    /** Path part for removing an existing role. */
    const val RemoveRolePathPart = "removeRole"
    /** Path part for the websocket flow of role-included events. */
    const val RoleIncludedFlowPathPart = "roleIncludedFlow"
    /** Path part for the websocket flow of role-excluded events. */
    const val RoleExcludedFlowPathPart = "roleExcludedFlow"
    /** Path part for the websocket flow of role-created events. */
    const val RoleCreatedFlowPathPart = "roleCreatedFlow"
    /** Path part for the websocket flow of role-removed events. */
    const val RoleRemovedFlowPathPart = "roleRemovedFlow"

}