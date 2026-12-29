# Ktor client

`kroles.repos.ktor.client` implements the [roles repository interfaces](../../README.md) over HTTP and WebSockets. It supports JVM, JavaScript (browser and Node.js), and Android.

| Implementation | Repository interface | Operations |
| --- | --- | --- |
| `ReadKtorRolesRepo` | `ReadRolesRepo` | HTTP queries |
| `WriteKtorRolesRepo` | `WriteRolesRepo` | HTTP mutations and WebSocket event flows |
| `KtorRolesRepo` | `RolesRepo` | Both read and write operations |

All three classes are in **`dev.inmo.kroles.repos.repos.ktor.client`**, including the repeated `repos` segment. They use a caller-supplied `HttpClient` and do not own its lifecycle.

## Installation

Add the client to `commonMain`. The example uses the CIO engine on the JVM and Ktor `3.6.2`, the version resolved through MicroUtils `0.34.0`.

```kotlin
repositories {
    mavenCentral()
}

val ktorVersion = "3.6.2"

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                implementation("dev.inmo:kroles.repos.ktor.client:0.0.7")
                implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
                implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
                implementation("io.ktor:ktor-client-websockets:$ktorVersion")
            }
        }
        jvmMain {
            dependencies {
                implementation("io.ktor:ktor-client-cio:$ktorVersion")
            }
        }
    }
}
```

Keep all Ktor dependencies on the same version. For JavaScript or Android, supply an engine for that target with WebSocket support for event collection. See the [project README](../../../README.md) for the module overview and build setup.

## Configure the HTTP client

Configure HTTP content negotiation, a default JSON request content type, and a WebSocket content converter. `WriteKtorRolesRepo` and `KtorRolesRepo` check for the `WebSockets` plugin at construction, even if you only call mutation methods. For HTTP queries alone, `ReadKtorRolesRepo` works without the plugin.

```kotlin
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

val rolesJson = Json {
    useArrayPolymorphism = true
    allowStructuredMapKeys = true
}

fun createRolesHttpClient(): HttpClient = HttpClient(CIO) {
    expectSuccess = true
    install(ContentNegotiation) {
        json(rolesJson)
    }
    install(WebSockets) {
        contentConverter = KotlinxWebsocketSerializationConverter(rolesJson)
    }
    defaultRequest {
        contentType(ContentType.Application.Json)
    }
}
```

Use the same JSON configuration on the [server](../server/README.md). Array polymorphism preserves the subject type when serializing a `BaseRoleSubject`. For example, a direct subject becomes `["CommonSubject","alice"]`. Structured map keys allow the server's subject-keyed maps to be serialized, but the `getAll()` response still differs from what the client expects.

## Query and mutate roles

Pass an absolute HTTP(S) base URL including the mounted route, without a trailing slash. The default `"roles"` supplies only the path. The example connects to the [local server](../server/README.md#start-a-server) and uses its in-memory repository.

```kotlin
import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.repos.ktor.client.KtorRolesRepo
import dev.inmo.kroles.roles.BaseRole
import io.ktor.client.HttpClient

fun rolesRepository(client: HttpClient) = KtorRolesRepo(
    client = client,
    rootPath = "http://127.0.0.1:8080/roles",
)

suspend fun grantEditor(repo: KtorRolesRepo) {
    val alice = BaseRoleSubject.Direct("alice")
    val editor = BaseRole("editor")
    val reader = BaseRole("reader")

    repo.includeDirect(
        subject = BaseRoleSubject.OtherRole(editor),
        role = reader,
    )
    repo.includeDirect(
        subject = alice,
        role = editor,
    )

    check(repo.getDirectRoles(alice) == listOf(editor))
    check(reader in repo.getAllRoles(alice))

    repo.excludeDirect(
        subject = alice,
        role = editor,
    )
}
```

The example assumes a fresh server. The key-value repository lets you grant roles without calling `createRole` first. Every query and mutation suspends, and the client forwards the server's Boolean mutation results.

The read API also provides `getDirectSubjects`, `containsAny`, `getAllRolesByPagination`, and `getAllSubjectsByPagination`. The pagination methods take a MicroUtils `Pagination` and an optional `reversed` flag. The write API includes single-role and list overloads of `includeDirect` and `excludeDirect`, `modifyDirect(subject, toExclude, toInclude)`, and `removeRole`. See the [repository documentation](../../README.md) for their contracts.

## Observe changes

| Flow | Event type |
| --- | --- |
| `roleIncluded` | `Pair<BaseRoleSubject, BaseRole>` |
| `roleExcluded` | `Pair<BaseRoleSubject, BaseRole>` |
| `roleCreated` | `BaseRole` |
| `roleRemoved` | `BaseRole` |

Pass the same repository to `observeGrants` and `grantEditor`. For event streams MicroUtils converts `http://` to `ws://` and `https://` to `wss://`, keeping the host, port and route prefix.

```kotlin
import dev.inmo.kroles.repos.WriteRolesRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

fun observeGrants(
    repo: WriteRolesRepo,
    scope: CoroutineScope,
): Job = scope.launch {
    repo.roleIncluded.collect { (subject, role) ->
        println("${subject.rawValue} received ${role.plain}")
    }
}
```

Each collector opens its own WebSocket and reconnects while active. Events sent before the connection opens or during a disconnect can be missed. Query the repository for current state. Cancel and join observing jobs before the owner closes the `HttpClient`.

## Current interoperability limitations

- `getAll()` decodes a list of subject/roles pairs, while the bundled server responds with a map. Query individual subjects or use subject pagination and `getDirectRoles`. This mismatch also affects `CacheRolesRepo`, which calls `getAll()` during every refresh.
- `containsAny()` sends role values without individual URL encoding. For names containing `&` or `#`, call `contains(subject, role)` for each candidate and combine the results. Check for an empty list locally because the server requires at least one `role` parameter and otherwise returns HTTP 400.
