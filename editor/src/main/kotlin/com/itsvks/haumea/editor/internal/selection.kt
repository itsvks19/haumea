package com.itsvks.haumea.editor.internal

import android.icu.text.BreakIterator
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.text.Cursor

internal fun EditorState.selectWordAtImpl(offset: Int) {
    extraCursors = emptyList()
    val line = buffer.lineOf(offset)
    val start = buffer.lineStart(line)
    val text = buffer.line(line)
    if (text.isEmpty()) return

    val c = (offset - start).coerceIn(0, text.length - 1)
    val bi = BreakIterator.getWordInstance().apply { setText(text) }
    val b = if (bi.isBoundary(c)) c else bi.preceding(c)
    val e = bi.following(c)
    anchor = start + b
    cursor = start + (if (e == BreakIterator.DONE) text.length else e)
    touchCaret()
    emitEvent { SelectionChanged(selStart, selEnd, line, cursor - start) }
    imeSync?.invoke()
}

internal fun EditorState.expandSelectionImpl(): Boolean {
    val curS = selStart
    val curE = selEnd
    val nextRange: Pair<Int, Int>? = if (buffer.hasGrammar) {
        val range = buffer.enclosingNodeRange(curS, curE)
        if (range.isValid) {
            val ns = range.start.coerceIn(0, length)
            val ne = range.end.coerceIn(ns, length)
            if (ns < curS || ne > curE) ns to ne else null
        } else null
    } else null

    val fallback = nextRange ?: if (!hasSelection) {
        (val startLine, val startColumn, val endColumn) = wordRangeAt(cursor) ?: return false
        val ls = buffer.lineStart(startLine)
        val ns = (ls + startColumn).coerceIn(0, length)
        val ne = (ls + endColumn).coerceIn(ns, length)
        if (ns < ne) ns to ne else null
    } else null

    val [ns, ne] = fallback ?: return false
    selectionExpandStack.addLast(Cursor(anchor, cursor))
    extraCursors = emptyList()
    anchor = ns
    cursor = ne
    revealLine(buffer.lineOf(cursor))
    composingStart = -1; composingEnd = -1
    touchCaret()
    emitEvent {
        val cLine = buffer.lineOf(cursor)
        SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine))
    }
    imeSync?.invoke()
    return true
}

internal fun EditorState.shrinkSelectionImpl(): Boolean {
    val prev = selectionExpandStack.removeLastOrNull() ?: return false
    extraCursors = emptyList()

    anchor = prev.anchor.coerceIn(0, length)
    cursor = prev.cursor.coerceIn(0, length)

    revealLine(buffer.lineOf(cursor))
    composingStart = -1
    composingEnd = -1
    touchCaret()
    emitEvent {
        val cLine = buffer.lineOf(cursor)
        SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine))
    }
    imeSync?.invoke()
    return true
}

internal fun EditorState.selectLineAtImpl(offset: Int) {
    extraCursors = emptyList()
    val line = buffer.lineOf(offset.coerceIn(0, length))
    val start = buffer.lineStart(line)
    val end = if (line + 1 < lineCount) buffer.lineStart(line + 1) else length
    anchor = start
    cursor = end
    touchCaret()
    emitEvent { SelectionChanged(selStart, selEnd, line, (cursor - start).coerceAtLeast(0)) }
    imeSync?.invoke()
}
