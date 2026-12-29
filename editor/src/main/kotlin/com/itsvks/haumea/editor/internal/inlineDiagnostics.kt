package com.itsvks.haumea.editor.internal

import androidx.compose.ui.graphics.Color
import com.itsvks.haumea.editor.settings.InlineDiagnosticsOptions
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity

internal data class InlineDiagnosticText(
    val severity: DiagnosticSeverity,
    val text: String,
)

/**
 * Priority rank for this severity, where smaller numbers represent higher severity.
 */
internal fun DiagnosticSeverity.rank(): Int = when (this) {
    DiagnosticSeverity.Error -> 0
    DiagnosticSeverity.Warning -> 1
    DiagnosticSeverity.Information -> 2
    DiagnosticSeverity.Hint -> 3
}

internal fun List<Diagnostic>.countInlineForLine(
    options: InlineDiagnosticsOptions,
): Int {
    if (!options.enabled || isEmpty()) return 0

    val maxRank = options.minSeverity.rank()
    var count = 0
    for (i in indices) {
        (val severity, val message) = this[i]

        if (severity.rank() <= maxRank && message.isNotBlank()) {
            if (!options.showMultiplePerLine) return 1
            count++
        }
    }
    return count
}

internal fun List<Diagnostic>.inlineEntriesForLine(
    options: InlineDiagnosticsOptions,
): List<InlineDiagnosticText> {
    if (!options.enabled || isEmpty()) return emptyList()

    val maxRank = options.minSeverity.rank()
    if (!options.showMultiplePerLine) {
        var best: Diagnostic? = null
        var bestRank = Int.MAX_VALUE

        for (i in indices) {
            val d = this[i]
            val r = d.severity.rank()
            if (r <= maxRank && d.message.isNotBlank() && r < bestRank) {
                bestRank = r
                best = d
            }
        }
        val primary = best ?: return emptyList()
        return listOf(formatInlineDiagnosticEntry(primary, options))
    }

    val eligible = ArrayList<Diagnostic>(size)
    for (i in indices) {
        val d = this[i]
        if (d.severity.rank() <= maxRank && d.message.isNotBlank()) {
            eligible.add(d)
        }
    }

    if (eligible.isEmpty()) return emptyList()
    if (eligible.size > 1) eligible.sortBy { it.severity.rank() }

    return eligible.map { formatInlineDiagnosticEntry(it, options) }
}

internal fun List<Diagnostic>.resolveInlineSeverity(
    options: InlineDiagnosticsOptions,
): DiagnosticSeverity? {
    if (!options.enabled || isEmpty()) return null

    val maxRank = options.minSeverity.rank()
    var best: DiagnosticSeverity? = null
    var bestRank = Int.MAX_VALUE

    for (i in indices) {
        val sev = this[i].severity
        val r = sev.rank()
        if (r <= maxRank && r < bestRank) {
            bestRank = r
            best = sev
        }
    }
    return best
}

internal fun DiagnosticSeverity.resolveInlineColor(
    options: InlineDiagnosticsOptions,
    fallbackError: Color,
    fallbackWarning: Color,
    fallbackInfo: Color,
    fallbackHint: Color,
): Color = when (this) {
    DiagnosticSeverity.Error -> if (options.errorColor != Color.Unspecified) options.errorColor else fallbackError
    DiagnosticSeverity.Warning -> if (options.warningColor != Color.Unspecified) options.warningColor else fallbackWarning
    DiagnosticSeverity.Information -> if (options.infoColor != Color.Unspecified) options.infoColor else fallbackInfo
    DiagnosticSeverity.Hint -> if (options.hintColor != Color.Unspecified) options.hintColor else fallbackHint
}

private fun formatInlineDiagnosticEntry(
    diagnostic: Diagnostic,
    options: InlineDiagnosticsOptions,
): InlineDiagnosticText {
    val body = formatSingleInlineDiagnostic(diagnostic, options)
    val withPrefix = if (options.prefix.isNotEmpty()) "${options.prefix}$body" else body
    val maxLen = options.maxMessageLength
    val finalText = if (maxLen > 0 && withPrefix.length > maxLen) {
        if (maxLen == 1) "..." else "${withPrefix.substring(0, maxLen - 1)}..."
    } else {
        withPrefix
    }
    return InlineDiagnosticText(diagnostic.severity, finalText)
}

private fun formatSingleInlineDiagnostic(
    diagnostic: Diagnostic,
    options: InlineDiagnosticsOptions,
): String {
    val cleanMsg = normalizeSingleLine(diagnostic.message)
    val hasSource = options.showSource && !diagnostic.source.isNullOrBlank()
    val hasCode = options.showCode && !diagnostic.code.isNullOrBlank()
    return buildString(cleanMsg.length + 16) {
        if (hasSource) {
            append(diagnostic.source)
            append(": ")
        }
        append(cleanMsg)
        if (hasCode) {
            append(" [")
            append(diagnostic.code)
            append(']')
        }
    }
}

private fun normalizeSingleLine(raw: String): String {
    val sb = StringBuilder(raw.length)
    var lastWasSpace = false
    for (i in raw.indices) {
        val c = raw[i]
        if (c == '\n' || c == '\r' || c == '\t' || c == ' ') {
            if (!lastWasSpace && sb.isNotEmpty()) {
                sb.append(' ')
                lastWasSpace = true
            }
        } else {
            sb.append(c)
            lastWasSpace = false
        }
    }
    if (lastWasSpace && sb.isNotEmpty()) sb.setLength(sb.length - 1)
    return sb.toString()
}
