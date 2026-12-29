package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.style.EditorColors

internal fun DrawScope.drawLineDiagnostics(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    cachedLine: CachedLine,
    lineIndex: Int,
    lineLength: Int,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    charWidth: Float,
    zoom: Float,
) {
    val diagnostics = state.diagnosticsOnLine(lineIndex)
    if (diagnostics.isEmpty()) return

    val scaledAmplitude = metrics.waveAmplitude * zoom
    val scaledStep = metrics.waveStep * zoom

    val squiggleStroke = if (zoom == 1f) {
        metrics.squiggleStroke
    } else {
        Stroke(
            width = (metrics.squiggleStroke.width * zoom).coerceIn(metrics.squiggleMinWidth, metrics.squiggleMaxWidth),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    for ((val range, val severity) in diagnostics) {
        val segment = range.segmentOnLine(lineIndex, lineLength) ?: continue

        val displayStart = cachedLine.documentToDisplay(segment.first, biasRight = true)
        val displayEnd = cachedLine.documentToDisplay(segment.last, biasRight = false)

        val diagnosticColor = when (severity) {
            DiagnosticSeverity.Error -> colors.diagnosticError
            DiagnosticSeverity.Warning -> colors.diagnosticWarning
            DiagnosticSeverity.Information -> colors.diagnosticInfo
            DiagnosticSeverity.Hint -> colors.diagnosticHint
        }

        if (displayStart < displayEnd) {
            cachedLine.forEachSegment(displayStart, displayEnd, metrics.charWidth) { visualLine, left, right ->
                val baseY = lineTopY + (visualLine + 1) * lineHeight - scaledAmplitude * 1.4f
                if (severity == DiagnosticSeverity.Hint) {
                    drawDottedLine(
                        startX = lineLeft + left * zoom,
                        endX = lineLeft + right * zoom,
                        baseY = baseY,
                        color = diagnosticColor,
                        step = scaledStep,
                        dotRadius = (squiggleStroke.width * 0.65f).coerceAtLeast(0.8f),
                    )
                } else {
                    drawSquiggle(
                        path = caches.reusablePath,
                        startX = lineLeft + left * zoom,
                        endX = lineLeft + right * zoom,
                        baseY = baseY,
                        amplitude = scaledAmplitude,
                        step = scaledStep,
                        color = diagnosticColor,
                        stroke = squiggleStroke,
                    )
                }
            }
        } else {
            val x = lineLeft + cachedLine.horizontalPosition(displayStart, metrics.charWidth) * zoom
            val visualLine = cachedLine.visualLineOf(displayStart)
            val baseY = lineTopY + (visualLine + 1) * lineHeight - scaledAmplitude * 1.4f

            drawSquiggle(
                path = caches.reusablePath,
                startX = x,
                endX = x + charWidth,
                baseY = baseY,
                amplitude = scaledAmplitude,
                step = scaledStep,
                color = diagnosticColor,
                stroke = squiggleStroke,
            )
        }
    }
}
