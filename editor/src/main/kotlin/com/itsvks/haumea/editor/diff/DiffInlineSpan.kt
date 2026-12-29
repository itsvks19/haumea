package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * Highlighted character range within a changed line indicating an inline edit.
 */
@Immutable
data class DiffInlineSpan(
    val side: DiffSide,
    val line: Int,
    val startColumn: Int,
    val endColumn: Int,
)
