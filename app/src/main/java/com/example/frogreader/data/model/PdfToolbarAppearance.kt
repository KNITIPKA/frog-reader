package com.example.frogreader.data.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable(with = PdfToolbarAppearanceSerializer::class)
enum class PdfToolbarAppearance { SOLID, CLEAR }

internal object PdfToolbarAppearanceSerializer : KSerializer<PdfToolbarAppearance> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("PdfToolbarAppearance", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: PdfToolbarAppearance) {
        encoder.encodeString(value.name)
    }

    override fun deserialize(decoder: Decoder): PdfToolbarAppearance {
        val raw = decoder.decodeString()
        return PdfToolbarAppearance.entries.firstOrNull { it.name == raw } ?: PdfToolbarAppearance.SOLID
    }
}
