package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import kotlin.math.max

internal fun EditorState.setDiagnosticsImpl(diagnostics: List<Diagnostic>) {
    diagnosticsByLine.clear()
    allDiagnosticsList = diagnostics
    for (d in diagnostics) {
        val start = d.range.startLine.coerceIn(0, max(0, lineCount - 1))
        val end = d.range.endLine.coerceIn(start, max(0, lineCount - 1))
        for (line in start..end) {
            val existing = diagnosticsByLine.get(line)
            if (existing == null) {
                diagnosticsByLine.put(line, arrayListOf(d))
            } else {
                existing.add(d)
            }
        }
    }
    maxDecorationWidth = 0f
    if (settings.inlineDiagnostics.enabled &&
        settings.inlineDiagnostics.position == InlineDiagnosticsPosition.BelowLine
    ) {
        resetVisualIndex(lineCount)
        clampScroll()
    }
    diagnosticsVersion++
    version++
}

internal fun EditorState.clearDiagnosticsImpl() {
    if (allDiagnosticsList.isEmpty()) return
    diagnosticsByLine.clear()
    allDiagnosticsList = emptyList()
    maxDecorationWidth = 0f
    if (settings.inlineDiagnostics.enabled &&
        settings.inlineDiagnostics.position == InlineDiagnosticsPosition.BelowLine
    ) {
        resetVisualIndex(lineCount)
        clampScroll()
    }
    diagnosticsVersion++
    version++
}

internal fun EditorState.jumpToAdjacentDiagnostic(forward: Boolean): Diagnostic? {
    if (allDiagnosticsList.isEmpty()) return null
    val cLine = buffer.lineOf(cursor)
    val cCol = (cursor - buffer.lineStart(cLine)).coerceAtLeast(0)
    val target = allDiagnosticsList.findAdjacent(cLine, cCol, forward) ?: return null
    val line = target.range.startLine.coerceIn(0, max(0, lineCount - 1))
    revealLine(line)
    val lineLen = buffer.line(line).length
    val col = target.range.startColumn.coerceIn(0, lineLen)
    val off = (buffer.lineStart(line) + col).coerceIn(0, length)
    anchor = off
    cursor = off
    touchCaret()
    return target
}

internal fun EditorState.highestSeverityOnLineImpl(line: Int): DiagnosticSeverity? {
    val list = diagnosticsByLine.get(line) ?: return null
    var best: DiagnosticSeverity? = null
    for (d in list) {
        if (best == null || d.severity.ordinal < best.ordinal) {
            best = d.severity
        }
    }
    return best
}

/**
 * Returns the next or previous diagnostic relative to `(currentLine, currentColumn)`.
 *
 * Returns null when this list is empty.
 */
internal fun List<Diagnostic>.findAdjacent(
    currentLine: Int,
    currentColumn: Int,
    forward: Boolean,
): Diagnostic? {
    if (isEmpty()) return null

    val sorted = sortedWith(compareBy({ it.range.startLine }, { it.range.startColumn }))
    if (sorted.size == 1) return sorted[0]

    return if (forward) {
        sorted.firstOrNull {
            it.range.startLine > currentLine || (it.range.startLine == currentLine && it.range.startColumn > currentColumn)
        } ?: sorted.first()
    } else {
        sorted.lastOrNull {
            it.range.startLine < currentLine || (it.range.startLine == currentLine && it.range.startColumn < currentColumn)
        } ?: sorted.last()
    }
}
