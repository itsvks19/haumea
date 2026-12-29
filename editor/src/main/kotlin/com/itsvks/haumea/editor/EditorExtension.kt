package com.itsvks.haumea.editor

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.SpanStyle

/**
 * Character-range style decoration emitted by an [EditorExtension] for a single line.
 *
 * Columns are 0-based UTF-16 offsets from [startColumn] (inclusive) to [endColumn] (exclusive).
 */
@Immutable
data class LineSpanDecoration(
    val startColumn: Int,
    val endColumn: Int,
    val style: SpanStyle,
)

/**
 * Hook for adding custom text styles per line on top of syntax highlighting, such as keyword
 * highlights or trailing-whitespace tints.
 *
 * Attach and detach it with [EditorState.addExtension] and [EditorState.removeExtension].
 */
interface EditorExtension {

    /**
     * Stable identifier for this extension.
     */
    val id: String

    /**
     * Called once when attached via [EditorState.addExtension].
     */
    fun onAttach(state: EditorState) {}

    /**
     * Called once when detached via [EditorState.removeExtension].
     */
    fun onDetach(state: EditorState) {}

    /**
     * Appends extra [LineSpanDecoration]s for [line] (drawn on top of syntax highlighting).
     * Results are cached per line until invalidated.
     */
    fun decorateLine(line: Int, text: String, out: MutableList<LineSpanDecoration>) {}
}
