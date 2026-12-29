package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.DetectedIndentation
import kotlin.math.abs

private val INDENT_WIDTH_PRIORITY = intArrayOf(4, 2, 8, 3, 6, 5, 7)

internal fun detectIndentationFromLines(
    lines: List<String>,
    defaultUseTabs: Boolean = false,
    defaultIndentSize: Int = 4,
): DetectedIndentation {
    val safeDefaultSize = defaultIndentSize.coerceAtLeast(1)
    var sampled = 0
    var tabLines = 0
    var spaceLines = 0
    var prevSpaces = 0
    var prevWasSpaceIndented = false
    val diffCounts = IntArray(9)
    val absCounts = IntArray(9)

    for (i in lines.indices) {
        val line = lines[i]
        if (line.isEmpty()) continue
        var idx = 0
        val len = line.length
        var spaces = 0
        var tabs = 0
        while (idx < len) {
            when (line[idx]) {
                ' ' -> {
                    spaces++
                    idx++
                }

                '\t' -> {
                    tabs++
                    idx++
                }

                else -> break
            }
        }
        // skip whitespace-only lines and `\r` lines
        if (idx >= len || (line[idx] == '\r' && idx + 1 >= len)) continue

        // skip block-comment alignment continuations like " * foo"
        if (spaces == 1 && tabs == 0 && line[idx] == '*') continue

        sampled++
        if (tabs > 0 && spaces == 0) {
            tabLines++
            prevWasSpaceIndented = false
            prevSpaces = 0
            continue
        }

        if (spaces >= 2 && tabs == 0) {
            spaceLines++
            val delta = abs(spaces - prevSpaces)
            if (delta in 2..8) {
                diffCounts[delta]++
            }

            for (w in 2..8) {
                if (spaces % w == 0) absCounts[w]++
            }

            prevSpaces = spaces
            prevWasSpaceIndented = true
        } else if (spaces == 0 && tabs == 0) {
            if (prevWasSpaceIndented && prevSpaces in 2..8) {
                diffCounts[prevSpaces]++
            }
            prevSpaces = 0
            prevWasSpaceIndented = false
        }
    }

    if (tabLines == 0 && spaceLines == 0) {
        return DetectedIndentation(defaultUseTabs, safeDefaultSize, sampled)
    }

    if (tabLines > spaceLines) {
        return DetectedIndentation(useTabs = true, indentSize = safeDefaultSize, sampledLines = sampled)
    }

    var bestWidth = 0
    var bestCount = 0
    for (w in INDENT_WIDTH_PRIORITY) {
        if (diffCounts[w] > bestCount) {
            bestCount = diffCounts[w]
            bestWidth = w
        }
    }

    if (bestWidth == 0) {
        for (w in INDENT_WIDTH_PRIORITY) {
            if (absCounts[w] > bestCount) {
                bestCount = absCounts[w]
                bestWidth = w
            }
        }
    }

    val finalWidth = if (bestWidth > 0) bestWidth else safeDefaultSize
    return DetectedIndentation(useTabs = false, indentSize = finalWidth, sampledLines = sampled)
}

internal fun EditorState.detectIndentationImpl(
    maxSampledLines: Int,
    defaultIndentSize: Int,
    defaultUseTabs: Boolean,
): DetectedIndentation {
    val limit = maxSampledLines.coerceAtLeast(1).coerceAtMost(lineCount)
    val sample = if (limit > 0) buffer.lines(0, limit) else emptyList()
    return detectIndentationFromLines(
        lines = sample,
        defaultUseTabs = defaultUseTabs,
        defaultIndentSize = defaultIndentSize,
    )
}

internal fun EditorState.applyDetectedIndentationImpl(maxSampledLines: Int): DetectedIndentation {
    val detected = detectIndentationImpl(
        maxSampledLines = maxSampledLines,
        defaultIndentSize = settings.indentSize,
        defaultUseTabs = settings.useTabs,
    )
    updateSettings {
        it.copy(useTabs = detected.useTabs, indentSize = detected.indentSize)
    }
    return detected
}
