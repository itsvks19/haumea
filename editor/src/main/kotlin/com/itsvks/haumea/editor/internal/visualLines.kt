package com.itsvks.haumea.editor.internal

import androidx.core.util.isEmpty
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition

internal fun EditorState.belowDiagLineCount(line: Int): Int {
    val opts = settings.inlineDiagnostics
    if (!opts.enabled || opts.position != InlineDiagnosticsPosition.BelowLine) return 0
    if (diagnosticsByLine.isEmpty()) return 0
    if (opts.onlyCurrentLine && line != cursorLine) return 0
    val diags = diagnosticsByLine.get(line) ?: return 0
    return diags.countInlineForLine(opts)
}

internal fun EditorState.extraVisualLinesFor(line: Int): Int =
    topExtraLineCount(line) + ghostExtraLineCount(line) + belowDiagLineCount(line)

internal fun EditorState.applyExtraVisualHeights(count: Int) {
    val lensCount = codeLensByLine.size
    for (k in 0 until lensCount) {
        val ln = codeLensByLine.keyAt(k)
        if (ln in 0 until count && !isLineHidden(ln) && codeLensByLine.valueAt(k).isNotEmpty()) {
            val base = if (settings.wordWrap) cache.get(ln)?.visualLines ?: 1 else 1
            visualIndex.set(ln, base + extraVisualLinesFor(ln))
        }
    }

    val vcsCount = expandedVcsLinesByAnchor.size
    for (k in 0 until vcsCount) {
        val ln = expandedVcsLinesByAnchor.keyAt(k)
        if (ln in 0 until count && !isLineHidden(ln)) {
            val base = if (settings.wordWrap) cache.get(ln)?.visualLines ?: 1 else 1
            visualIndex.set(ln, base + extraVisualLinesFor(ln))
        }
    }

    if (cachedGhostLine in 0 until count && !isLineHidden(cachedGhostLine) && cachedGhostExtraLines.isNotEmpty()) {
        val base = if (settings.wordWrap) cache.get(cachedGhostLine)?.visualLines ?: 1 else 1
        visualIndex.set(cachedGhostLine, base + extraVisualLinesFor(cachedGhostLine))
    }
    val diagOpts = settings.inlineDiagnostics
    if (diagOpts.enabled && diagOpts.position == InlineDiagnosticsPosition.BelowLine) {
        val diagCount = diagnosticsByLine.size

        for (k in 0 until diagCount) {
            val ln = diagnosticsByLine.keyAt(k)
            if (ln in 0 until count && !isLineHidden(ln)) {
                val base = if (settings.wordWrap) cache.get(ln)?.visualLines ?: 1 else 1
                visualIndex.set(ln, base + extraVisualLinesFor(ln))
            }
        }
    }
}

internal fun EditorState.resetVisualIndex(count: Int = lineCount) {
    visualIndex.resetHidden(count, hiddenRanges)
    applyExtraVisualHeights(count)
}

internal fun EditorState.resetWrapVisualHeights() {
    visualIndex.resetWrapHeights(hiddenRanges)
    applyExtraVisualHeights(lineCount)
}
