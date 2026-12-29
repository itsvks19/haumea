package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.InlineCompletionAccepted
import com.itsvks.haumea.event.InlineCompletionDismissed
import com.itsvks.haumea.language.completion.InlineCompletion
import kotlin.math.max

internal fun EditorState.ghostExtraLineCount(line: Int): Int =
    if (line == cachedGhostLine) cachedGhostExtraLines.size else 0

internal fun EditorState.showInlineCompletionImpl(completion: InlineCompletion?) {
    if (completion == null || completion.text.isEmpty()) {
        dismissInlineCompletion()
        return
    }

    val line = completion.line.coerceIn(0, max(0, lineCount - 1))
    val col = completion.column.coerceIn(0, buffer.line(line).length)
    val normalized = completion.copy(line = line, column = col)

    val oldLine = cachedGhostLine
    if (oldLine >= 0 && oldLine != line) {
        invalidateRange(oldLine, oldLine)
        if (!isLineHidden(oldLine) && oldLine < lineCount) {
            val base = if (settings.wordWrap) cache.get(oldLine)?.visualLines ?: 1 else 1
            visualIndex.set(oldLine, base + topExtraLineCount(oldLine))
        }
    }

    inlineCompletion = normalized
    cachedGhostLine = line
    cachedGhostExtraLines = normalized.extraLines

    invalidateRange(line, line)
    if (!isLineHidden(line)) {
        val base = if (settings.wordWrap) cache.get(line)?.visualLines ?: 1 else 1
        visualIndex.set(line, base + extraVisualLinesFor(line))
    }
    version++
}

internal fun EditorState.dismissInlineCompletionImpl() {
    val prev = inlineCompletion ?: return
    val oldLine = cachedGhostLine

    inlineCompletion = null
    cachedGhostLine = -1
    cachedGhostExtraLines = emptyList()
    if (oldLine in 0 until lineCount) {
        invalidateRange(oldLine, oldLine)

        if (!isLineHidden(oldLine)) {
            val base = if (settings.wordWrap) cache.get(oldLine)?.visualLines ?: 1 else 1
            visualIndex.set(oldLine, base + topExtraLineCount(oldLine))
        }
    }

    version++
    emitEvent { InlineCompletionDismissed(prev) }
}

private fun EditorState.resolveInlineCompletionRange(ic: InlineCompletion): Pair<Int, Int> {
    val range = ic.replaceRange

    if (range != null) {
        val sl = range.startLine.coerceIn(0, max(0, lineCount - 1))
        val el = range.endLine.coerceIn(sl, max(0, lineCount - 1))
        val s = buffer.lineStart(sl) + range.startColumn.coerceIn(0, buffer.line(sl).length)
        val e = buffer.lineStart(el) + range.endColumn.coerceIn(0, buffer.line(el).length)
        return s to e
    }

    val line = ic.line.coerceIn(0, max(0, lineCount - 1))
    val off = buffer.lineStart(line) + ic.column.coerceIn(0, buffer.line(line).length)
    return off to off
}

internal fun EditorState.acceptInlineCompletionImpl(): Boolean {
    val ic = inlineCompletion ?: return false
    val oldLine = cachedGhostLine
    val [s, e] = resolveInlineCompletionRange(ic)

    inlineCompletion = null
    cachedGhostLine = -1
    cachedGhostExtraLines = emptyList()
    if (oldLine in 0 until lineCount && !isLineHidden(oldLine)) {
        val base = if (settings.wordWrap) cache.get(oldLine)?.visualLines ?: 1 else 1
        visualIndex.set(oldLine, base + topExtraLineCount(oldLine))
    }

    acceptingInlineCompletion = true
    try {
        replace(s, e, ic.text)
    } finally {
        acceptingInlineCompletion = false
    }
    emitEvent { InlineCompletionAccepted(ic) }
    return true
}

internal fun EditorState.acceptInlineCompletionWordImpl(): Boolean {
    val ic = inlineCompletion ?: return false
    val chunk = ic.nextWordChunk()
    if (chunk.isEmpty()) return false

    val rem = ic.text.substring(chunk.length)
    if (rem.isEmpty()) return acceptInlineCompletion()

    val oldLine = cachedGhostLine
    val [s, e] = resolveInlineCompletionRange(ic)

    inlineCompletion = null
    cachedGhostLine = -1
    cachedGhostExtraLines = emptyList()

    if (oldLine in 0 until lineCount && !isLineHidden(oldLine)) {
        val base = if (settings.wordWrap) cache.get(oldLine)?.visualLines ?: 1 else 1
        visualIndex.set(oldLine, base + topExtraLineCount(oldLine))
    }

    acceptingInlineCompletion = true
    try {
        replace(s, e, chunk)
    } finally {
        acceptingInlineCompletion = false
    }

    val newLine = buffer.lineOf(cursor)
    val newCol = cursor - buffer.lineStart(newLine)
    showInlineCompletion(
        InlineCompletion(
            text = rem,
            line = newLine,
            column = newCol,
            replaceRange = null,
            data = ic.data,
        ),
    )
    return true
}
