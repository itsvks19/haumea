package com.itsvks.haumea.text

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * 0-based document line and UTF-16 column.
 */
@Immutable
@Serializable
data class TextPosition(val line: Int, val column: Int) : Comparable<TextPosition> {
    override fun compareTo(other: TextPosition): Int {
        val cmp = line.compareTo(other.line)
        return if (cmp != 0) cmp else column.compareTo(other.column)
    }
}
