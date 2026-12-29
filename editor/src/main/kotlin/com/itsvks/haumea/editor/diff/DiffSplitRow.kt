package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * Single paired row in a side-by-side diff view.
 *
 * Line indices are `-1` when a side has no corresponding line.
 */
@Immutable
data class DiffSplitRow(
    val kind: DiffRowKind,
    val oldLine: Int,
    val newLine: Int,
    val oldText: String,
    val newText: String,
    val oldKind: DiffRowKind,
    val newKind: DiffRowKind,
    val hunkIndex: Int = -1,
    val collapsedRangeIndex: Int = -1,
    val collapsedCount: Int = 0,
)
