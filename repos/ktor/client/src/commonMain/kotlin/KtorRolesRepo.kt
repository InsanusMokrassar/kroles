package dev.inmo.kroles.repos.repos.ktor.client

import dev.inmo.kroles.repos.ReadRolesRepo
import dev.inmo.kroles.repos.RolesRepo
import dev.inmo.kroles.repos.WriteRolesRepo
import dev.inmo.kroles.repos.repos.ktor.RolesKtorConstants
import io.ktor.client.HttpClient

/**
 * Full [RolesRepo] client backed by a remote roles server reached through a Ktor `HttpClient`.
 *
 * Delegates HTTP queries to [ReadKtorRolesRepo] and mutations and events to [WriteKtorRolesRepo].
 * MicroUtils switches the HTTP(S) scheme to WS(S) for events. The same client and route prefix
 * serve both transports. See [ReadKtorRolesRepo.getAll] for a wire format limitation.
 *
 * @param client Caller-owned client with HTTP serialization and the WebSockets plugin installed.
 * @param rootPath API base URL without a trailing slash, for example `https://example.com/roles`.
 * The default [RolesKtorConstants.DefaultRolesRootPathPart] supplies only the relative path.
 * @throws IllegalStateException if the client lacks the WebSockets plugin at construction.
 */
class KtorRolesRepo(
    private val client: HttpClient,
    private val rootPath: String = RolesKtorConstants.DefaultRolesRootPathPart
) : RolesRepo,
    ReadRolesRepo by ReadKtorRolesRepo(
        client,
        rootPath
    ),
    WriteRolesRepo by WriteKtorRolesRepo(
        client,
        rootPath
    )
