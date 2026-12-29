package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.text.TextRange

internal fun EditorState.selectedTextImpl(): String {
    if (extraCursors.isEmpty()) return buffer.substring(selStart, selEnd)
    val sb = StringBuilder()
    var first = true
    for (c in allCursors) {
        if (!c.hasSelection) continue
        if (!first) sb.append('\n')
        sb.append(buffer.substring(c.start, c.end))
        first = false
    }
    return sb.toString()
}

internal fun EditorState.wordRangeAtImpl(offset: Int): TextRange? {
    if (length <= 0) return null
    val off = offset.coerceIn(0, length)
    val line = buffer.lineOf(off)
    val lineStart = buffer.lineStart(line)
    val text = buffer.line(line)
    val len = text.length
    if (len == 0) return null
    val col = (off - lineStart).coerceIn(0, len)
    val probe = when {
        col < len && text[col].isIdentifierChar() -> col
        col > 0 && text[col - 1].isIdentifierChar() -> col - 1
        else -> return null
    }
    var s = probe
    var e = probe + 1
    while (s > 0 && text[s - 1].isIdentifierChar()) s--
    while (e < len && text[e].isIdentifierChar()) e++
    return TextRange(line, s, line, e)
}

internal fun EditorState.prefixBeforeCursorImpl(): String {
    if (length <= 0) return ""
    val line = buffer.lineOf(selStart)
    val lineStart = buffer.lineStart(line)
    val col = (selStart - lineStart).coerceAtLeast(0)
    val text = buffer.line(line)
    var s = col.coerceAtMost(text.length)
    while (s > 0 && text[s - 1].isIdentifierChar()) s--
    return text.substring(s, col.coerceAtMost(text.length))
}

internal fun EditorState.textBeforeCursorOnLineImpl(): String {
    if (length <= 0) return ""
    val line = buffer.lineOf(cursor)
    val col = (cursor - buffer.lineStart(line)).coerceAtLeast(0)
    val text = buffer.line(line)
    return text.substring(0, col.coerceAtMost(text.length))
}

internal fun EditorState.textInRangeImpl(range: TextRange): String {
    if (length <= 0) return ""
    val sl = range.startLine.coerceIn(0, (lineCount - 1).coerceAtLeast(0))
    val el = range.endLine.coerceIn(sl, (lineCount - 1).coerceAtLeast(0))
    val s = (buffer.lineStart(sl) + range.startColumn.coerceIn(0, buffer.line(sl).length)).coerceIn(0, length)
    val e = (buffer.lineStart(el) + range.endColumn.coerceIn(0, buffer.line(el).length)).coerceIn(s, length)
    return buffer.substring(s, e)
}

internal fun EditorState.lineTextImpl(line: Int): String {
    if (lineCount <= 0) return ""
    return buffer.line(line.coerceIn(0, lineCount - 1))
}

internal fun EditorState.linesImpl(startLine: Int, endLine: Int): List<String> {
    if (lineCount <= 0) return emptyList()
    val s = startLine.coerceIn(0, lineCount)
    val e = endLine.coerceIn(s, lineCount)
    if (e <= s) return emptyList()
    return buffer.lines(s, e)
}
