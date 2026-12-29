package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * Single row in a unified diff view.
 *
 * A line index is `-1` when the row exists only on the opposite side.
 */
@Immutable
data class DiffUnifiedRow(
    val kind: DiffRowKind,
    val oldLine: Int,
    val newLine: Int,
    val text: String,
    val hunkIndex: Int = -1,
    val collapsedRangeIndex: Int = -1,
    val collapsedCount: Int = 0,
)
