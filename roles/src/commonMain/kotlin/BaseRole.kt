package dev.inmo.kroles.roles

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * A role identified by its exact string. Equality and hashing include the entire value,
 * so `documents.rw` and `documents.wr` are distinct roles even though they grant the same flags.
 *
 * @property plain Role text as supplied, without parsing or normalization.
 */
@Serializable(with = BaseRole.Serializer::class)
data class BaseRole(
    val plain: String
) {
    /** Encodes a role as a single string, preserving [plain] including the empty string. */
    object Serializer : KSerializer<BaseRole> {
        /** Describes the primitive string representation used on the wire. */
        override val descriptor = PrimitiveSerialDescriptor("dev.inmo.kroles.roles.BaseRole", PrimitiveKind.STRING)

        /** Writes the exact role text without an enclosing object. */
        override fun serialize(encoder: Encoder, value: BaseRole) = encoder.encodeString(value.plain)

        /** Restores the role from a string without interpreting its format. */
        override fun deserialize(decoder: Decoder): BaseRole = BaseRole(decoder.decodeString())
    }

    companion object {
        /**
         * A [BaseRole] with an empty plain string.
         */
        val EMPTY = BaseRole("")
    }
}
