# Roles

This Kotlin Multiplatform module defines serializable role values and read/write/manage (RWM) permission checks. The [repository module](../repos/README.md) adds subject assignments and role inheritance.

[Project overview](../README.md)

## Installation

Add the dependency to `commonMain` in your `build.gradle.kts`.

```kotlin
repositories {
    mavenCentral()
}

kotlin {
    sourceSets {
        commonMain {
            dependencies {
                implementation("dev.inmo:kroles.roles:0.0.7")
            }
        }
    }
}
```

## Role values

- `BaseRole("editor")` stores the exact string in `.plain`. `BaseRole.EMPTY` wraps an empty string.
- `RWMRole` interprets a `BaseRole` as `prefix.rights[.identifier]`. For example, `documents.rw.42` is scoped to document `42` and `documents.r` has no identifier.
- `RWMRole.AccessRights` holds independent `r`, `w`, and `m` flags. Manage does not automatically imply read or write.
- `RWMRole.Identifier` wraps the identifier string. Construct roles with a string identifier and obtain the typed value through `.identifier`.

Use `.role` when an API expects a `BaseRole`. The string constructors of `AccessRights` and `Identifier` are internal. Use named flags to build rights and pass a string identifier to the role factory.

```kotlin
import dev.inmo.kroles.roles.BaseRole
import dev.inmo.kroles.roles.rwm.RWMRole
import dev.inmo.kroles.roles.rwm.rwmRoleOrNull

val editor = BaseRole("editor")
val documentEditor = RWMRole(
    prefix = "documents",
    rights = RWMRole.AccessRights(
        read = true,
        write = true,
    ),
    identifier = "42",
)
val storedRole: BaseRole = documentEditor.role // documents.rw.42
val parsed: RWMRole? = storedRole.rwmRoleOrNull()
```

`RWMRole("documents.rw.42")` and `rwmRoleOrNull` return `null` if the text after the first dot is missing or blank. `rwmRoleOrThrow` throws `IllegalArgumentException` in those cases. The parser accepts `documents..42` with empty rights, and `documents.r.team.42` has the identifier `team.42`. The factories do not escape dots in prefixes.

Only lowercase `r`, `w` and `m` affect flags. `rw`, `wr`, `rrw` and `wrx` compare equal as `AccessRights` and have the same hash code. `BaseRole` and `RWMRole` compare the full string, so `documents.rw` and `documents.wr` remain distinct roles. Kotlin serialization preserves the original string for all four value types.

## Checking permissions

Use an `AccessChecker` to test a whole role and a `RightsChecker` to test the flags of a parsed RWM role. Checks suspend. The following checker accepts read and write together, or manage alone, on document `42`.

```kotlin
import dev.inmo.kroles.roles.rwm.AccessChecker
import dev.inmo.kroles.roles.rwm.RightsChecker
import dev.inmo.kroles.roles.rwm.getAllowedIdentifiers
import dev.inmo.kroles.roles.rwm.isAccessAllowed
import dev.inmo.kroles.roles.rwm.rwmRoleOrThrow

suspend fun checkDocumentPermissions() {
    val documentEditor = rwmRoleOrThrow("documents.rw.42")
    val documentReader = rwmRoleOrThrow("documents.r")
    val roles = listOf(documentEditor.role, documentReader.role)
    val documentId = requireNotNull(documentEditor.identifier)

    val canRead = RightsChecker { it.r }
    val canWrite = RightsChecker { it.w }
    val canManage = RightsChecker { it.m }
    val canEdit = (canRead * canWrite) + canManage
    val canEditDocument = AccessChecker.RWM(
        prefix = "documents",
        identifier = documentId,
    ) * AccessChecker.RWMRightsOnly(canEdit)

    check(canEditDocument.check(documentEditor))
    check(!canEditDocument.check(documentReader))
    check(roles.isAccessAllowed(canEditDocument))

    val writable = roles.getAllowedIdentifiers(
        prefix = "documents",
        accessCheck = canWrite,
    )
    val readable = roles.getAllowedIdentifiers(
        prefix = "documents",
        accessCheck = canRead,
    )
    check(writable == listOf(documentId))
    check(readable == null)
}
```

`isAccessAllowed` and `isIdentifierAllowed` stop at the first role that passes. Separate `documents.r.42` and `documents.w.42` roles cannot satisfy `canRead * canWrite`. An empty list fails even a negated checker.

| Helper | Behavior |
| --- | --- |
| `isAccessAllowed(accessCheck)` | Applies the checker to each `BaseRole` until one passes. A custom `AccessChecker { it.plain == "editor" }` can check a plain role. |
| `isAccessAllowed(prefix, accessCheck)` | Checks matching prefixes regardless of identifier. A grant for document `42` can pass this check. |
| `isIdentifierAllowed(prefix, identifier, accessCheck)` | Requires the exact prefix and identifier. An unscoped grant fails this check. |
| `getAllowedIdentifiers` | Returns the matching identifiers in order, preserving duplicates. An empty list means no match. `null` signals that a matching role has no identifier. |
| `includesBaseRole(role)` | Uses the prefix, optional identifier and flag comparison below for parseable RWM roles. Falls back to exact membership for other roles. |

Use `AccessChecker.check` in place of the deprecated `RWMRole.checkRights`. `AccessChecker.RWM` matches the prefix exactly. A null prefix matches nothing. A null identifier accepts scoped and unscoped roles, and a null `accessRights` skips the flag comparison. `AccessChecker.RWM` is serializable and rebuilds its internal checker after deserialization.

## Comparing rights

**To require a flag on a stored role, pass a predicate** such as `RightsChecker { it.r }`. To require several flags, use `RightsChecker { it.r && it.w }` or `RightsChecker { required in it }` with an `AccessRights` value named `required`.

`RightsChecker.Default` tests `requested in granted`. For example, `RightsChecker("rw")("r")` succeeds. The string and Boolean helpers and `AccessChecker.RWM` use the **configured** flags as `granted` and the **stored role's** flags as `requested`. They accept a stored role when all its flags fit within the configured set.

| Stored role | `RightsChecker { it.r }` | `requiredAccess = "r"` | `requiredAccess = "rw"` |
| --- | --- | --- | --- |
| `documents.r` | true | true | true |
| `documents.w` | false | false | true |
| `documents.rw` | true | false | true |
| `documents.x` (no recognized flags) | false | true | true |

For custom implementations, `isAccessAllowed` and `isIdentifierAllowed` with a `RightsChecker` call `invoke(AccessRights)` after matching the scope. `getAllowedIdentifiers` calls `invoke(String)` with the original rights segment. The default string overload converts the text to `AccessRights` and delegates.

## Composition

For `AccessRights`, `+` unions flags, `*` intersects flags, and `-` removes flags. The resulting string lists enabled flags once in `rwm` order.

For `AccessChecker` and `RightsChecker`, `+` means OR, `*` means AND and `!` negates the result. Both binary operators short-circuit. For `AccessChecker` only, `-a` also negates `a` and `a - b` means `a + !b`. Use `a * !b` to require `a` and reject `b` on the same role.

`AccessChecker.Callback` lets you supply separate callbacks for `BaseRole`, `RWMRole` and `String`. Composed access checkers preserve the input overload. Lists and [repositories](../repos/README.md#resource-rights-helpers) pass `BaseRole` values.
