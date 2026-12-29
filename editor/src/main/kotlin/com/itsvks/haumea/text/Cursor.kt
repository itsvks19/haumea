package com.itsvks.haumea.text

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * A caret or selection range expressed in 0-based UTF-16 document offsets.
 *
 * [anchor] is the stationary end of a selection, [cursor] is the moving caret end.
 */
@Immutable
@Serializable
data class Cursor(
    val anchor: Int,
    val cursor: Int,
) {
    val start get() = if (anchor <= cursor) anchor else cursor
    val end get() = if (anchor >= cursor) anchor else cursor

    val hasSelection: Boolean get() = anchor != cursor
}
