# kroles.repos.ktor

The Ktor adapters share endpoint names, query parameters, serializable mutation bodies and a subject-list serializer through `RolesKtorConstants`. The object lives in `dev.inmo.kroles.repos.repos.ktor` and depends on [kroles.repos](../README.md).

Most applications should use the [client](client/README.md) or [server](server/README.md) module, which each expose this dependency transitively. Depend on this module directly when implementing another transport adapter or sharing the protocol types without either adapter.

## Installation

The module targets JVM, JavaScript (browser and Node.js) and Android. For JVM-only projects, use the same coordinate in the regular `dependencies` block.

```kotlin
repositories {
    mavenCentral()
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                implementation("dev.inmo:kroles.repos.ktor:0.0.7")
            }
        }
    }
}
```

## Paths and query parameters

`RolesKtorConstants.DefaultRolesRootPathPart` is `"roles"`. The full server configurator uses this as its default route prefix, so `GetDirectSubjectsPathPart` normally becomes `/roles/getSubjectsByRole`. Client and server must agree on the prefix; the constants below are relative path parts.

| Constant | Value | Use |
| --- | --- | --- |
| `RoleQueryParameterName` | `role` | Full `BaseRole.plain` value. Repeat for `containsAny`. |
| `SubjectIdentifierQueryParameterName` | `subject_identifier` | A `BaseRoleSubject.Direct` identifier |
| `SubjectRoleQueryParameterName` | `subject_role` | Full role string for a `BaseRoleSubject.OtherRole` |

For subject-based reads, supply one of the two subject parameters. The server prefers `subject_role` when both are supplied and returns HTTP 400 when neither is present. `containsAny` also requires at least one `role` parameter. For example, `GET /roles/containsAny?subject_identifier=alice&role=reader&role=editor` checks Alice's membership in either role using the backing repository's membership rules.

| Constant | Path part | Method / result |
| --- | --- | --- |
| `GetDirectSubjectsPathPart` | `getSubjectsByRole` | GET: direct subjects of `role` |
| `GetDirectRolesPathPart` | `getDirectSubjectRoles` | GET: direct roles of a subject |
| `GetAllPathPart` | `getAll` | GET: all subject-to-roles mappings; see compatibility note below |
| `GetAllRolesPathPart` | `getAllRoles` | GET: direct and inherited roles of a subject |
| `GetAllRolesByPaginationPathPart` | `getRolesPage` | GET: a `PaginationResult<BaseRole>` |
| `GetAllSubjectsRolesByPaginationPathPart` | `getSubjects` | GET: a `PaginationResult<BaseRoleSubject>` |
| `ContainsPathPart` | `contains` | GET: Boolean membership check using subject and `role` |
| `ContainsAnyPathPart` | `containsAny` | GET: Boolean membership check using subject and repeated `role` |
| `IncludeDirectPathPart` | `includeDirect` | POST: `IncludeExcludeWrapper` |
| `IncludeDirectsPathPart` | `includeDirects` | POST: `IncludesExcludesWrapper` |
| `ExcludeDirectPathPart` | `excludeDirect` | POST: `IncludeExcludeWrapper` |
| `ExcludeDirectsPathPart` | `excludeDirects` | POST: `IncludesExcludesWrapper` |
| `ModifyDirectPathPart` | `modifyDirect` | POST: `ModifyWrapper` |
| `CreateRolePathPart` | `createRole` | POST: `BaseRole` |
| `RemoveRolePathPart` | `removeRole` | POST: `BaseRole` |
| `RoleIncludedFlowPathPart` | `roleIncludedFlow` | WebSocket: `Pair<BaseRoleSubject, BaseRole>` events |
| `RoleExcludedFlowPathPart` | `roleExcludedFlow` | WebSocket: `Pair<BaseRoleSubject, BaseRole>` events |
| `RoleCreatedFlowPathPart` | `roleCreatedFlow` | WebSocket: `BaseRole` events |
| `RoleRemovedFlowPathPart` | `roleRemovedFlow` | WebSocket: `BaseRole` events |

All mutation endpoints return the repository's Boolean result. Both page endpoints accept `ppage` (zero-based page), `psize` (page size) and `reversed`. For example, `GET /roles/getRolesPage?ppage=0&psize=20&reversed=true` requests the first 20 roles in reverse order. Missing or non-numeric page and size values fall back to page zero and the MicroUtils default page size. Only `reversed=true` enables reverse ordering.

## Request types

The serializable wrappers in `RolesKtorConstants` describe direct grant changes.

- `IncludeExcludeWrapper(subject, role)` carries one subject and one role.
- `IncludesExcludesWrapper(subject, roles)` carries one subject and several roles.
- `ModifyWrapper(subject, toExclude, toInclude)` carries the roles to remove and add. The default repository implementation skips additions if any exclusion returns `false`. A single POST does not guarantee atomicity.

For example, a custom adapter can reuse the path and body type for a single grant.

```kotlin
import dev.inmo.kroles.repos.BaseRoleSubject
import dev.inmo.kroles.repos.repos.ktor.RolesKtorConstants
import dev.inmo.kroles.roles.BaseRole

val path = "${RolesKtorConstants.DefaultRolesRootPathPart}/${RolesKtorConstants.IncludeDirectPathPart}"
val body = RolesKtorConstants.IncludeExcludeWrapper(
    subject = BaseRoleSubject.Direct("user-42"),
    role = BaseRole("editor"),
)
```

With the JSON configuration from the [client](client/README.md) and [server](server/README.md) guides, the request body for `POST /roles/includeDirect` is

```json
{"subject":["CommonSubject","user-42"],"role":"editor"}
```

Use `["RoleSubject","editor"]` to make a role the subject of a grant. `createRole` and `removeRole` take just the serialized `BaseRole`, for example `"editor"`. `RolesKtorConstants.RoleSubjectsSerializer` handles lists of subjects.

## Protocol considerations

Configure matching serializers for HTTP bodies and WebSocket frames on both sides. The JSON example uses array polymorphism to distinguish the two `BaseRoleSubject` variants.

The current `getAll` implementations disagree on the response type: the server sends `Map<BaseRoleSubject, List<BaseRole>>`, while the client expects `List<Pair<BaseRoleSubject, List<BaseRole>>>`. A shared serializer configuration alone does not resolve this difference; agree on a wire representation when implementing an adapter.

Query values need URL encoding. The bundled client explicitly encodes subject values and single-role arguments, but passes the repeated `role` values for `containsAny` to the URL builder without the same explicit encoding. Verify role names containing reserved characters when using that operation.

See the [project overview](../../README.md) and [repository API](../README.md) for the role model and repository behavior.
