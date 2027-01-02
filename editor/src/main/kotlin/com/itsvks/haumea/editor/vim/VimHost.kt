package com.itsvks.haumea.editor.vim

import com.itsvks.haumea.editor.settings.VimOptions

internal enum class VimScrollAlignment {
    Top,
    Center,
    Bottom,
}

internal sealed interface VimKey {
    data class CharKey(
        val char: Char,
        val ctrl: Boolean = false,
        val alt: Boolean = false,
    ) : VimKey

    data object Escape : VimKey
    data object Enter : VimKey
    data object Backspace : VimKey
    data object Delete : VimKey
    data object Tab : VimKey
    data object ShiftTab : VimKey
    data object Left : VimKey
    data object Right : VimKey
    data object Up : VimKey
    data object Down : VimKey
    data object Home : VimKey
    data object End : VimKey
    data object PageUp : VimKey
    data object PageDown : VimKey
}

internal interface VimHost {
    val length: Int
    val lineCount: Int
    val readOnly: Boolean
    val options: VimOptions
    val indentSize: Int
    val useTabs: Boolean

    val cursor: Int
    val anchor: Int

    fun lineOf(offset: Int): Int
    fun lineStart(line: Int): Int
    fun lineText(line: Int): String
    fun substring(start: Int, end: Int): String

    fun replace(start: Int, end: Int, text: String, cursorAfter: Int = -1)
    fun setCursor(offset: Int)
    fun setSelection(anchor: Int, cursor: Int)
    fun setVisualCaretOffset(offset: Int) {}

    fun undo(): Boolean
    fun redo(): Boolean
    fun beginUndoGroup()
    fun endUndoGroup()

    fun toggleLineComment(startLine: Int, endLine: Int): Boolean

    fun scrollLines(deltaLines: Int)
    fun alignLineInViewport(line: Int, alignment: VimScrollAlignment)
    fun viewportLines(): Int
    fun firstVisibleLine(): Int

    /**
     * Steps [delta] visible (unfolded) lines from [fromLine], treating each closed fold as a
     * single line like Vim. Clamps at document bounds.
     */
    fun stepVisibleLine(fromLine: Int, delta: Int): Int {
        if (lineCount <= 0) return 0
        return (fromLine + delta).coerceIn(0, lineCount - 1)
    }

    fun findMatch(query: String, ignoreCase: Boolean, fromOffset: Int, forward: Boolean): IntRange?
    fun highlightSearch(query: String, ignoreCase: Boolean)
    fun syncActiveSearchMatch(offset: Int) {}
    fun clearSearchHighlight()

    fun readSystemClipboard(): String? = null
    fun writeSystemClipboard(text: String) {}

    /**
     * Applies a `:set` command option. Returns a status message on success or an error string
     * prefixed with `E:` when unknown/invalid.
     */
    fun applySetOption(raw: String): String

    fun onUiStateChanged(uiState: VimUiState) {}
    fun onModeChanged(mode: VimMode) {}
    fun onCommand(command: String) {}
    fun onExitInsertLikeMode() {}
}
