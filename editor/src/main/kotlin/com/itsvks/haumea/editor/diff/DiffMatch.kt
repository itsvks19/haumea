package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * A search match inside [DiffEditor].
 */
@Immutable
data class DiffMatch(
    val side: DiffSide,
    val line: Int,
    val startColumn: Int,
    val endColumn: Int,
)
