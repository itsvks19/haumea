package com.itsvks.haumea.language

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.itsvks.haumea.text.TextRange

/**
 * Color literal detected in a document, used to render inline color swatches
 * or open a color picker.
 *
 * @property range Source range covering the color literal.
 * @property color Resolved color value represented by [range].
 */
@Immutable
data class DocumentColor(
    val range: TextRange,
    val color: Color,
)
