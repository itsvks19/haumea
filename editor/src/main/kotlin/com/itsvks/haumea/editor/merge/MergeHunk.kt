package com.itsvks.haumea.editor.merge

import androidx.compose.runtime.Immutable

/**
 * Line ranges across `base`, `ours`, and `theirs` for a single 3-way merge hunk.
 */
@Immutable
data class MergeHunk(
    val kind: MergeHunkKind,
    val baseStart: Int,
    val baseEnd: Int,
    val oursStart: Int,
    val oursEnd: Int,
    val theirsStart: Int,
    val theirsEnd: Int,
) {
    val isConflict: Boolean get() = kind == MergeHunkKind.Conflict
    val baseCount: Int get() = (baseEnd - baseStart).coerceAtLeast(0)
    val oursCount: Int get() = (oursEnd - oursStart).coerceAtLeast(0)
    val theirsCount: Int get() = (theirsEnd - theirsStart).coerceAtLeast(0)
}
