package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.MAX_CURSORS
import com.itsvks.haumea.text.buildColumnBoxCursors
import com.itsvks.haumea.text.findNextOccurrence
import com.itsvks.haumea.text.mergeWithPrimary
import kotlin.math.min

internal class CursorEdit(
    val start: Int,
    val end: Int,
    val text: String,
    val caretOffset: Int,
    val isPrimary: Boolean,
    val wrapSelection: Boolean = false,
)

internal fun EditorState.applyMergedCursors(
    primary: Cursor,
    extras: List<Cursor>,
    reveal: Boolean = true,
) {
    val [mergedPrimary, mergedExtras] = extras.mergeWithPrimary(primary, length)
    anchor = mergedPrimary.anchor
    cursor = mergedPrimary.cursor
    extraCursors = mergedExtras
    composingStart = -1
    composingEnd = -1

    if (reveal) {
        val cLine = buffer.lineOf(cursor)
        revealLine(cLine)
        touchCaret()
    } else {
        caretOn = true
    }

    version++
    if (hasEventListeners) {
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }
    imeSync?.invoke()
}

internal fun EditorState.addCursorImpl(offset: Int, anchorOffset: Int) {
    val newCursor = Cursor(anchorOffset, offset)
    val nextExtras = ArrayList<Cursor>(extraCursors.size + 1)
    nextExtras.addAll(extraCursors)
    nextExtras.add(newCursor)
    applyMergedCursors(Cursor(anchor, cursor), nextExtras)
}

internal fun EditorState.setCursorsImpl(cursors: List<Cursor>) {
    if (cursors.isEmpty()) {
        clearExtraCursors()
        return
    }
    val primary = cursors.last()
    val extras = if (cursors.size > 1) cursors.subList(0, cursors.size - 1) else emptyList()
    applyMergedCursors(primary, extras)
}

internal fun EditorState.clearExtraCursorsImpl(): Boolean {
    if (extraCursors.isEmpty()) return false
    extraCursors = emptyList()
    version++
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.addNextOccurrenceImpl(): Boolean {
    if (!hasSelection) {
        (val startLine, val startColumn, val endColumn) = wordRangeAt(cursor) ?: return false
        val lineStart = buffer.lineStart(startLine)
        val s = lineStart + startColumn
        val e = lineStart + endColumn
        if (s == e) return false
        applyMergedCursors(Cursor(s, e), extraCursors)
        return true
    }

    val needle = buffer.substring(selStart, selEnd)
    if (needle.isEmpty()) return false

    val existing = allCursors
    val searchFrom = existing.last().end
    val found = findNextMatchOffset(needle, searchFrom, existing) ?: return false
    val oldPrimary = Cursor(anchor, cursor)
    val nextExtras = ArrayList<Cursor>(extraCursors.size + 1)
    nextExtras.addAll(extraCursors)
    nextExtras.add(oldPrimary)

    // make the newly added occurrence the primary cursor so viewport scrolls to it
    applyMergedCursors(Cursor(found, found + needle.length), nextExtras)
    return true
}

internal fun EditorState.selectAllOccurrencesImpl(): Int {
    if (!hasSelection) {
        (val startLine, val startColumn, val endColumn) = wordRangeAt(cursor) ?: return 0
        val lineStart = buffer.lineStart(startLine)
        val s = lineStart + startColumn
        val e = lineStart + endColumn
        if (s == e) return 0
        anchor = s
        cursor = e
    }

    val needle = buffer.substring(selStart, selEnd)
    if (needle.isEmpty()) return 0

    val matches = findAllLiteralOffsets(needle, MAX_CURSORS)
    if (matches.isEmpty()) return 0

    val curPrimary = Cursor(anchor, cursor)
    val primaryStart = curPrimary.start
    var newPrimary = curPrimary
    val extras = ArrayList<Cursor>((matches.size - 1).coerceAtLeast(0))

    for (start in matches) {
        val c = Cursor(start, start + needle.length)
        if (start == primaryStart) newPrimary = c
        else extras.add(c)
    }

    applyMergedCursors(newPrimary, extras)
    return cursorCount
}

internal fun EditorState.addCursorVertically(delta: Int): Boolean {
    val sorted = allCursors
    val edge = if (delta < 0) sorted.first() else sorted.last()

    val line = buffer.lineOf(edge.cursor)
    val col = edge.cursor - buffer.lineStart(line)
    val target = if (delta < 0) visualIndex.prevVisibleLine(line) else visualIndex.nextVisibleLine(line)
    if (target < 0) return false

    val newOff = buffer.lineStart(target) + min(col, buffer.line(target).length)
    val prevPrimary = Cursor(anchor, cursor)
    val nextExtras = ArrayList<Cursor>(extraCursors.size + 1)
    nextExtras.addAll(extraCursors)
    nextExtras.add(prevPrimary)

    applyMergedCursors(Cursor(newOff, newOff), nextExtras)
    return true
}

internal fun EditorState.selectColumnBoxImpl(
    startLine: Int,
    startCol: Int,
    endLine: Int,
    endCol: Int,
    skipShortLines: Boolean,
    reveal: Boolean = true,
): Int {
    val box = buildColumnBoxCursors(
        startLine = startLine,
        startColumn = startCol,
        endLine = endLine,
        endColumn = endCol,
        lineCount = lineCount,
        lineLength = { ln -> buffer.line(ln).length },
        lineStart = { ln -> buffer.lineStart(ln) },
        isLineHidden = { ln -> isLineHidden(ln) },
        skipShortLines = skipShortLines,
    )

    if (box.isEmpty()) return 0
    val primary = box.last()
    val extras = if (box.size > 1) box.subList(0, box.size - 1) else emptyList()
    applyMergedCursors(primary, extras, reveal = reveal)
    return cursorCount
}

internal fun EditorState.extendColumnSelectionVerticallyImpl(delta: Int): Boolean {
    if (delta == 0 || lineCount <= 0) return false
    val sorted = allCursors
    val edge = if (delta < 0) sorted.first() else sorted.last()
    val edgeLine = buffer.lineOf(edge.cursor)
    val targetLine = if (delta < 0) visualIndex.prevVisibleLine(edgeLine) else visualIndex.nextVisibleLine(edgeLine)
    if (targetLine < 0) return false

    val edgeLineStart = buffer.lineStart(edgeLine)
    val aCol = (edge.anchor - edgeLineStart).coerceAtLeast(0)
    val cCol = (edge.cursor - edgeLineStart).coerceAtLeast(0)

    val targetLen = buffer.line(targetLine).length
    val targetStart = buffer.lineStart(targetLine)
    val newCursor = Cursor(
        anchor = targetStart + aCol.coerceIn(0, targetLen),
        cursor = targetStart + cCol.coerceIn(0, targetLen),
    )
    val prevPrimary = Cursor(anchor, cursor)
    val nextExtras = ArrayList<Cursor>(extraCursors.size + 1)
    nextExtras.addAll(extraCursors)
    nextExtras.add(prevPrimary)

    applyMergedCursors(newCursor, nextExtras)
    return true
}

private fun EditorState.findNextMatchOffset(
    needle: String,
    searchFrom: Int,
    existing: List<Cursor>,
): Int? {
    if (length <= EditorState.SYNC_SEARCH_LIMIT) {
        return findNextOccurrence(
            text = buffer.substring(0, length),
            needle = needle,
            searchFrom = searchFrom,
            existing = existing,
        )
    }
    val offsets = findAllLiteralOffsets(needle, existing.size + 16)
    if (offsets.isEmpty()) return null

    fun conflicts(s: Int, e: Int): Boolean {
        for (c in existing) if (s < c.end && e > c.start) return true
        return false
    }

    for (s in offsets) {
        if (s >= searchFrom && !conflicts(s, s + needle.length)) return s
    }

    for (s in offsets) {
        if (s < searchFrom && !conflicts(s, s + needle.length)) return s
    }
    return null
}

private fun EditorState.findAllLiteralOffsets(needle: String, maxMatches: Int): List<Int> {
    val snap = buffer.snapshot()

    return try {
        val flat = snap.findAll(
            query = needle,
            matchCase = true,
            wholeWord = false,
            useRegex = false,
            maxMatches = maxMatches.coerceAtLeast(1),
        )
        val count = flat.size / 6
        val out = ArrayList<Int>(count)
        for (i in 0 until count) {
            out.add(flat[i * 6])
        }
        out
    } finally {
        snap.free()
    }
}

internal fun EditorState.applyBatchedCursorEdits(
    edits: List<CursorEdit>,
    sync: Boolean = true,
) {
    if (readOnly || edits.isEmpty()) return
    val ascending = edits.sortedWith(compareBy({ it.start }, { it.end }, { if (it.isPrimary) 0 else 1 }))

    val hasNewline = ascending.any { '\n' in it.text }
    recordUndo(if (hasNewline) "\n" else ascending.first().text)

    val oldLength = length
    val oldCount = lineCount
    val minStart = ascending.first().start
    val hasGrammar = buffer.hasGrammar
    val checkFolds = hasGrammar && settings.autoFoldEnabled && !useLspFolds
    var mayChangeFolds = hasNewline
    val editCount = ascending.size
    val editLinesLo = IntArray(editCount)
    val editLinesHi = IntArray(editCount)
    var totalEditChars = 0

    for (i in 0 until editCount) {
        val edit = ascending[i]
        editLinesLo[i] = buffer.lineOf(edit.start)
        editLinesHi[i] = buffer.lineOf(edit.end)
        totalEditChars += (edit.end - edit.start) + edit.text.length
        if (checkFolds && !mayChangeFolds) {
            if (edit.end > edit.start && mayAffectFolds(buffer.substring(edit.start, edit.end))) {
                mayChangeFolds = true
            } else if (mayAffectFolds(edit.text)) {
                mayChangeFolds = true
            }
        }
    }

    val trySyncParse = hasGrammar &&
            length <= EditorState.SYNC_PARSE_LIMIT &&
            totalEditChars <= EditorState.SYNC_EDIT_THRESHOLD * 4

    var anyLineBreak = hasNewline
    val starts = IntArray(editCount)
    val ends = IntArray(editCount)
    val texts = Array(editCount) { "" }

    for ([outIdx, i] in (ascending.lastIndex downTo 0).withIndex()) {
        val edit = ascending[i]
        if (editLinesLo[i] != editLinesHi[i]) anyLineBreak = true
        starts[outIdx] = edit.start
        ends[outIdx] = edit.end
        texts[outIdx] = edit.text
    }

    val lastText = ascending.last().text
    val dirty = buffer.replaceBatch(starts, ends, texts, parseNow = trySyncParse)
    val allParsed = trySyncParse && dirty.isValid
    val dirtyLo = if (allParsed) dirty.startLine else -1
    val dirtyHi = if (allParsed) dirty.endLine else -1

    val newCount = buffer.lineCount
    val lineDelta = newCount - oldCount
    revision++
    textVersion++
    length = buffer.length
    lineCount = newCount
    composingStart = -1
    composingEnd = -1

    // remap every cursor into post-edit coordinates in a single forward pass
    var cumulativeDelta = 0
    var newPrimary = Cursor(0, 0)
    val newExtras = ArrayList<Cursor>((ascending.size - 1).coerceAtLeast(0))
    for (edit in ascending) {
        val newStart = edit.start + cumulativeDelta
        val mapped = if (edit.wrapSelection) {
            Cursor(newStart + 1, newStart + edit.text.length - 1)
        } else {
            val pos = (newStart + edit.caretOffset.coerceIn(0, edit.text.length)).coerceIn(0, length)
            Cursor(pos, pos)
        }
        if (edit.isPrimary) newPrimary = mapped
        else newExtras.add(mapped)
        cumulativeDelta += edit.text.length - (edit.end - edit.start)
    }
    val [mergedPrimary, mergedExtras] = newExtras.mergeWithPrimary(newPrimary, length)

    anchor = mergedPrimary.anchor
    cursor = mergedPrimary.cursor
    extraCursors = mergedExtras

    if (lineDelta != 0 || anyLineBreak) {
        resetVisualIndex(newCount)
        val invLo = if (allParsed && dirtyLo < editLinesLo[0]) dirtyLo else editLinesLo[0]
        invalidateFrom(invLo.coerceAtLeast(0))
    } else {
        // same-line edits: always invalidate edited lines, and widen to the syntax dirty span
        // when structural tokens changed or the span is compact (avoids wiping distant cached lines)
        for (i in 0 until editCount) {
            invalidateRange(editLinesLo[i], editLinesHi[i])
        }
        if (allParsed && dirtyHi >= dirtyLo && (mayChangeFolds || (dirtyHi - dirtyLo) <= 64)) {
            invalidateRange(dirtyLo, dirtyHi)
        }
    }

    if (hasGrammar) {
        if (allParsed) {
            if (checkFolds && (lineDelta != 0 || mayChangeFolds)) {
                refreshAutoFolds()
            }
        } else {
            scheduleAsyncParse()
        }
    }
    dismissInlineCompletion()
    dismissCompletions()
    if (searchState.isActive) {
        scheduleAsyncSearch(
            query = searchState.query,
            options = searchState.options,
            selectFirst = false,
            fromOffset = cursor,
            debounceMs = EditorState.SEARCH_DEBOUNCE_MS,
        )
    }
    scheduleVcsDiff()
    version++
    touchCaret()
    if (hasEventListeners) {
        emit(TextChanged(minStart, oldLength, lastText, lineCount))
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }
    if (sync) imeSync?.invoke()
}
