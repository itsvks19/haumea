package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.language.ActiveLinkedRange
import com.itsvks.haumea.language.LinkedEditingRanges
import com.itsvks.haumea.text.TextRange
import java.util.regex.PatternSyntaxException
import kotlin.math.max
import kotlin.math.min

internal fun compileLinkedWordPattern(pattern: String?): Regex? {
    if (pattern.isNullOrEmpty()) return null
    return try {
        Regex(pattern)
    } catch (_: PatternSyntaxException) {
        null
    }
}

internal fun matchesLinkedWordPattern(value: String, pattern: Regex?): Boolean {
    if (value.isEmpty()) return true
    if (pattern == null) return '\n' !in value && '\r' !in value
    return pattern.matches(value)
}

internal fun normalizeLinkedOffsetRanges(
    raw: List<Pair<Int, Int>>,
    docLength: Int,
): List<ActiveLinkedRange> {
    if (raw.size < 2) return emptyList()

    val clamped = raw.map { (val first, val second) ->
        val lo = first.coerceIn(0, docLength)
        val hi = second.coerceIn(lo, docLength)
        lo to hi
    }.sortedWith(compareBy({ it.first }, { it.second }))

    val result = ArrayList<ActiveLinkedRange>(clamped.size)
    var lastEnd = -1
    for (i in clamped.indices) {
        val lo = clamped[i].first
        val hi = clamped[i].second
        if (result.isNotEmpty() && lo < lastEnd) continue
        result.add(ActiveLinkedRange(lo, hi))
        lastEnd = hi
    }
    return if (result.size >= 2) result else emptyList()
}

internal fun List<ActiveLinkedRange>.containsSelection(
    selStart: Int,
    selEnd: Int,
): Boolean {
    for (i in indices) {
        val r = this[i]
        if (selStart >= r.start && selEnd <= r.end) return true
    }
    return false
}

internal fun EditorState.setLinkedEditingRangesImpl(linked: LinkedEditingRanges?) {
    if (linked == null || linked.ranges.size < 2 || extraCursors.isNotEmpty()) {
        clearLinkedEditingImpl()
        return
    }

    val maxLine = max(0, lineCount - 1)
    val raw = ArrayList<Pair<Int, Int>>(linked.ranges.size)
    for ((val startLine, val startColumn, val endLine, val endColumn) in linked.ranges) {
        val sl = startLine.coerceIn(0, maxLine)
        val el = endLine.coerceIn(sl, maxLine)
        val sLineLen = buffer.line(sl).length
        val eLineLen = buffer.line(el).length
        val s = (buffer.lineStart(sl) + startColumn.coerceIn(0, sLineLen)).coerceIn(0, length)
        val e = (buffer.lineStart(el) + endColumn.coerceIn(0, eLineLen)).coerceIn(s, length)
        raw.add(s to e)
    }

    val normalized = normalizeLinkedOffsetRanges(raw, length)
    if (normalized.isEmpty()) {
        clearLinkedEditingImpl()
        return
    }

    // keep snippet and linked editing mutually exclusive to avoid competing mirror passes
    if (isSnippetActive) exitSnippet()
    linkedRanges = normalized
    linkedWordPattern = compileLinkedWordPattern(linked.wordPattern)
    isLinkedEditingActive = true
    version++
}

internal fun EditorState.clearLinkedEditingImpl() {
    if (!isLinkedEditingActive && linkedRanges.isEmpty()) return
    linkedRanges = emptyList()
    linkedWordPattern = null
    isLinkedEditingActive = false
    version++
}

internal fun EditorState.clearLinkedEditingIfOutsideImpl() {
    if (!isLinkedEditingActive || updatingLinkedEditing) return
    if (!linkedRanges.containsSelection(selStart, selEnd)) {
        clearLinkedEditingImpl()
    }
}

internal fun EditorState.linkedEditingRangesImpl(): List<TextRange> {
    if (!isLinkedEditingActive || linkedRanges.isEmpty()) return emptyList()
    val out = ArrayList<TextRange>(linkedRanges.size)
    for (r in linkedRanges) {
        val s = r.start.coerceIn(0, length)
        val e = r.end.coerceIn(s, length)
        val sl = buffer.lineOf(s)
        val el = buffer.lineOf(e)
        out.add(TextRange(sl, s - buffer.lineStart(sl), el, e - buffer.lineStart(el)))
    }
    return out
}

internal fun EditorState.linkedRangesOnLineImpl(line: Int): List<Pair<IntRange, Boolean>> {
    if (!isLinkedEditingActive || linkedRanges.isEmpty()) return emptyList()
    val lineStart = buffer.lineStart(line)
    val lineEnd = lineStart + buffer.line(line).length
    val lo = selStart
    val hi = selEnd
    var out: ArrayList<Pair<IntRange, Boolean>>? = null
    for (i in linkedRanges.indices) {
        val r = linkedRanges[i]
        if (r.end < lineStart || r.start > lineEnd) continue
        val cs = (r.start - lineStart).coerceIn(0, lineEnd - lineStart)
        val ce = (r.end - lineStart).coerceIn(cs, lineEnd - lineStart)
        val isActive = lo >= r.start && hi <= r.end
        val list = out ?: ArrayList<Pair<IntRange, Boolean>>(2).also { out = it }
        list.add((cs..ce) to isActive)
    }
    return out ?: emptyList()
}

internal fun EditorState.updateLinkedRangesOnReplace(
    start: Int,
    end: Int,
    text: String,
    hasGrammar: Boolean,
) {
    val active = linkedRanges.firstOrNull { start >= it.start && end <= it.end }

    if (active == null) {
        clearLinkedEditingImpl()
        return
    }

    val delta = text.length - (end - start)
    val oldEnd = active.end
    active.end = (active.end + delta).coerceAtLeast(active.start)

    for (other in linkedRanges) {
        if (other === active) continue
        if (other.start >= oldEnd) {
            other.start += delta
            other.end += delta
        }
    }

    val newStart = active.start.coerceIn(0, length)
    val newEnd = active.end.coerceIn(newStart, length)
    val newValue = buffer.substring(newStart, newEnd)

    if (!matchesLinkedWordPattern(newValue, linkedWordPattern)) {
        clearLinkedEditingImpl()
        return
    }

    val mirrors = linkedRanges
        .filter { it !== active }
        .sortedByDescending { it.start }
    if (mirrors.isEmpty()) return

    val prevLineCount = lineCount
    var cursorShift = 0
    var minLine = Int.MAX_VALUE
    var maxLine = Int.MIN_VALUE
    var needsAsyncParse = false

    updatingLinkedEditing = true
    try {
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
            for (other in linkedRanges) {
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
            invalidateFrom(max(0, minLine))
            resetVisualIndex(lineCount)
        } else if (minLine <= maxLine) {
            invalidateRange(minLine, min(maxLine, max(0, lineCount - 1)))
        }

        if (needsAsyncParse) {
            scheduleAsyncParse()
        }
    } finally {
        updatingLinkedEditing = false
    }
}
