package com.itsvks.haumea.text

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Text range in 0-based lines and UTF-16 columns, starting at [startLine]/[startColumn]
 * (inclusive) and ending at [endLine]/[endColumn] (exclusive).
 */
@Immutable
@Serializable
data class TextRange(
    val startLine: Int,
    val startColumn: Int,
    val endLine: Int,
    val endColumn: Int,
) {
    val isSingleLine: Boolean get() = startLine == endLine

    fun overlapsLine(line: Int): Boolean = line in startLine..endLine

    fun contains(line: Int, column: Int): Boolean {
        if (line !in startLine..endLine) return false
        if (line == startLine && column < startColumn) return false
        if (line == endLine && column >= endColumn) return false
        return true
    }

    operator fun contains(position: TextPosition) = contains(position.line, position.column)

    /**
     * Returns the clamped column range on [line] from start (inclusive) to end (exclusive), or
     * null if empty.
     */
    fun segmentOnLine(line: Int, lineLength: Int): IntRange? {
        if (!overlapsLine(line)) return null
        val s = if (line == startLine) startColumn.coerceIn(0, lineLength) else 0
        val e = if (line == endLine) endColumn.coerceIn(s, lineLength) else lineLength
        return if (s < e || (line < endLine && lineLength == 0)) s..e else null
    }
}
