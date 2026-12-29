package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.language.fold.FoldRange
import kotlin.math.max
import kotlin.math.min

/**
 * Maximum UTF-16 code units exposed in a single SemanticsNode to keep Binder IPC safe
 */
internal const val MAX_SEMANTICS_TEXT_CHARS = 16 * 1024

internal const val MAX_ANNOUNCED_LINE_CHARS = 160
internal const val MAX_ANNOUNCED_DIAG_CHARS = 120

/**
 * Character window from [start] (inclusive) to [end] (exclusive) exposed to Android accessibility
 * services.
 */
internal data class SemanticsWindow(val start: Int, val end: Int) {
    val length: Int get() = (end - start).coerceAtLeast(0)
}

/**
 * Picks a character window centered around [cursor] and capped at [maxChars].
 * For documents that already fit within [maxChars], covers the whole document from `0` to [length].
 */
internal fun computeSemanticsWindow(
    length: Int,
    cursor: Int,
    maxChars: Int = MAX_SEMANTICS_TEXT_CHARS,
): SemanticsWindow {
    val safeLen = length.coerceAtLeast(0)
    val cap = maxChars.coerceAtLeast(1)

    if (safeLen <= cap) return SemanticsWindow(0, safeLen)

    val safeCursor = cursor.coerceIn(0, safeLen)
    val half = cap / 2
    val start = (safeCursor - half).coerceIn(0, safeLen - cap)
    return SemanticsWindow(start, start + cap)
}

/**
 * Maps document offsets `[start, end]` into coordinates relative to this window, clamped to its bounds.
 */
internal fun SemanticsWindow.toRelativeRange(
    start: Int,
    end: Int,
): Pair<Int, Int> {
    return (start - this.start).coerceIn(0, length) to (end - this.start).coerceIn(0, length)
}

/**
 * Maps an offset inside this window back to a document UTF-16 offset.
 */
internal fun SemanticsWindow.toDocumentOffset(relativeOffset: Int): Int =
    (start + relativeOffset).coerceIn(start, end)

internal fun formatSemanticsStateDescription(
    line: Int,
    column: Int,
    selectionLength: Int,
    extraCursorCount: Int,
    readOnly: Boolean,
    foldRange: FoldRange?,
    isFolded: Boolean,
    lineDiagnostics: List<Diagnostic>,
    lineText: String,
): String = buildString(128) {
    append("Line ").append(line + 1).append(", column ").append(column + 1)
    if (extraCursorCount > 0) {
        append(", ").append(extraCursorCount + 1).append(" cursors")
    }
    if (selectionLength > 0) {
        append(", ").append(selectionLength).append(" selected")
    }
    if (readOnly) {
        append(", read-only")
    }
    if (foldRange != null) {
        if (isFolded) {
            val hiddenLines = (foldRange.endLine - foldRange.startLine).coerceAtLeast(1)
            append(", folded (").append(hiddenLines)
                .append(if (hiddenLines == 1) " line hidden)" else " lines hidden)")
        } else {
            append(", foldable region")
        }
    }
    if (lineDiagnostics.isNotEmpty()) {
        (val severity, val message) = lineDiagnostics.minBy { it.severity.rank() }
        val sevLabel = when (severity) {
            DiagnosticSeverity.Error -> "error"
            DiagnosticSeverity.Warning -> "warning"
            DiagnosticSeverity.Information -> "info"
            DiagnosticSeverity.Hint -> "hint"
        }
        val msg = truncateForAnnouncement(message, MAX_ANNOUNCED_DIAG_CHARS)
        if (lineDiagnostics.size == 1) {
            append(", ").append(sevLabel)
            if (msg.isNotEmpty()) append(": ").append(msg)
        } else {
            append(", ").append(lineDiagnostics.size).append(" diagnostics (").append(sevLabel)
            if (msg.isNotEmpty()) append(": ").append(msg)
            append(')')
        }
    }
    val preview = truncateForAnnouncement(lineText, MAX_ANNOUNCED_LINE_CHARS)
    if (preview.isEmpty()) {
        append(", blank line")
    } else {
        append(", ").append(preview)
    }
}

private fun truncateForAnnouncement(raw: String, maxChars: Int): String {
    val sb = StringBuilder(min(raw.length, maxChars + 1))
    var lastWasSpace = false

    for (i in raw.indices) {
        val c = raw[i]

        if (c == '\n' || c == '\r' || c == '\t' || c == ' ') {
            if (sb.isNotEmpty() && !lastWasSpace) {
                sb.append(' ')
                lastWasSpace = true
            }
        } else {
            sb.append(c)
            lastWasSpace = false
        }
        if (sb.length > maxChars) break
    }

    if (lastWasSpace && sb.isNotEmpty()) sb.setLength(sb.length - 1)

    return if (sb.length > maxChars) {
        sb.setLength(max(0, maxChars - 1))
        sb.append('…')
        sb.toString()
    } else {
        sb.toString()
    }
}
