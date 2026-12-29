package com.itsvks.haumea.internal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

internal object SpTextUnitSerializer : KSerializer<TextUnit> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.itsvks.haumea.TextUnitSp", PrimitiveKind.FLOAT)

    override fun serialize(encoder: Encoder, value: TextUnit) {
        encoder.encodeFloat(if (value == TextUnit.Unspecified) Float.NaN else value.value)
    }

    override fun deserialize(decoder: Decoder): TextUnit {
        val v = decoder.decodeFloat()
        return if (v.isNaN()) TextUnit.Unspecified else v.sp
    }
}

internal object DpSerializer : KSerializer<Dp> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.itsvks.haumea.Dp", PrimitiveKind.FLOAT)

    override fun serialize(encoder: Encoder, value: Dp) {
        encoder.encodeFloat(if (value == Dp.Unspecified) Float.NaN else value.value)
    }

    override fun deserialize(decoder: Decoder): Dp {
        val v = decoder.decodeFloat()
        return if (v.isNaN()) Dp.Unspecified else v.dp
    }
}

internal object ComposeColorSerializer : KSerializer<Color> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.itsvks.haumea.Color", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Color) {
        if (value == Color.Unspecified) {
            encoder.encodeString("unspecified")
        } else {
            val argb = value.toArgb().toLong() and 0xFFFF_FFFFL
            encoder.encodeString(String.format("#%08X", argb))
        }
    }

    override fun deserialize(decoder: Decoder): Color {
        val raw = decoder.decodeString().trim()
        if (raw.equals("unspecified", ignoreCase = true) || raw.isEmpty()) return Color.Unspecified
        val hex = raw.removePrefix("#")
        val parsed = hex.toLongOrNull(16) ?: return Color.Unspecified
        val argb = if (hex.length == 6) (0xFF00_0000L or parsed) else parsed
        return Color(argb.toInt())
    }
}

internal object FontFamilySerializer : KSerializer<FontFamily> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.itsvks.haumea.FontFamily", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: FontFamily) {
        val name = when (value) {
            FontFamily.Default -> "default"
            FontFamily.SansSerif -> "sans-serif"
            FontFamily.Serif -> "serif"
            FontFamily.Cursive -> "cursive"
            else -> "monospace"
        }
        encoder.encodeString(name)
    }

    override fun deserialize(decoder: Decoder): FontFamily = when (decoder.decodeString().lowercase()) {
        "default" -> FontFamily.Default
        "sans-serif" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        "cursive" -> FontFamily.Cursive
        else -> FontFamily.Monospace
    }
}
