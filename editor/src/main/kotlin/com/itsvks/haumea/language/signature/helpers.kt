package com.itsvks.haumea.language.signature

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Resolves the UTF-16 range of [param] inside [signatureLabel], from start (inclusive) to end
 * (exclusive).
 */
internal fun resolveActiveParameterRange(
    signatureLabel: String,
    param: SignatureParameter,
): IntRange? {
    val explicit = param.labelRange
    if (explicit != null) {
        val start = explicit.first
        val end = explicit.last

        if (start in 0..<end && end <= signatureLabel.length) {
            return start until end
        }
    }

    if (param.label.isEmpty()) return null

    val idx = signatureLabel.indexOf(param.label)
    return if (idx >= 0) idx until (idx + param.label.length) else null
}


internal fun buildHighlightedSignature(
    signature: SignatureInfo,
    activeParameter: Int,
    highlightColor: Color,
): AnnotatedString {
    val label = signature.label
    val param = signature.parameters.getOrNull(activeParameter) ?: return AnnotatedString(label)
    val range = resolveActiveParameterRange(label, param) ?: return AnnotatedString(label)

    val builder = AnnotatedString.Builder(label)
    builder.addStyle(
        SpanStyle(
            color = highlightColor,
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline,
        ),
        range.first,
        range.last + 1,
    )
    return builder.toAnnotatedString()
}
