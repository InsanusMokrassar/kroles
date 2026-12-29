package dev.inmo.kroles.repos.ktor.repos.ktor.server

import dev.inmo.kroles.repos.ReadRolesRepo
import dev.inmo.kroles.repos.repos.ktor.RolesKtorConstants
import dev.inmo.kroles.roles.BaseRole
import dev.inmo.micro_utils.ktor.server.getQueryParameter
import dev.inmo.micro_utils.ktor.server.getQueryParameterOrSendError
import dev.inmo.micro_utils.ktor.server.getQueryParametersOrSendError
import dev.inmo.micro_utils.pagination.extractPagination
import dev.inmo.micro_utils.repos.ktor.common.reversedParameterName
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * Registers HTTP GET handlers directly on this route without adding a prefix or checking the caller.
 *
 * Subject queries accept `subject_identifier` or `subject_role`, preferring the latter.
 * Missing required parameters yield HTTP 400. `containsAny` requires at least one `role` value.
 * Page queries use `ppage`, `psize` and `reversed`. Missing or non-numeric page and size values
 * use the MicroUtils defaults. Only `true` enables reversed ordering.
 *
 * [ReadRolesRepo.getAll] is sent as a map of direct grants. The bundled client expects a list
 * of pairs, so the two JSON representations can differ.
 *
 * @param repo Read repository the endpoints delegate to.
 */
fun Route.configureReadRolesRepoRoutes(
    repo: ReadRolesRepo
) {
    get(RolesKtorConstants.GetDirectSubjectsPathPart) {
        val role = call.getQueryParameterOrSendError(RolesKtorConstants.RoleQueryParameterName) ?.let(::BaseRole) ?: return@get
        call.respond(
            repo.getDirectSubjects(role)
        )
    }

    get(RolesKtorConstants.GetDirectRolesPathPart) {
        val subject = subjectOrRespondError() ?: return@get
        call.respond(
            repo.getDirectRoles(
                subject
            )
        )
    }

    get(RolesKtorConstants.GetAllPathPart) {
        call.respond(repo.getAll())
    }

    get(RolesKtorConstants.GetAllRolesPathPart) {
        val subject = subjectOrRespondError() ?: return@get
        call.respond(repo.getAllRoles(subject))
    }

    get(RolesKtorConstants.GetAllRolesByPaginationPathPart) {
        call.respond(repo.getAllRolesByPagination(call.extractPagination, call.getQueryParameter(reversedParameterName) ?.toBooleanStrictOrNull() ?: false))
    }

    get(RolesKtorConstants.GetAllSubjectsRolesByPaginationPathPart) {
        call.respond(repo.getAllSubjectsByPagination(call.extractPagination, call.getQueryParameter(reversedParameterName) ?.toBooleanStrictOrNull() ?: false))
    }

    get(RolesKtorConstants.ContainsPathPart) {
        call.respond(
            repo.contains(
                subjectOrRespondError() ?: return@get,
                call.getQueryParameterOrSendError(RolesKtorConstants.RoleQueryParameterName) ?.let(::BaseRole) ?: return@get
            )
        )
    }

    get(RolesKtorConstants.ContainsPathPart) {
        call.respond(
            repo.contains(
                subjectOrRespondError() ?: return@get,
                call.getQueryParameterOrSendError(RolesKtorConstants.RoleQueryParameterName) ?.let(::BaseRole) ?: return@get
            )
        )
    }

    get(RolesKtorConstants.ContainsAnyPathPart) {
        call.respond(
            repo.containsAny(
                subjectOrRespondError() ?: return@get,
                call.getQueryParametersOrSendError(RolesKtorConstants.RoleQueryParameterName) ?.map(::BaseRole) ?: return@get
            )
        )
    }
}
