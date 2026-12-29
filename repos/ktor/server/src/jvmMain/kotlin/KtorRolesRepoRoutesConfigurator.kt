package dev.inmo.kroles.repos.ktor.repos.ktor.server

import dev.inmo.kroles.repos.RolesRepo
import dev.inmo.kroles.repos.repos.ktor.RolesKtorConstants
import io.ktor.server.routing.*

/**
 * Registers the HTTP queries, mutations and WebSocket event streams of [repo] on this route.
 * Provide HTTP serialization and a WebSocket converter before registration. The application
 * is responsible for authenticating and authorizing callers on all these routes.
 *
 * Use [configureReadRolesRepoRoutes] and [configureWriteRolesRepoRoutes] separately to apply
 * different route prefixes or permissions.
 *
 * @param repo Repository serving the registered endpoints.
 * @param rootPath Route prefix, defaulting to [RolesKtorConstants.DefaultRolesRootPathPart].
 * Pass `null` to register directly on the current route.
 */
fun Route.configureRolesRepoRoutes(
    repo: RolesRepo,
    rootPath: String? = RolesKtorConstants.DefaultRolesRootPathPart
) {
    rootPath ?.let {
        route(rootPath) {
            configureReadRolesRepoRoutes(repo)
            configureWriteRolesRepoRoutes(repo)
        }
    } ?: let {
        configureReadRolesRepoRoutes(repo)
        configureWriteRolesRepoRoutes(repo)
    }
}
