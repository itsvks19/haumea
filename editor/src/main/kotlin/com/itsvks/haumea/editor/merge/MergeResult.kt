package com.itsvks.haumea.editor.merge

import androidx.compose.runtime.Immutable

/**
 * Outcome of comparing base, ours, and theirs documents in a 3-way merge.
 *
 * @property hunks All sections in document order, including unchanged and auto-merged ranges.
 * @property conflicts Sections where ours and theirs disagree and need resolution.
 * @property autoMergedOurs Number of sections taken automatically from ours.
 * @property autoMergedTheirs Number of sections taken automatically from theirs.
 * @property autoMergedBoth Number of sections where both sides made the same change.
 */
@Immutable
data class MergeResult(
    val hunks: List<MergeHunk> = emptyList(),
    val conflicts: List<MergeHunk> = emptyList(),
    val autoMergedOurs: Int = 0,
    val autoMergedTheirs: Int = 0,
    val autoMergedBoth: Int = 0,
) {
    val hasConflicts: Boolean get() = conflicts.isNotEmpty()

    companion object {
        val Empty = MergeResult()
    }
}
