package com.itsvks.haumea.editor.diff

import androidx.compose.runtime.Immutable

/**
 * Line range pair comparing a section of the original document against the modified document.
 *
 * Line indices are 0-based with exclusive end values.
 */
@Immutable
data class DiffRange(
    val oldStart: Int,
    val oldEnd: Int,
    val newStart: Int,
    val newEnd: Int,
    val kind: DiffOpKind,
) {
    val oldCount: Int get() = (oldEnd - oldStart).coerceAtLeast(0)
    val newCount: Int get() = (newEnd - newStart).coerceAtLeast(0)
    val isChange: Boolean get() = kind != DiffOpKind.Equal
}
