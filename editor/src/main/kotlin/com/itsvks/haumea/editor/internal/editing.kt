package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.InlineCompletionAccepted
import com.itsvks.haumea.event.InlineCompletionDismissed
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.language.completion.InlineCompletion
import com.itsvks.haumea.language.completion.filterCompletionsByPrefix
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.LineEnding
import com.itsvks.haumea.text.ResolvedEdit
import com.itsvks.haumea.text.TextEdit
import com.itsvks.haumea.text.applyToEnter
import com.itsvks.haumea.text.detectLineEnding
import com.itsvks.haumea.text.normalize
import com.itsvks.haumea.text.resolveAndSortTextEdits
import kotlin.math.max
import kotlin.math.min

internal fun Char.isIdentifierChar(): Boolean = Character.isJavaIdentifierPart(this)

internal fun EditorState.indentUnit(): String =
    if (settings.useTabs) "\t" else " ".repeat(settings.indentSize.coerceAtLeast(1))

internal fun EditorState.setLineEndingImpl(ending: LineEnding, convertContent: Boolean) {
    if (!convertContent || readOnly || length == 0) {
        lineEnding = ending
        return
    }
    val current = buffer.substring(0, length)
    val normalized = ending.normalize(current)
    if (normalized != current) {
        val prevCursor = cursor
        // record undo snapshot BEFORE updating lineEnding so undo restores the previous ending
        replace(0, length, normalized, cursorAfter = prevCursor.coerceIn(0, normalized.length))
    }
    lineEnding = ending
}

internal fun EditorState.insertImpl(text: String) {
    if (extraCursors.isEmpty()) {
        replace(selStart, selEnd, text)
        return
    }
    val p = Cursor(anchor, cursor)
    val edits = ArrayList<CursorEdit>(extraCursors.size + 1)
    edits.add(CursorEdit(p.start, p.end, text, text.length, isPrimary = true))
    for (c in extraCursors) {
        edits.add(CursorEdit(c.start, c.end, text, text.length, isPrimary = false))
    }
    applyBatchedCursorEdits(edits)
}

internal fun EditorState.setTextImpl(
    text: String,
    preservePosition: Boolean = false,
) {
    val prevCursor = cursor
    val prevAnchor = anchor
    val prevScrollX = scrollX
    val prevScrollYD = scrollYD

    extraCursors = emptyList()
    clearLinkedEditing()
    lineEnding = detectLineEnding(text)
    replace(
        start = 0,
        end = length,
        text = text,
        allowWhenReadOnly = true,
        recordUndoEntry = false,
        revealCaret = !preservePosition,
    )

    if (preservePosition) {
        cursor = prevCursor.coerceIn(0, length)
        anchor = prevAnchor.coerceIn(0, length)
        scrollX = if (settings.wordWrap) 0f else prevScrollX.coerceIn(0f, maxScrollXPx())
        setScrollYD(prevScrollYD.coerceIn(0.0, maxScrollYPxD()))
        version++
    } else {
        cursor = 0; anchor = 0
    }
    clearUndo()
    revision = 0
}

internal fun EditorState.appendTextImpl(
    text: String,
    allowWhenReadOnly: Boolean,
    preserveCursor: Boolean,
    recordUndo: Boolean,
) {
    if (text.isEmpty()) return
    if (readOnly && !allowWhenReadOnly) return

    val prevCursor = cursor
    val prevAnchor = anchor
    val prevScrollX = scrollX
    val prevScrollYD = scrollYD
    val insertOffset = length

    replace(
        start = insertOffset,
        end = insertOffset,
        text = text,
        cursorAfter = if (preserveCursor) prevCursor else -1,
        allowWhenReadOnly = allowWhenReadOnly,
        recordUndoEntry = recordUndo,
        revealCaret = !preserveCursor,
    )

    if (preserveCursor) {
        cursor = prevCursor.coerceIn(0, length)
        anchor = prevAnchor.coerceIn(0, length)
        scrollX = if (settings.wordWrap) 0f else prevScrollX.coerceAtLeast(0f)
        setScrollYD(prevScrollYD.coerceIn(0.0, maxScrollYPxD()))
        version++
    }
}

internal fun EditorState.applyTextEditsImpl(edits: List<TextEdit>): Int {
    if (readOnly || edits.isEmpty()) return 0
    val maxLine = max(0, lineCount - 1)
    val resolved = ArrayList<ResolvedEdit>(edits.size)
    for (idx in edits.indices) {
        (val range, val newText) = edits[idx]

        val sl = range.startLine.coerceIn(0, maxLine)
        val el = range.endLine.coerceIn(sl, maxLine)
        val sLineLen = buffer.line(sl).length
        val eLineLen = buffer.line(el).length
        val s = (buffer.lineStart(sl) + range.startColumn.coerceIn(0, sLineLen)).coerceIn(0, length)
        val e = (buffer.lineStart(el) + range.endColumn.coerceIn(0, eLineLen)).coerceIn(s, length)
        if (s == e && newText.isEmpty()) continue

        resolved.add(ResolvedEdit(s, e, newText, idx))
    }
    if (resolved.isEmpty()) return 0
    val sortedDesc = resolveAndSortTextEdits(resolved)

    val beforeSnap = buffer.snapshot()
    history.pushForced(captureSnap(beforeSnap))
    syncHistoryFlags()

    val oldLen = length
    val oldCount = lineCount
    val minStart = sortedDesc.last().start
    val batchCount = sortedDesc.size
    val starts = IntArray(batchCount)
    val ends = IntArray(batchCount)
    val texts = Array(batchCount) { "" }
    var anyLineBreak = false
    for (idx in 0 until batchCount) {
        (val start, val end, val newText) = sortedDesc[idx]

        starts[idx] = start
        ends[idx] = end
        texts[idx] = newText
        if (!anyLineBreak && ('\n' in newText || buffer.lineOf(start) != buffer.lineOf(end))) {
            anyLineBreak = true
        }
    }
    val lastApplied = sortedDesc.first()
    val hasGrammar = buffer.hasGrammar
    val parseNow = hasGrammar && length <= EditorState.SYNC_PARSE_LIMIT
    val dirty = buffer.replaceBatch(starts, ends, texts, parseNow = parseNow)
    val allParsed = parseNow && dirty.isValid
    val dirtyLo = if (allParsed) dirty.startLine else -1
    val dirtyHi = if (allParsed) dirty.endLine else -1

    revision++
    textVersion++
    length = buffer.length
    lineCount = buffer.lineCount
    cursor = cursor.coerceIn(0, length)
    anchor = cursor
    extraCursors = emptyList()
    clearLinkedEditing()
    composingStart = -1; composingEnd = -1

    if (hasGrammar) {
        if (allParsed) {
            if (settings.autoFoldEnabled && !useLspFolds) refreshAutoFolds()
        } else {
            scheduleAsyncParse()
        }
    }
    if (lineCount != oldCount || anyLineBreak) {
        invalidateLayouts()
        resetVisualIndex(lineCount)
    } else if (allParsed && dirtyHi >= dirtyLo) {
        invalidateRange(dirtyLo, dirtyHi)
    } else {
        invalidateLayouts()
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
        emit(TextChanged(minStart, oldLen, lastApplied.newText, lineCount))
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }
    imeSync?.invoke()
    return sortedDesc.size
}

internal fun EditorState.replaceImpl(
    start: Int,
    end: Int,
    text: String,
    cursorAfter: Int,
    sync: Boolean,
    allowWhenReadOnly: Boolean,
    recordUndoEntry: Boolean = true,
    revealCaret: Boolean = true,
) {
    if (readOnly && !allowWhenReadOnly) return

    val s = start.coerceIn(0, length)
    val e = end.coerceIn(s, length)
    if (s == e && text.isEmpty()) return

    if (recordUndoEntry) {
        recordUndo(text)
        revision++
    }

    val oldLength = length
    val firstLine = buffer.lineOf(s)
    val lastOld = buffer.lineOf(e)
    val oldCount = lineCount
    val activeGhost = if (!acceptingInlineCompletion) inlineCompletion else null

    val ghostMatchedPrefix = activeGhost != null &&
            s == e && text.isNotEmpty() &&
            activeGhost.replaceRange == null &&
            firstLine == activeGhost.line &&
            (s - buffer.lineStart(firstLine)) == activeGhost.column &&
            activeGhost.text.startsWith(text)

    val ghostRemainder = if (ghostMatchedPrefix) {
        activeGhost.text.substring(text.length)
    } else null

    val oldGhostLine = cachedGhostLine
    if (!acceptingInlineCompletion && activeGhost != null) {
        inlineCompletion = null
        cachedGhostLine = -1
        cachedGhostExtraLines = emptyList()
    }

    val hasGrammar = buffer.hasGrammar
    val oldMayAffectFolds = if (hasGrammar && settings.autoFoldEnabled && !useLspFolds && e > s) {
        mayAffectFolds(buffer.substring(s, e))
    } else false

    val isFullReplace = s == 0 && e == oldLength
    val parseLimit = if (isFullReplace) EditorState.SYNC_PARSE_LIMIT else EditorState.SYNC_EDIT_THRESHOLD
    val editSize = if (isFullReplace) text.length else (e - s + text.length)
    val parseNow = hasGrammar &&
        editSize <= parseLimit &&
        (isFullReplace || oldLength <= EditorState.SYNC_EDIT_DOC_LIMIT)
    textVersion++
    val dirty = buffer.replace(s, e, text, parseNow)
    val newCount = buffer.lineCount
    val lineDelta = newCount - oldCount

    length = buffer.length
    lineCount = newCount

    if (lineDelta != 0) {
        shiftLineAnnotations(firstLine, lastOld, lineDelta)
        resetVisualIndex(newCount)
    } else if (oldGhostLine in 0 until newCount && !acceptingInlineCompletion && activeGhost != null) {
        if (!isLineHidden(oldGhostLine)) {
            val base = if (settings.wordWrap) cache.get(oldGhostLine)?.visualLines ?: 1 else 1
            visualIndex.set(oldGhostLine, base + topExtraLineCount(oldGhostLine))
        }
        invalidateRange(oldGhostLine, oldGhostLine)
    }

    if (dirty.isValid) {
        val dirtyLo = dirty.startLine
        val dirtyHi = dirty.endLine
        val invLo = min(firstLine, dirtyLo)

        if (newCount != oldCount) {
            invalidateFrom(invLo)
        } else {
            invalidateRange(invLo, max(max(lastOld, dirtyHi), buffer.lineOf(s + text.length)))
        }

        if (hasGrammar && settings.autoFoldEnabled && !useLspFolds &&
            (lineDelta != 0 || oldMayAffectFolds || mayAffectFolds(text))
        ) {
            refreshAutoFolds()
        }
    } else {
        if (newCount != oldCount) {
            invalidateFrom(firstLine)
        } else {
            invalidateRange(firstLine, max(lastOld, buffer.lineOf(s + text.length)))
        }
    }

    cursor = (if (cursorAfter < 0) s + text.length else cursorAfter).coerceIn(0, length)
    anchor = cursor

    if (isSnippetActive && !updatingSnippet) {
        updateSnippetStopsOnReplace(s, e, text, hasGrammar)
    } else if (isLinkedEditingActive && !updatingLinkedEditing) {
        updateLinkedRangesOnReplace(s, e, text, hasGrammar)
    }

    if (revealCaret) {
        revealLine(buffer.lineOf(cursor))
    }
    composingStart = -1
    composingEnd = -1

    updateGhostAfterReplace(ghostMatchedPrefix, activeGhost, ghostRemainder)
    updateCompletionsAfterReplace(lineDelta, text)

    if (!updatingSearch && searchState.isActive) {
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
    if (revealCaret) {
        touchCaret()
    }

    if (!dirty.isValid && hasGrammar) {
        scheduleAsyncParse()
    }

    if (hasEventListeners) {
        emit(TextChanged(s, e, text, newCount))
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }
    if (sync) imeSync?.invoke()
}

private fun EditorState.updateSnippetStopsOnReplace(
    s: Int,
    e: Int,
    text: String,
    hasGrammar: Boolean,
) {
    val activeIndex = snippetOrder.getOrNull(snippetGroupCursor) ?: -1
    val activeStop = snippetStops.firstOrNull {
        it.index == activeIndex && s >= it.start && e <= it.end
    }
    if (activeStop == null) {
        exitSnippet()
        return
    }
    val delta = text.length - (e - s)
    val oldEnd = activeStop.end
    activeStop.end += delta
    for (other in snippetStops) {
        if (other === activeStop) continue
        if (other.start >= oldEnd) {
            other.start += delta
            other.end += delta
        }
    }

    val mirrors = snippetStops
        .filter { it !== activeStop && it.index == activeIndex }
        .sortedByDescending { it.start }
    if (mirrors.isEmpty()) return

    val newValue = buffer.substring(activeStop.start, activeStop.end)
    val prevLineCount = lineCount
    var cursorShift = 0
    var minLine = Int.MAX_VALUE
    var maxLine = Int.MIN_VALUE
    var needsAsyncParse = false

    for (m in mirrors) {
        val mStart = m.start.coerceIn(0, length)
        val mEnd = m.end.coerceIn(mStart, length)
        val mLineStart = buffer.lineOf(mStart)
        val mDelta = newValue.length - (mEnd - mStart)
        if (mStart < cursor) cursorShift += mDelta

        val mParseNow = hasGrammar && (mEnd - mStart + newValue.length) <= EditorState.SYNC_EDIT_THRESHOLD
        val mDirty = buffer.replace(mStart, mEnd, newValue, parseNow = mParseNow)
        if (!mDirty.isValid && hasGrammar) needsAsyncParse = true

        val mLineEnd = buffer.lineOf((mStart + newValue.length).coerceIn(0, buffer.length))
        if (mLineStart < minLine) minLine = mLineStart
        if (mLineEnd > maxLine) maxLine = mLineEnd

        m.start = mStart
        m.end = mStart + newValue.length
        for (other in snippetStops) {
            if (other === m) continue
            if (other.start >= mEnd) {
                other.start += mDelta
                other.end += mDelta
            }
        }
    }
    length = buffer.length
    lineCount = buffer.lineCount
    cursor = (cursor + cursorShift).coerceIn(0, length)
    anchor = cursor
    if (lineCount != prevLineCount) {
        invalidateFrom(minLine.coerceAtLeast(0))
        resetVisualIndex(lineCount)
    } else if (minLine <= maxLine) {
        invalidateRange(minLine, maxLine)
    }

    if (needsAsyncParse) {
        scheduleAsyncParse()
    }
}

private fun EditorState.updateGhostAfterReplace(
    ghostMatchedPrefix: Boolean,
    activeGhost: InlineCompletion?,
    ghostRemainder: String?,
) {
    if (ghostMatchedPrefix && activeGhost != null) {
        if (ghostRemainder.isNullOrEmpty()) {
            emitEvent { InlineCompletionAccepted(activeGhost) }
        } else {
            val nl = buffer.lineOf(cursor)
            val nc = cursor - buffer.lineStart(nl)
            val next = InlineCompletion(ghostRemainder, nl, nc, replaceRange = null, data = activeGhost.data)

            inlineCompletion = next
            cachedGhostLine = nl
            cachedGhostExtraLines = next.extraLines

            invalidateRange(nl, nl)
            if (!isLineHidden(nl)) {
                val base = if (settings.wordWrap) cache.get(nl)?.visualLines ?: 1 else 1
                visualIndex.set(nl, base + extraVisualLinesFor(nl))
            }
        }
    } else if (!acceptingInlineCompletion && activeGhost != null) {
        emitEvent { InlineCompletionDismissed(activeGhost) }
    }
}

private fun EditorState.updateCompletionsAfterReplace(lineDelta: Int, text: String) {
    if (acceptingCompletion || rawCompletions.isEmpty()) return

    if (lineDelta != 0 || text.any { !it.isIdentifierChar() }) {
        dismissCompletions()
        return
    }

    val newPrefix = prefixBeforeCursor()
    if (newPrefix.isEmpty()) {
        if (textBeforeCursorOnLine().endsWith('.')) {
            completionPrefix = ""
            completions = rawCompletions
            activeCompletionIndex = 0
        } else {
            dismissCompletions()
        }
    } else {
        val filtered = filterCompletionsByPrefix(rawCompletions, newPrefix)
        if (filtered.isEmpty()) {
            dismissCompletions()
        } else {
            completionPrefix = newPrefix
            completions = filtered
            activeCompletionIndex = 0
        }
    }
}

internal fun EditorState.typeTextImpl(text: String) {
    if (text.length != 1) {
        insert(text)
        return
    }

    val ch = text[0]
    if (ch == '\n') {
        newline()
        return
    }

    if (extraCursors.isNotEmpty()) {
        val close = if (settings.autoClosePairs) closingPairFor(ch) else null
        val p = Cursor(anchor, cursor)
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)

        fun buildEdit(c: Cursor, isPrimary: Boolean): CursorEdit {
            if (c.hasSelection && close != null) {
                val wrapped = "$ch${buffer.substring(c.start, c.end)}$close"
                return CursorEdit(c.start, c.end, wrapped, wrapped.length - 1, isPrimary, wrapSelection = true)
            }
            if (!c.hasSelection && settings.autoClosePairs) {
                val nextChar = if (c.cursor < length) buffer.substring(c.cursor, c.cursor + 1).firstOrNull() else null
                if (nextChar == ch && (isClosingBracket(ch) || isQuote(ch))) {
                    return CursorEdit(c.cursor, c.cursor + 1, text, 1, isPrimary)
                }
                if (close != null) {
                    val prevChar = if (c.cursor > 0) buffer.substring(c.cursor - 1, c.cursor).firstOrNull() else null
                    if (shouldAutoClose(ch, prevChar, nextChar)) {
                        return CursorEdit(c.cursor, c.cursor, "$ch$close", 1, isPrimary)
                    }
                }
            }
            return CursorEdit(c.start, c.end, text, text.length, isPrimary)
        }
        edits.add(buildEdit(p, true))

        for (c in extraCursors) {
            edits.add(buildEdit(c, false))
        }

        applyBatchedCursorEdits(edits)
        return
    }

    // wrap active selection in matching bracket or quote pair
    if (hasSelection && settings.autoClosePairs) {
        val close = closingPairFor(ch)
        if (close != null) {
            val s = selStart
            val e = selEnd
            val wrapped = "$ch${buffer.substring(s, e)}$close"
            replace(s, e, wrapped)
            anchor = s + 1
            cursor = e + 1
            touchCaret()
            imeSync?.invoke()
            return
        }
    }

    if (!hasSelection) {
        val nextChar = if (cursor < length) buffer.substring(cursor, cursor + 1).firstOrNull() else null
        // skip over an existing closing bracket or matching quote
        if (settings.autoClosePairs && nextChar == ch &&
            (isClosingBracket(ch) || isQuote(ch))
        ) {
            moveCursorTo(cursor + 1)
            return
        }

        // dedent closing bracket typed on a whitespace-only line
        if (settings.smartIndent && isClosingBracket(ch)) {
            val line = buffer.lineOf(cursor)
            val lineStart = buffer.lineStart(line)
            val col = (cursor - lineStart).coerceAtLeast(0)
            val before = buffer.line(line).substring(0, col.coerceAtMost(buffer.line(line).length))
            val dedent = computeClosingDedentLen(before, settings.indentSize)
            if (dedent > 0) {
                replace(cursor - dedent, cursor, text)
                return
            }
        }

        // auto-close opening bracket or quote
        if (settings.autoClosePairs) {
            val close = closingPairFor(ch)
            if (close != null) {
                val prevChar = if (cursor > 0) buffer.substring(cursor - 1, cursor).firstOrNull() else null
                if (shouldAutoClose(ch, prevChar, nextChar)) {
                    replace(cursor, cursor, "$ch$close", cursorAfter = cursor + 1)
                    return
                }
            }
        }
    }
    insert(text)
}

internal fun EditorState.deleteBackwardImpl() {
    if (extraCursors.isNotEmpty()) {
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)

        fun buildDel(c: Cursor, isPrimary: Boolean): CursorEdit? {
            if (c.hasSelection) return CursorEdit(c.start, c.end, "", 0, isPrimary)

            if (settings.autoClosePairs && c.cursor > 0 && c.cursor < length) {
                val prevChar = buffer.substring(c.cursor - 1, c.cursor).firstOrNull()
                val nextChar = buffer.substring(c.cursor, c.cursor + 1).firstOrNull()
                if (prevChar != null && nextChar != null && closingPairFor(prevChar) == nextChar) {
                    return CursorEdit(c.cursor - 1, c.cursor + 1, "", 0, isPrimary)
                }
            }

            if (c.cursor > 0) {
                return CursorEdit(
                    start = boundary(offset = c.cursor, forward = false),
                    end = c.cursor,
                    text = "",
                    caretOffset = 0,
                    isPrimary = isPrimary
                )
            }
            return null
        }

        buildDel(Cursor(anchor, cursor), true)?.let(edits::add)

        for (c in extraCursors) {
            buildDel(c, false)?.let(edits::add)
        }

        applyBatchedCursorEdits(edits)
        return
    }

    if (hasSelection) return replace(selStart, selEnd, "")

    // delete both chars of an empty bracket/quote pair (e.g. `(|)` -> `|`)
    if (settings.autoClosePairs && cursor > 0 && cursor < length) {
        val prevChar = buffer.substring(cursor - 1, cursor).firstOrNull()
        val nextChar = buffer.substring(cursor, cursor + 1).firstOrNull()
        if (prevChar != null && nextChar != null && closingPairFor(prevChar) == nextChar) {
            return replace(cursor - 1, cursor + 1, "")
        }
    }
    if (cursor > 0) replace(boundary(cursor, forward = false), cursor, "")
}

internal fun EditorState.deleteForwardImpl() {
    if (extraCursors.isNotEmpty()) {
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)

        fun buildDel(c: Cursor, isPrimary: Boolean): CursorEdit? {
            if (c.hasSelection) return CursorEdit(c.start, c.end, "", 0, isPrimary)
            if (c.cursor < length) {
                return CursorEdit(
                    start = c.cursor,
                    end = boundary(c.cursor, forward = true),
                    text = "",
                    caretOffset = 0,
                    isPrimary = isPrimary
                )
            }
            return null
        }

        buildDel(Cursor(anchor, cursor), true)?.let(edits::add)

        for (c in extraCursors) {
            buildDel(c, false)?.let(edits::add)
        }

        applyBatchedCursorEdits(edits)
        return
    }

    if (hasSelection) return replace(selStart, selEnd, "")
    if (cursor < length) replace(cursor, boundary(cursor, forward = true), "")
}

internal fun EditorState.newlineImpl() {
    val ending = lineEnding
    val unit = indentUnit()

    fun computeEnter(startOff: Int): Pair<String, Int> {
        val line = buffer.lineOf(startOff)
        val lineText = buffer.line(line)
        val col = startOff - buffer.lineStart(line)

        val [heuristicIns, heuristicDelta] = computeSmartEnter(
            lineText = lineText,
            col = col,
            indentUnit = unit,
            smartIndent = settings.smartIndent,
        )

        // upgrade plain Enter inside AST scopes (e.g. Python/match/nested args) via Tree-sitter indents.scm,
        // while keeping heuristic pair-splitting ({|}) and @indent.ignore comments
        val isPairSplit = heuristicDelta < heuristicIns.length
        val [insertText, cursorDelta] = if (settings.smartIndent && !isPairSplit && buffer.hasGrammar) {
            val astLevel = buffer.suggestedIndentLevel(startOff, includeBranchDedent = false)
            if (astLevel >= 0) {
                val astIndent = unit.repeat(astLevel)
                val curIndentLen = lineText.takeWhile { it == ' ' || it == '\t' }.length
                val heuristicIndent = heuristicIns.removePrefix("\n")
                if (astIndent.length > heuristicIndent.length && col >= curIndentLen) {
                    ("\n$astIndent") to (1 + astIndent.length)
                } else {
                    heuristicIns to heuristicDelta
                }
            } else {
                heuristicIns to heuristicDelta
            }
        } else {
            heuristicIns to heuristicDelta
        }
        return ending.applyToEnter(insertText, cursorDelta)
    }

    if (extraCursors.isNotEmpty()) {
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)

        fun buildNl(c: Cursor, isPrimary: Boolean): CursorEdit {
            val [ins, delta] = computeEnter(c.start)
            return CursorEdit(c.start, c.end, ins, delta, isPrimary)
        }

        edits.add(buildNl(Cursor(anchor, cursor), true))
        for (c in extraCursors) {
            edits.add(buildNl(c, false))
        }

        applyBatchedCursorEdits(edits)
        return
    }
    val [ins, cursorDelta] = computeEnter(selStart)
    replace(selStart, selEnd, ins, cursorAfter = selStart + cursorDelta)
}
