package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * Summary of the differences between an original and a modified document.
 *
 * @property ops All ranges in document order, including unchanged sections.
 * @property hunks Only the changed ranges.
 * @property inlineSpans Character-level highlights within changed lines.
 * @property additions Total number of added or replaced lines in the modified document.
 * @property deletions Total number of removed or replaced lines in the original document.
 */
@Immutable
data class DiffResult(
    val ops: List<DiffRange> = emptyList(),
    val hunks: List<DiffRange> = emptyList(),
    val inlineSpans: List<DiffInlineSpan> = emptyList(),
    val additions: Int = 0,
    val deletions: Int = 0,
) {
    val isIdentical: Boolean get() = hunks.isEmpty()

    companion object {
        val Empty = DiffResult()
    }
}
