package com.itsvks.haumea.editor.vcs

import androidx.compose.runtime.Immutable

/**
 * Single contiguous change hunk between the VCS baseline and the current editor buffer.
 *
 * Line indices are 0-based, from [startLine] (inclusive) to [endLine] (exclusive). For
 * [ChangeKind.Deleted], `startLine == endLine` marks where the baseline lines were removed.
 *
 * @see DiffProvider
 */
@Immutable
data class ChangeHunk(
    val kind: ChangeKind,
    val startLine: Int,
    val endLine: Int,
    val baselineStartLine: Int,
    val baselineEndLine: Int,
    val originalText: String = "",
) {
    val lineCount: Int get() = (endLine - startLine).coerceAtLeast(0)
    val baselineLineCount: Int get() = (baselineEndLine - baselineStartLine).coerceAtLeast(0)

    /**
     * Human-readable 1-based range summary for the inline VCS diff popover.
     */
    val displayRange: String
        get() = when {
            kind == ChangeKind.Deleted -> "Deleted at line ${startLine + 1} (${baselineLineCount} ${if (baselineLineCount == 1) "line" else "lines"})"
            lineCount <= 1 -> "Line ${startLine + 1}"
            else -> "Lines ${startLine + 1}–$endLine"
        }
}
