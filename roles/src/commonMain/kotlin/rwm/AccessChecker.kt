package dev.inmo.kroles.roles.rwm

import dev.inmo.kroles.roles.BaseRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Suspending predicate for one role. Use `AccessChecker { it.plain == "editor" }` for an exact
 * role name, [RWM] to match a resource scope, or [RWMRightsOnly] to test its flags.
 *
 * Logical OR ([plus]), AND ([times]) and negation ([not]) preserve the input overload.
 * [isAccessAllowed] tests the combined predicate on each [BaseRole] independently.
 */
fun interface AccessChecker {
    /**
     * Returns true when [role] passes this checker.
     */
    suspend fun check(role: BaseRole): Boolean
    /**
     * Checks the underlying [BaseRole] of [role] by default.
     */
    suspend fun check(role: RWMRole): Boolean = check(role.role)
    /**
     * Wraps the raw [role] string in a [BaseRole] and checks it by default.
     */
    suspend fun check(role: String): Boolean = check(BaseRole(role))

    /**
     * Checker backed by callbacks for each supported role representation.
     *
     * @param byRole Callback used for [BaseRole] checks.
     * @param byRWMRole Callback used for [RWMRole] checks. Defaults to passing its underlying role to `byRole`.
     * @param byStringRole Callback used for string checks. Defaults to wrapping the string in a [BaseRole]
     * and passing it to `byRole`.
     */
    class Callback(
        private val byRole: suspend (role: BaseRole) -> Boolean,
        private val byRWMRole: suspend (RWMRole) -> Boolean = { byRole(it.role) },
        private val byStringRole: suspend (String) -> Boolean = { byRole(BaseRole(it)) }
    ) : AccessChecker {
        override suspend fun check(role: BaseRole): Boolean {
            return byRole(role)
        }

        override suspend fun check(role: RWMRole): Boolean {
            return byRWMRole(role)
        }

        override suspend fun check(role: String): Boolean {
            return byStringRole(role)
        }
    }

    /**
     * Matches an exact prefix and optionally filters by identifier and flags.
     *
     * When [accessRights] is set, all flags **on the role** must occur in [accessRights].
     * Configuring `rw` accepts `r`, `w` and `rw`. A parsed role with no recognized flags also passes
     * the flag check. To require a flag, combine a prefix checker with a predicate, for example
     * `AccessChecker.RWM(prefix = "documents") * AccessChecker.RWMRightsOnly(RightsChecker { it.r })`.
     *
     * Strings and base roles must pass [rwmRoleOrNull]. Typed roles are checked directly.
     * Serialization stores only the three constructor properties.
     *
     * @property prefix Exact prefix to match. A null prefix does not match any RWM role.
     * @property accessRights Flags allowed on the role. A null value skips the flag check.
     * @property identifier Exact identifier to match. A null value accepts scoped and unscoped roles.
     */
    @Serializable
    data class RWM(
        val prefix: String? = null,
        val accessRights: RWMRole.AccessRights? = null,
        val identifier: RWMRole.Identifier? = null,
    ) : AccessChecker {
        /** Rebuilt from [accessRights] when this checker is constructed or deserialized. */
        @Transient
        private val rightsChecker = accessRights ?.let { RightsChecker(it) }
        /** Returns false when [role] has no parseable RWM representation. */
        override suspend fun check(role: BaseRole): Boolean {
            return check(role.rwmRoleOrNull() ?: return false)
        }

        /** Checks the prefix, configured flag set and optional identifier on the same [role]. */
        override suspend fun check(role: RWMRole): Boolean {
            return (prefix == role.prefix) && (rightsChecker ?.invoke(role.rights) ?: true) && (identifier == role.identifier || identifier == null)
        }

        /** Parses the string [role] and checks it, returning false when parsing fails. */
        override suspend fun check(role: String): Boolean {
            return check(BaseRole(role).rwmRoleOrNull() ?: return false)
        }

        companion object {
            /**
             * Allows only the flags enabled by [read], [write] and [manage] on roles matching [prefix].
             * Explicitly setting all three to false accepts only roles with no recognized flags.
             * A null [identifier] accepts any identifier, including an absent one.
             */
            operator fun invoke(
                prefix: String,
                read: Boolean = false,
                write: Boolean = false,
                manage: Boolean = false,
                identifier: RWMRole.Identifier? = null
            ) = RWM(
                prefix = prefix,
                accessRights = RWMRole.AccessRights(
                    read = read,
                    write = write,
                    manage = manage
                ),
                identifier = identifier
            )
        }
    }

    /**
     * Adapts `rightsChecker` to check an RWM role's access rights, ignoring its prefix and identifier.
     *
     * Passes [RWMRole.rights] to the [RWMRole.AccessRights] overload of [RightsChecker.invoke].
     * Base roles and strings that cannot be parsed as RWM roles return false without invoking `rightsChecker`.
     * An [RWMRole] input is checked directly, without reparsing its underlying role.
     *
     * @param rightsChecker Predicate that determines whether the role's rights are accepted.
     */
    class RWMRightsOnly(
        private val rightsChecker: RightsChecker
    ) : AccessChecker {
        /**
         * Checks [role]'s rights directly, including empty rights.
         */
        override suspend fun check(role: RWMRole): Boolean = rightsChecker(role.rights)
        /**
         * Parses [role] as an RWM role and checks its rights, or returns false when parsing fails.
         */
        override suspend fun check(role: BaseRole): Boolean = role.rwmRoleOrNull() ?.let { check(it) } == true
        /**
         * Wraps [role] in a [BaseRole] and applies the same parsing and rights check.
         */
        override suspend fun check(role: String): Boolean = check(BaseRole(role))
    }

    /**
     * Combines checkers with logical OR, checking [other] only when this checker fails.
     */
    operator fun plus(other: AccessChecker): AccessChecker {
        val first = this
        return Callback(
            byRole = { first.check(it) || other.check(it) },
            byRWMRole = { first.check(it) || other.check(it) },
            byStringRole = { first.check(it) || other.check(it) },
        )
    }

    /**
     * Combines checkers with logical AND, checking [other] only when this checker passes.
     */
    operator fun times(other: AccessChecker): AccessChecker {
        val first = this
        return Callback(
            byRole = { first.check(it) && other.check(it) },
            byRWMRole = { first.check(it) && other.check(it) },
            byStringRole = { first.check(it) && other.check(it) },
        )
    }

    /**
     * Returns a checker that passes when this checker fails.
     */
    operator fun not(): AccessChecker {
        val first = this
        return Callback(
            byRole = { !first.check(it) },
            byRWMRole = { !first.check(it) },
            byStringRole = { !first.check(it) },
        )
    }

    /**
     * Negates this checker, just like [not].
     */
    operator fun unaryMinus(): AccessChecker = not()

    /**
     * Checks `this || !other`, evaluating [other] only when this checker fails.
     * Use `this * !other` to require this checker to pass and [other] to fail.
     */
    operator fun minus(other: AccessChecker): AccessChecker {
        return this + (-other)
    }
}
