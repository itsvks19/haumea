package com.itsvks.haumea.editor.internal

import android.icu.text.BreakIterator
import androidx.compose.ui.geometry.Offset
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.mayContainBidi
import com.itsvks.haumea.text.pickVisualNeighborOffset
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal fun EditorState.goToPositionImpl(
    line: Int,
    column: Int,
    oneBased: Boolean,
    centerVertically: Boolean,
) {
    val zeroLine = (if (oneBased) line - 1 else line).coerceIn(0, max(0, lineCount - 1))
    val zeroCol = (if (oneBased) column - 1 else column).coerceAtLeast(0)
    moveCursorToPosition(zeroLine, zeroCol, extend = false)

    if (centerVertically && viewportHeight > 0f) {
        val curLineH = lineHeightPx.coerceAtLeast(1f)
        val maxY = maxScrollYPxD(curLineH, viewportHeight.toFloat())
        setScrollYD((visualIndex.prefixSum(zeroLine).toDouble() * curLineH.toDouble() - viewportHeight * 0.33).coerceIn(0.0, maxY))
        version++
    } else {
        scrollToLine(zeroLine)
    }
}

internal fun EditorState.moveCursorToImpl(offset: Int, extend: Boolean) {
    extraCursors = emptyList()
    selectionExpandStack.clear()
    cursor = offset.coerceIn(0, length)
    if (!extend) anchor = cursor
    val diagOpts = settings.inlineDiagnostics
    if (diagOpts.enabled &&
        diagOpts.onlyCurrentLine &&
        diagOpts.position == InlineDiagnosticsPosition.BelowLine &&
        diagnosticsByLine.size() > 0
    ) {
        refreshSelectionInfo()
    }
    clearLinkedEditingIfOutside()
    val cLine = buffer.lineOf(cursor)
    revealLine(cLine)
    composingStart = -1
    composingEnd = -1
    touchCaret()
    emitEvent { SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)) }
    imeSync?.invoke()
}

internal fun EditorState.moveCursorToPositionImpl(line: Int, column: Int, extend: Boolean) {
    val targetLine = line.coerceIn(0, max(0, lineCount - 1))
    revealLine(targetLine)
    val start = buffer.lineStart(targetLine)
    val lineLen = buffer.line(targetLine).length
    moveCursorTo(start + column.coerceIn(0, lineLen), extend)
}

private fun EditorState.moveAllCursors(extend: Boolean, targetFor: (Cursor) -> Int) {
    val nextPrimary = targetFor(Cursor(anchor, cursor)).coerceIn(0, length)
    val p = Cursor(if (extend) anchor else nextPrimary, nextPrimary)
    val nextExtras = ArrayList<Cursor>(extraCursors.size)
    for (c in extraCursors) {
        val nt = targetFor(c).coerceIn(0, length)
        nextExtras.add(Cursor(if (extend) c.anchor else nt, nt))
    }
    applyMergedCursors(p, nextExtras)
    clearLinkedEditingIfOutside()
}

private fun EditorState.horizontalTarget(c: Cursor, forward: Boolean, extend: Boolean): Int {
    if (c.hasSelection && !extend) return if (forward) c.end else c.start
    val next = boundary(c.cursor, forward)
    val targetLine = buffer.lineOf(next)
    if (isLineHidden(targetLine)) {
        val visible = if (forward) visualIndex.nextVisibleLine(targetLine)
        else visualIndex.prevVisibleLine(targetLine)
        if (visible >= 0) {
            return if (forward) buffer.lineStart(visible)
            else buffer.lineStart(visible) + buffer.line(visible).length
        }
    }
    return next
}

private fun EditorState.verticalTarget(c: Cursor, delta: Int): Int {
    val line = buffer.lineOf(c.cursor)
    val lineStart = buffer.lineStart(line)
    val col = c.cursor - lineStart

    if (settings.wordWrap && (delta == 1 || delta == -1)) {
        val cl = cache.get(line)
        val layout = cl?.layout

        if (cl != null && layout != null && cl.visualLines > 1) {
            val dispCol = cl.documentToDisplay(col.coerceIn(0, cl.text.length))
            val vLine = layout.getLineForOffset(dispCol)
            val targetVLine = vLine + delta

            if (targetVLine in 0 until cl.visualLines) {
                val x = layout.getHorizontalPosition(dispCol, true)
                val targetY = (layout.getLineTop(targetVLine) + layout.getLineBottom(targetVLine)) * 0.5f
                val newDispCol = layout.getOffsetForPosition(Offset(x, targetY))
                val newDocCol = cl.displayToDocument(newDispCol).coerceIn(0, cl.text.length)
                return lineStart + newDocCol
            }
        }
    }

    var target = line
    val steps = abs(delta)

    repeat(steps) {
        val next = if (delta > 0) visualIndex.nextVisibleLine(target) else visualIndex.prevVisibleLine(target)
        if (next < 0) return if (delta > 0) length else 0
        target = next
    }

    return buffer.lineStart(target) + min(col, buffer.line(target).length)
}

private fun EditorState.wordHorizontalTarget(c: Cursor, forward: Boolean): Int {
    val cur = c.cursor
    if (forward && cur >= length) return length
    if (!forward && cur <= 0) return 0

    val line = buffer.lineOf(cur)
    val start = buffer.lineStart(line)
    val t = buffer.line(line)
    val col = (cur - start).coerceIn(0, t.length)

    if (forward && col >= t.length) {
        val next = visualIndex.nextVisibleLine(line)
        return if (next >= 0) buffer.lineStart(next) else length
    }

    if (!forward && col == 0) {
        val prev = visualIndex.prevVisibleLine(line)
        return if (prev >= 0) buffer.lineStart(prev) + buffer.line(prev).length else 0
    }

    var idx = col
    if (forward) {
        while (idx < t.length && !t[idx].isWhitespace()) idx++
        while (idx < t.length && t[idx].isWhitespace()) idx++
    } else {
        while (idx > 0 && t[idx - 1].isWhitespace()) idx--
        while (idx > 0 && !t[idx - 1].isWhitespace()) idx--
    }
    return start + idx
}

internal fun EditorState.moveHorizontalImpl(forward: Boolean, extend: Boolean) {
    if (extraCursors.isNotEmpty()) {
        moveAllCursors(extend) { c -> horizontalTarget(c, forward, extend) }
        return
    }

    if (hasSelection && !extend) return moveCursorTo(if (forward) selEnd else selStart)

    if (!extend) {
        val line = buffer.lineOf(cursor)
        val cl = cache.get(line)
        val layout = cl?.layout

        if (cl != null && layout != null && !cl.isFastMono && mayContainBidi(cl.text)) {
            val lineStart = buffer.lineStart(line)
            val docCol = (cursor - lineStart).coerceIn(0, cl.text.length)
            val dispCol = cl.documentToDisplay(docCol)
            val vLine = layout.getLineForOffset(dispCol)
            val vStart = layout.getLineStart(vLine)
            val vEnd = layout.getLineEnd(vLine, visibleEnd = true).coerceAtLeast(vStart)
            val stops = ArrayList<Pair<Int, Float>>(vEnd - vStart + 1)
            var d = vStart

            while (d <= vEnd) {
                val docC = cl.displayToDocument(d).coerceIn(0, cl.text.length)
                stops.add(docC to layout.getCursorRect(d).left)
                if (d < vEnd && Character.isHighSurrogate(layout.layoutInput.text[d])) d += 2 else d++
            }
            val nextDocCol = pickVisualNeighborOffset(
                stops = stops,
                currentOffset = docCol,
                moveRight = forward,
            )
            if (nextDocCol != null) {
                moveCursorTo(lineStart + nextDocCol, extend = false)
                return
            }

            // At visual edge of this line: on wrapped lines fall back to logical step,
            // otherwise move to the adjacent logical line.
            if (settings.wordWrap && ((forward && vLine + 1 < cl.visualLines) || (!forward && vLine > 0))) {
                moveCursorTo(horizontalTarget(Cursor(anchor, cursor), forward, extend = false), extend = false)
            } else if (forward) {
                val nextLine = visualIndex.nextVisibleLine(line)
                if (nextLine >= 0) {
                    moveCursorTo(buffer.lineStart(nextLine), extend = false)
                } else {
                    moveCursorTo(length, extend = false)
                }
            } else {
                val prevLine = visualIndex.prevVisibleLine(line)
                if (prevLine >= 0) {
                    moveCursorTo(
                        buffer.lineStart(prevLine) + buffer.line(prevLine).length,
                        extend = false
                    )
                } else {
                    moveCursorTo(0, extend = false)
                }
            }
            return
        }
    }
    moveCursorTo(horizontalTarget(Cursor(anchor, cursor), forward, extend), extend)
}

internal fun EditorState.moveVerticalImpl(delta: Int, extend: Boolean) {
    if (extraCursors.isNotEmpty()) {
        moveAllCursors(extend) { c -> verticalTarget(c, delta) }
        return
    }
    moveCursorTo(verticalTarget(Cursor(anchor, cursor), delta), extend)
}

internal fun EditorState.moveToLineEdgeImpl(end: Boolean, extend: Boolean) {
    if (extraCursors.isNotEmpty()) {
        moveAllCursors(extend) { c ->
            val line = buffer.lineOf(c.cursor)
            val start = buffer.lineStart(line)
            if (end) start + buffer.line(line).length else start
        }
        return
    }
    val line = buffer.lineOf(cursor)
    val start = buffer.lineStart(line)
    moveCursorTo(if (end) start + buffer.line(line).length else start, extend)
}

internal fun EditorState.movePageImpl(forward: Boolean, extend: Boolean) {
    val pageLines = if (lineHeightPx > 0f && viewportHeight > 0) {
        (viewportHeight / lineHeightPx).toInt().coerceAtLeast(1) - 1
    } else 10
    moveVertical(if (forward) pageLines.coerceAtLeast(1) else -pageLines.coerceAtLeast(1), extend)
}

internal fun EditorState.moveWordHorizontalImpl(forward: Boolean, extend: Boolean) {
    if (extraCursors.isNotEmpty()) {
        moveAllCursors(extend) { c -> wordHorizontalTarget(c, forward) }
        return
    }
    moveCursorTo(wordHorizontalTarget(Cursor(anchor, cursor), forward), extend)
}

internal fun EditorState.boundary(offset: Int, forward: Boolean): Int {
    if (forward && offset >= length) return length
    if (!forward && offset <= 0) return 0
    val line = buffer.lineOf(offset)
    val start = buffer.lineStart(line)
    val t = buffer.line(line)
    val col = offset - start
    if (forward && col >= t.length) return offset + 1
    if (!forward && col == 0) return offset - 1
    val bi = BreakIterator.getCharacterInstance().apply { setText(t) }
    return start + if (forward) bi.following(col) else bi.preceding(col)
}
