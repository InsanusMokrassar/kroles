package dev.inmo.kroles.roles.rwm

import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

/**
 * Suspending predicate over the rights of one RWM role. For example, `RightsChecker { it.w }`
 * requires write access and accepts additional flags.
 *
 * [AccessChecker.RWMRightsOnly] and the permission checks [isAccessAllowed] and [isIdentifierAllowed]
 * pass [RWMRole.AccessRights]. [getAllowedIdentifiers] passes the raw rights string. If you override
 * both forms of [invoke], keep their results consistent for the same rights.
 */
fun interface RightsChecker {
    /**
     * Checks whether the given [rights] satisfy this checker.
     */
    suspend operator fun invoke(rights: RWMRole.AccessRights): Boolean
    /**
     * Checks the rights represented by a raw [rights] string by parsing it into access rights first.
     */
    suspend operator fun invoke(rights: String): Boolean = invoke(RWMRole.AccessRights(rights))

    /**
     * Tests [other] on the same rights only if this checker fails.
     */
    operator fun plus(other: RightsChecker): RightsChecker {
        val first = this
        return RightsChecker { first(it) || other(it) }
    }

    /**
     * Requires both checks to pass on the same rights. Skips [other] if this checker fails.
     */
    operator fun times(other: RightsChecker): RightsChecker {
        val first = this
        return RightsChecker { first(it) && other(it) }
    }

    /**
     * Accepts the rights rejected by this checker.
     */
    operator fun not(): RightsChecker {
        val first = this
        return RightsChecker { !first(it) }
    }

    /**
     * Default checker that passes when the requested rights are contained in the granted `rights`.
     * For example, `RightsChecker("rw")("r")` is true and `RightsChecker("r")("rw")` is false.
     * Character order, repetitions and unrecognized characters do not affect the result.
     * A request with no recognized flags always passes.
     *
     * @property rights The granted access rights against which incoming requests are checked.
     */
    @Serializable
    @JvmInline
    value class Default(private val rights: RWMRole.AccessRights) : RightsChecker {
        override suspend fun invoke(rights: RWMRole.AccessRights): Boolean = rights in this.rights
        override suspend fun invoke(rights: String): Boolean = invoke(RWMRole.AccessRights(rights))
    }

    companion object {
        /**
         * Creates a [Default] checker for the given granted [rights].
         */
        operator fun invoke(rights: RWMRole.AccessRights) = Default(rights)
        /**
         * Creates a [Default] checker from a raw granted [rights] string.
         */
        operator fun invoke(rights: String) = invoke(RWMRole.AccessRights(rights))
        /**
         * Creates a [Default] checker from the individual granted read/write/manage flags.
         */
        operator fun invoke(read: Boolean, write: Boolean, manage: Boolean) = Default(
            RWMRole.AccessRights(
                read,
                write,
                manage
            )
        )
    }
}
