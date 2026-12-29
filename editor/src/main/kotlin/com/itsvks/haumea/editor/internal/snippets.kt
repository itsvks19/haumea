package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.text.snippet.ActiveSnippetStop
import com.itsvks.haumea.text.snippet.parseSnippet

internal fun EditorState.insertSnippetImpl(
    template: String,
    replaceStart: Int,
    replaceEnd: Int,
): Boolean {
    if (readOnly) return false

    val s = replaceStart.coerceIn(0, length)
    val e = replaceEnd.coerceIn(s, length)
    val line = buffer.lineOf(s)
    val col = (s - buffer.lineStart(line)).coerceAtLeast(0)
    val baseIndent = buffer.line(line).take(col).takeWhile { it == ' ' || it == '\t' }
    val parsed = parseSnippet(template, baseIndent)

    updatingSnippet = true
    try {
        replace(s, e, parsed.text)
    } finally {
        updatingSnippet = false
    }

    val order = parsed.orderedIndices()
    if (order.isEmpty()) {
        exitSnippet()
        return true
    }
    val activeStops = parsed.stops.map { ActiveSnippetStop(it.index, s + it.start, s + it.end) }

    // If the only stop is $0, jump straight to it and don't enter snippet mode.
    if (order.size == 1 && order[0] == 0) {
        val z = activeStops.first()
        selectRange(z.start, z.end)
        exitSnippet()
        return true
    }

    snippetStops = activeStops
    snippetOrder = order
    snippetGroupCursor = 0
    isSnippetActive = true
    selectActiveSnippetGroup()
    version++
    return true
}

internal fun EditorState.selectActiveSnippetGroup() {
    val targetIndex = snippetOrder.getOrNull(snippetGroupCursor) ?: return
    val first = snippetStops.firstOrNull { it.index == targetIndex } ?: return
    val st = first.start.coerceIn(0, length)
    val en = first.end.coerceIn(st, length)
    selectRange(st, en)
}

internal fun EditorState.nextSnippetStopImpl(): Boolean {
    if (!isSnippetActive) return false
    snippetGroupCursor++
    if (snippetGroupCursor >= snippetOrder.size) {
        exitSnippet()
        return true
    }
    val targetIndex = snippetOrder[snippetGroupCursor]
    selectActiveSnippetGroup()
    if (targetIndex == 0) {
        exitSnippet()
    } else {
        version++
    }
    return true
}

internal fun EditorState.previousSnippetStopImpl(): Boolean {
    if (!isSnippetActive) return false
    if (snippetGroupCursor > 0) {
        snippetGroupCursor--
    }
    selectActiveSnippetGroup()
    version++
    return true
}

internal fun EditorState.exitSnippetImpl() {
    if (!isSnippetActive && snippetStops.isEmpty()) return
    snippetStops = emptyList()
    snippetOrder = IntArray(0)
    snippetGroupCursor = -1
    isSnippetActive = false
    version++
}

internal fun EditorState.snippetStopsOnLineImpl(line: Int): List<Pair<IntRange, Boolean>> {
    if (!isSnippetActive || snippetStops.isEmpty()) return emptyList()
    val lineStart = buffer.lineStart(line)
    val lineEnd = lineStart + buffer.line(line).length
    val activeIndex = snippetOrder.getOrNull(snippetGroupCursor) ?: -1
    var out: ArrayList<Pair<IntRange, Boolean>>? = null
    for (i in snippetStops.indices) {
        val stop = snippetStops[i]
        if (stop.index == 0 && 0 != activeIndex) continue
        if (stop.end < lineStart || stop.start > lineEnd) continue

        val cs = (stop.start - lineStart).coerceIn(0, lineEnd - lineStart)
        val ce = (stop.end - lineStart).coerceIn(cs, lineEnd - lineStart)

        val list = out ?: ArrayList<Pair<IntRange, Boolean>>(2).also { out = it }
        list.add((cs..ce) to (stop.index == activeIndex))
    }
    return out ?: emptyList()
}
