package com.itsvks.haumea.style

import com.itsvks.haumea.language.DocumentColor

/**
 * Display-space range of an inline [DocumentColor] swatch placeholder inside a laid-out line.
 */
internal class ColorSwatchSpan(
    val documentColumn: Int,
    val displayStart: Int,
    val displayEnd: Int,
    val documentColor: DocumentColor,
)
