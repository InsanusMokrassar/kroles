package dev.inmo.kroles.repos

import dev.inmo.kroles.roles.BaseRole
import dev.inmo.micro_utils.common.Either
import dev.inmo.micro_utils.common.mapOnFirst
import dev.inmo.micro_utils.common.mapOnSecond
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.jvm.JvmInline

/**
 * String identifier of a [BaseRoleSubject.Direct] subject (for example, a user id).
 */
typealias BaseRolSubjectDirectIdentifier = String

/**
 * Recipient of a direct grant. A [Direct] subject and an [OtherRole] subject with the same
 * [rawValue] are distinct keys.
 *
 * Granting a role to an [OtherRole] lets every holder of the subject role inherit the grant.
 * For example, granting `reader` to `editor` gives every editor the reader role.
 */
@Serializable
sealed interface BaseRoleSubject {
    /**
     * The raw identifier for [Direct] or the plain role value for [OtherRole]. Keep the subject
     * type alongside this value when storing or transporting it.
     */
    val rawValue: String

    companion object {
        /**
         * Creates a [Direct] subject from the given raw [identifier].
         */
        operator fun invoke(identifier: BaseRolSubjectDirectIdentifier) = Direct(identifier)
        /**
         * Creates an [OtherRole] subject wrapping the given [role].
         */
        operator fun invoke(role: BaseRole) = OtherRole(role)
        /**
         * Maps the first variant of [either] to [Direct] and the second to [OtherRole].
         */
        operator fun invoke(either: Either<BaseRolSubjectDirectIdentifier, BaseRole>) = either.mapOnFirst {
            invoke(it)
        } ?: either.mapOnSecond {
            invoke(it)
        } ?: error("Unable to detect what to use in role subject creation with $either")
    }

    /**
     * Role subject serialized under the subtype name `RoleSubject`.
     *
     * @property role Role whose holders inherit grants made to this subject.
     */
    @Serializable
    @SerialName("RoleSubject")
    @JvmInline
    value class OtherRole(val role: BaseRole) : BaseRoleSubject { override val rawValue: String get() = role.plain }

    /**
     * Direct subject serialized under the subtype name `CommonSubject`.
     *
     * @property identifier Application-defined identifier, such as a user ID.
     */
    @Serializable
    @SerialName("CommonSubject")
    @JvmInline
    value class Direct(val identifier: BaseRolSubjectDirectIdentifier) : BaseRoleSubject { override val rawValue: String get() = identifier }
}