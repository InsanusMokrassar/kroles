# kroles.repos

Coroutine-based repositories for assigning roles to subjects and following role hierarchies. This module provides read/write interfaces, a default in-memory adapter, storage adapters for MicroUtils repositories, subject protection policies, and a cache.

See the [project overview](../README.md), [role types and rights checks](../roles/README.md), and [Ktor integration](ktor/README.md).

## Installation

Add the dependency to a JVM/Android project or to the `commonMain` dependencies in a Kotlin Multiplatform project.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("dev.inmo:kroles.repos:0.0.7")
}
```

The module targets JVM (Java 17), JavaScript IR (browser and Node.js), and Android (minimum SDK 21). It exposes `kroles.roles`, MicroUtils repository/cache APIs, and KSLog as API dependencies.

## Subjects and directed grants

`BaseRole` wraps a role's string value. `BaseRoleSubject` identifies the recipient of a grant:

| Subject | Meaning |
| --- | --- |
| `BaseRoleSubject.Direct("user:alice")` or `BaseRoleSubject("user:alice")` | An application-defined identifier, such as a user ID. |
| `BaseRoleSubject.OtherRole(editor)` or `BaseRoleSubject(editor)` | A role acting as a subject, allowing it to inherit other roles. |

`includeDirect(subject, role)` adds a directed edge from the subject to the role. Granting `reader` to `editor`, then `editor` to Alice, gives Alice both roles. It does not give every reader the editor role. A direct subject and a role subject remain distinct even when their string values match.

`KeyValueRolesRepo()` uses a MicroUtils `MapKeyValuesRepo` by default, so this example needs no database or additional in-memory module:

```kotlin
import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.kv.roles.KeyValueRolesRepo
import dev.inmo.kroles.roles.BaseRole

suspend fun roleHierarchyExample() {
    val repo = KeyValueRolesRepo()
    val alice = BaseRoleSubject("user:alice")
    val editor = BaseRole("editor")
    val reader = BaseRole("reader")

    repo.includeDirect(
        subject = BaseRoleSubject(editor),
        role = reader,
    )
    repo.includeDirect(
        subject = alice,
        role = editor,
    )

    check(repo.getDirectRoles(alice) == listOf(editor))
    check(repo.getAllRoles(alice).toSet() == setOf(editor, reader))

    repo.excludeDirect(
        subject = alice,
        role = editor,
    )
    check(repo.getAllRoles(alice).isEmpty())
}
```

Use `KeyValueRolesRepo()` for in-memory storage. `InMemoryRolesRepo` is an empty placeholder.

## Reading and changing grants

Use `ReadRolesRepo` for consumers that only query grants, `WriteRolesRepo` for mutation, and `RolesRepo` when both are needed. Repository operations are suspending functions.

| Read operation | Result |
| --- | --- |
| `getDirectRoles(subject)` | Roles granted directly to the subject. |
| `getDirectSubjects(role)` | Subjects directly granted that role, including role subjects. |
| `getAll()` | A map of subjects to their directly granted roles. |
| `getAllRoles(subject)` | Distinct direct and inherited roles. |
| `getAllSubjectsByPagination(BaseRoleSubject(role))` | A set of direct and indirect holders, including intermediate role subjects. |
| `getDirects(role)` | An extension returning only the concrete identifiers reached by that reverse traversal. |
| `getAllRolesByPagination(pagination, reversed)` / `getAllRoles()` | A page of known roles / all such pages combined. |
| `getAllSubjectsByPagination(pagination, reversed)` | A page of known subjects. |

Pagination uses MicroUtils `Pagination` and `PaginationResult`. Import extensions such as `getDirects` from `dev.inmo.kroles.repos` when needed. `getAllRoles` also has convenience extensions accepting a `BaseRole` or a direct identifier string.

**Membership checks differ by implementation.** `ReadKeyValueRolesRepo` and `KeyValueRolesRepo` implement `contains(subject, role)` and `containsAny(subject, roles)` as direct membership checks. `CacheRolesRepo` includes inherited roles. Use `role in repo.getAllRoles(subject)` when inheritance must be checked consistently across these implementations. The `contains(identifier: String, role)` extension also traverses inherited roles, while the corresponding `containsAny` extension delegates to the implementation.

`includeDirect` and `excludeDirect` grant and revoke edges; `createRole` and `removeRole` manage registered roles. `WriteRolesRepo` exposes `roleIncluded` and `roleExcluded` flows carrying `(subject, role)` pairs, and `roleCreated` and `roleRemoved` flows carrying roles.

The default list overloads of `includeDirect` and `excludeDirect` attempt every item even after a `false` result. They return `true` only if all calls succeed, including when the list is empty. The default `modifyDirect(subject, toExclude, toInclude)` excludes first and skips inclusion if exclusion returns `false`. Earlier changes are retained on partial failure.

For the key-value adapter, duplicate inclusion returns `false`. Exclusion returns `true` and emits `roleExcluded` when the storage call completes, even if no grant existed. The adapter logs storage failures and returns `false`. Exceptions from the policy check on a direct grant or revocation can propagate to the caller.

## MicroUtils storage adapters

Grant storage is a **key-values** repository: each `BaseRoleSubject` maps to multiple `BaseRole` values. Supply your own backend through the `keyValuesRepo` constructor parameter:

| Adapter in `dev.inmo.kroles.repos.kv.roles` | Required backend |
| --- | --- |
| `ReadKeyValueRolesRepo` | `ReadKeyValuesRepo<BaseRoleSubject, BaseRole>` |
| `WriteKeyValueRolesRepo` | `KeyValuesRepo<BaseRoleSubject, BaseRole>`; writes also need membership queries. |
| `KeyValueRolesRepo` | `KeyValuesRepo<BaseRoleSubject, BaseRole>`, defaulting to `MapKeyValuesRepo()`. |

These adapters keep storage selection outside the role model. Persistent backends and their dependencies must be supplied by the application.

Role registration is optional. `createRole(role)` grants `BaseRole.EMPTY` to `BaseRoleSubject(role)` using the normal inclusion policy. Success emits `roleIncluded` for the marker and then `roleCreated` for the role. The marker can appear in direct and inherited query results. The key-value adapter lists roles stored as subject keys in `getAllRoles()`. The cache lists all role nodes in the graph, including roles appearing only as values.

`removeRole` clears the role's own grants and removes grants of that role to other subjects. In the key-value implementation it bypasses subject protection and emits `roleRemoved`, without individual `roleExcluded` events. Direct changes to the underlying MicroUtils store also do not emit the role adapter's events.

## Protection policies

`ReadProtectedRolesRepo` supplies `allowInclude(subject)` and `allowExclude(subject)`. Pass it to `KeyValueRolesRepo` or `WriteKeyValueRolesRepo` to control direct grant/revoke operations. The default `AlwaysUnprotected` permits both.

For example, an application can freeze one subject's direct grants:

```kotlin
import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.ReadProtectedRolesRepo
import dev.inmo.kroles.repos.kv.roles.KeyValueRolesRepo

fun repositoryWithFrozenSubject(frozen: BaseRoleSubject): KeyValueRolesRepo {
    val policy = object : ReadProtectedRolesRepo {
        override suspend fun allowInclude(subject: BaseRoleSubject) = subject != frozen
        override suspend fun allowExclude(subject: BaseRoleSubject) = subject != frozen
    }
    return KeyValueRolesRepo(protectedRolesRepo = policy)
}
```

This policy applies to changes targeting that subject. Changes to roles it inherits can still alter its effective permissions, and `removeRole` bypasses this policy as described above. The policy does not identify or authorize the caller making a request; caller authorization belongs in the application or [Ktor server integration](ktor/server/README.md).

`WriteProtectedRolesRepo` adds `protect(subject, allowInclude = true)` and `unprotect(subject)`. `KeyValueProtectedRolesRepo` combines reads and writes over a MicroUtils **key-value** `KeyValueRepo<BaseRoleSubject, Boolean>`; separate `ReadKeyValueProtectedRolesRepo` and `WriteKeyValueProtectedRolesRepo` adapters accept the corresponding read/write backends. These classes live in `dev.inmo.kroles.repos.kv.protected_roles`.

The current key-value policy's actual behavior is determined by the stored flag:

| Stored state | `allowInclude` | `allowExclude` |
| --- | --- | --- |
| No entry, including after `unprotect(subject)` | `false` | `false` |
| `true`, including after `protect(subject)` | `true` | `true` |
| `false`, after `protect(subject, allowInclude = false)` | `false` | `true` |

These results differ from what the protection method names may suggest. Use a custom `ReadProtectedRolesRepo` when the required policy is “protected subjects cannot lose roles.”

## Caching

`CacheRolesRepo` wraps a `RolesRepo`, precomputes direct and inherited lookups, and delegates writes to the wrapped repository. It requires an application-owned `CoroutineScope` and MicroUtils `SmartRWLocker`. It implements MicroUtils `CacheRepo`; `invalidate()` requests a full rebuild and waits for it.

```kotlin
import dev.inmo.kroles.repos.CacheRolesRepo
import dev.inmo.kroles.repos.RolesRepo
import dev.inmo.micro_utils.coroutines.SmartRWLocker
import kotlinx.coroutines.CoroutineScope

suspend fun createInitializedCache(
    original: RolesRepo,
    scope: CoroutineScope,
    locker: SmartRWLocker
): CacheRolesRepo {
    val cache = CacheRolesRepo(
        originalRepo = original,
        scope = scope,
        locker = locker,
    )
    cache.invalidate()
    return cache
}
```

Initialization and event subscriptions run in the supplied scope. Keep it active for the cache's lifetime and await `invalidate()` before relying on initial reads. Writes through the cache that return `true` wait for a refresh. A partial batch returning `false` offers no such guarantee. The cache refreshes asynchronously on events from the original repository and forwards them after refresh. Call `invalidate()` after changes that bypass those flows. The optional `onIdentifierRemovedFlow` requests revocation of the emitted identifier's direct grants through the repository.

Keep the cached hierarchy acyclic: `GraphNode.allChildren` and `allParents`, used during refresh, recursively traverse without cycle detection. Refresh failures are logged and retried; callers waiting for a successful refresh can remain suspended. Another implementation difference is that `getAllSubjectsByPagination(directSubject)` returns an empty set in the cache, while the default interface traversal returns the direct subject itself.

## Resource rights helpers

The `ReadRolesRepo` extensions in `dev.inmo.kroles.repos` apply the [list checks](../roles/README.md#checking-permissions) to `getAllRoles(subject)`, including inherited roles. An `AccessChecker` can match a plain role or combine several checks on a single role. See the [project example](../README.md#assign-roles-and-check-access).

- Use `isIdentifierAllowed` with a `RightsChecker` such as `RightsChecker { it.w }` to require write access for an exact identifier. The string and Boolean overloads [compare flags in the opposite direction](../roles/README.md#comparing-rights).
- `getAllowedIdentifiers` returns `null` if a qualifying role has no identifier, an empty list for no matches, or the matching identifiers. An unscoped grant does not satisfy an exact identifier check.
- `includesBaseRole` interprets parseable RWM roles as permission checks. For literal membership, use `role in repo.getAllRoles(subject)`.

The argument type matters when changing grants. Use `includeDirect(subject, permission.role)` to grant a new `BaseRole`. The `RolesRepo` extensions taking `RWMRole` adjust only **existing direct grants** with the same prefix and identifier. A successful call can leave the grants unchanged if none match. Removing the last flag can leave a role with empty rights. To revoke the entire grant, pass its exact `BaseRole` to `excludeDirect`.
