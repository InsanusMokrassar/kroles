# kroles

kroles is a Kotlin Multiplatform library for modelling roles, assigning them to subjects, and checking access through role hierarchies. It provides plain string roles, read/write/manage permissions, repository interfaces and implementations, and Ktor client/server integration.

## Installation

The examples use the version in [gradle.properties](gradle.properties). For Kotlin Multiplatform, add Maven Central and the dependency to your `build.gradle.kts`.

```kotlin
repositories {
    mavenCentral()
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                implementation("dev.inmo:kroles.repos:0.0.7")
            }
        }
    }
}
```

In a Kotlin/JVM project, use the same coordinate in the regular `dependencies` block.

```kotlin
dependencies {
    implementation("dev.inmo:kroles.repos:0.0.7")
}
```

All artifacts use the `dev.inmo` group. Higher-level modules expose their kroles dependencies transitively, so `kroles.repos` already includes `kroles.roles`.

## Modules

| Module and documentation | Artifact | Purpose | Targets |
| --- | --- | --- | --- |
| [Roles](roles/README.md) | `kroles.roles` | Role values, read/write/manage permissions, and permission checkers | JVM, JS, Android |
| [Repositories](repos/README.md) | `kroles.repos` | Subjects, role inheritance, key-value storage, caching, and write protection | JVM, JS, Android |
| [Ktor protocol](repos/ktor/README.md) | `kroles.repos.ktor` | Shared route names, query parameters, and serializable request bodies | JVM, JS, Android |
| [Ktor client](repos/ktor/client/README.md) | `kroles.repos.ktor.client` | Remote repository access through HTTP and WebSocket event flows | JVM, JS, Android |
| [Ktor server](repos/ktor/server/README.md) | `kroles.repos.ktor.server` | Repository routes and access-check response helpers | JVM |

JS modules target browsers and Node.js. JVM builds use JDK 17 and Android modules have a minimum SDK of 21. Add the server dependency to a JVM project or a Multiplatform project's `jvmMain` source set.

## Assign roles and check access

A `BaseRole` wraps a string. A `BaseRoleSubject` is either a direct identifier, such as a user ID, or another role. Granting a permission to a role lets its holders inherit that permission.

This example grants Alice the `reader` role, checks the permission she inherits, then revokes the grant. `KeyValueRolesRepo()` stores the assignments in memory.

```kotlin
import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.isAccessAllowed
import dev.inmo.kroles.repos.kv.roles.KeyValueRolesRepo
import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kroles.roles.rwm.AccessChecker
import dev.inmo.kroles.roles.rwm.RWMRole
import dev.inmo.kroles.roles.rwm.RightsChecker

suspend fun main() {
    val repo = KeyValueRolesRepo()
    val alice = BaseRoleSubject("alice")
    val reader = BaseRole("reader")
    val readArticles = RWMRole(
        prefix = "articles",
        rights = RWMRole.AccessRights(read = true),
    ).role
    val canReadArticles = AccessChecker.RWM(prefix = "articles") *
        AccessChecker.RWMRightsOnly(RightsChecker { it.r })

    suspend fun aliceCanRead() = repo.isAccessAllowed(
        subject = alice,
        accessCheck = canReadArticles,
    )

    repo.includeDirect(
        subject = BaseRoleSubject(reader),
        role = readArticles,
    )
    repo.includeDirect(
        subject = alice,
        role = reader,
    )

    check(repo.getDirectRoles(alice) == listOf(reader))
    check(readArticles in repo.getAllRoles(alice))
    check(aliceCanRead())

    repo.excludeDirect(
        subject = alice,
        role = reader,
    )
    check(!aliceCanRead())
}
```

`getDirectRoles(subject)` returns immediate grants. `getAllRoles(subject)` includes both direct and inherited roles. Use `role in repo.getAllRoles(subject)` for exact membership across the hierarchy. The key-value implementation's `contains(subject, role)` checks direct grants only.

An `RWMRole` such as `articles.rw.42` carries independent read (`r`), write (`w`) and manage (`m`) flags and an optional identifier. The example requires `r` on **one** role with prefix `articles`. It accepts additional flags and any identifier. For access to a specific article, also match its identifier. The [roles guide](roles/README.md) explains how to check a particular resource and how the string and Boolean overloads compare flags.

## Integrations

**MicroUtils repositories.** `KeyValueRolesRepo` accepts a `KeyValuesRepo<BaseRoleSubject, BaseRole>`, allowing an application to supply its storage backend. Separate read/write adapters and subject protection policies are available. `CacheRolesRepo` keeps a snapshot of a backing repository's hierarchy and refreshes it after changes. See the [repository guide](repos/README.md) for setup and differences between implementations.

**Ktor server.** Register `configureRolesRepoRoutes(repo)` under your application's routing to expose the repository at `/roles`. Read and write routes can also be registered separately. The application configures serialization, WebSockets, authentication, and authorization. Access-check helpers are available for application routes. See the [server guide](repos/ktor/server/README.md).

**Ktor client.** `KtorRolesRepo(client, rootPath)` uses the same HTTP(S) base URL for queries, mutations and WebSocket event streams. See the [client guide](repos/ktor/client/README.md) for setup and the limitations of `getAll()` and `containsAny()`.

**Kotlin serialization and coroutines.** Role values, subjects, and Ktor request wrappers are serializable. Repository calls use `suspend`, while change notifications use `Flow`. The [shared Ktor protocol](repos/ktor/README.md) documents the route and payload contract for integrating other clients.

## Build and API documentation

With JDK 17 and the Android SDK configured, run the JVM tests and generate the combined KDoc reference from the project root.

```shell
./gradlew jvmTest
./gradlew :kroles.dokka:dokkaGeneratePublicationHtml
```

Open `dokka/build/dokka/html/index.html` to browse the generated API. The [Dokka configuration](dokka/build.gradle) skips deprecated declarations.

## Project links

- [Changelog](CHANGELOG.md)
- [MIT license](LICENSE)
