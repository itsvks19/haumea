package com.itsvks.haumea.language.fold

import androidx.compose.runtime.Immutable

/**
 * A collapsible range of lines in the editor.
 *
 * @property startLine 0-based index of the header line that remains visible when collapsed.
 * @property endLine 0-based index of the last line included in the foldable region.
 * @property kind Category of the foldable region. Defaults to [FoldKind.Region].
 * @property collapsedText Placeholder text rendered inline when the region is folded.
 *   Defaults to `"..."`.
 */
@Immutable
data class FoldRange(
    val startLine: Int,
    val endLine: Int,
    val kind: FoldKind = FoldKind.Region,
    val collapsedText: String = "...",
)
