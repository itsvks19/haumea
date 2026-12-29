package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.core.graphics.withTranslation
import androidx.core.util.isNotEmpty
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.inlineEntriesForLine
import com.itsvks.haumea.editor.internal.resolveInlineColor
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.util.replacedOpenerColumn
import kotlin.math.min

internal fun DrawScope.drawLineFoldAndNote(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    measurer: TextMeasurer,
    cachedLine: CachedLine,
    lineIndex: Int,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    charWidth: Float,
    gutterWidth: Float,
    zoom: Float,
    lo: Int,
    hi: Int,
    drawEolGlyphs: Boolean,
    belowDiagStartY: Float = lineTopY + lineHeight,
) {
    val fold = state.foldRangeAt(lineIndex)
    val isFolded = fold != null && state.isFolded(lineIndex)
    val lastVisualLine = (cachedLine.visualLines - 1).coerceAtLeast(0)
    val rawLineRightX = lineLeft + cachedLine.lineRight(lastVisualLine, metrics.charWidth) * zoom
    var tailX = rawLineRightX + charWidth * 0.6f
    val tailY = lineTopY + lastVisualLine * lineHeight

    if (drawEolGlyphs && !isFolded && lineIndex < state.lineCount - 1) {
        val isCrlf = cachedLine.text.endsWith('\r')
        val eolWidth = charWidth * 0.72f
        val eolHeight = lineHeight * 0.30f
        val startX = rawLineRightX + charWidth * 0.22f
        val midY = tailY + lineHeight * 0.56f

        if (startX + eolWidth >= gutterWidth && startX <= size.width) {
            val arrowStartX = if (isCrlf) {
                caches.whitespaceBatch.addLine(startX, midY - eolHeight, startX, midY + eolHeight * 0.4f)
                startX + charWidth * 0.32f
            } else {
                startX
            }
            val topY = midY - eolHeight * 0.9f
            val rightX = arrowStartX + eolWidth
            val tip = min(charWidth * 0.22f, lineHeight * 0.14f)

            caches.whitespaceBatch.addLine(rightX, topY, rightX, midY)
            caches.whitespaceBatch.addLine(rightX, midY, arrowStartX, midY)
            caches.whitespaceBatch.addLine(arrowStartX + tip, midY - tip, arrowStartX, midY)
            caches.whitespaceBatch.addLine(arrowStartX + tip, midY + tip, arrowStartX, midY)
            tailX = rightX + charWidth * 0.6f
        }
    }

    val scaledPadH = metrics.pillPaddingHorizontal * zoom
    val scaledPadV = metrics.pillPaddingVertical * zoom

    if (isFolded) {
        val pillLayout = caches.pillLayoutFor(fold.collapsedText)
        val pillWidth = pillLayout.size.width * zoom + scaledPadH * 2
        val openerColumn = replacedOpenerColumn(cachedLine.text, fold.collapsedText)
        val pillLeft = if (openerColumn >= 0) {
            val displayColumn = cachedLine.documentToDisplay(openerColumn)
            if (cachedLine.visualLineOf(displayColumn) == lastVisualLine) {
                lineLeft + cachedLine.horizontalPosition(displayColumn, metrics.charWidth) * zoom
            } else {
                tailX
            }
        } else {
            tailX
        }

        if (openerColumn >= 0 && pillLeft < tailX) {
            // mask the original trailing opener so the fold pill replaces it cleanly
            val maskBg = if (lineIndex == state.cursorLine && lo == hi) colors.currentLine else colors.background
            val lineRightX =
                lineLeft + cachedLine.lineRight(lastVisualLine, metrics.charWidth) * zoom + charWidth * 0.2f
            drawRect(
                color = maskBg,
                topLeft = Offset(pillLeft, tailY),
                size = Size((lineRightX - pillLeft).coerceAtLeast(pillWidth), lineHeight)
            )
        }

        drawRoundRect(
            color = colors.foldPlaceholderBg,
            topLeft = Offset(pillLeft, tailY + scaledPadV),
            size = Size(pillWidth, lineHeight - scaledPadV * 2),
            cornerRadius = metrics.pillRadius,
        )

        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.withTranslation(
                x = pillLeft + scaledPadH,
                y = tailY + (lineHeight - pillLayout.size.height * zoom) * 0.5f,
            ) {
                if (zoom != 1f) scale(zoom, zoom)
                pillLayout.multiParagraph.paint(canvas)
            }
        }
        tailX = pillLeft + pillWidth + charWidth * 0.6f
    }

    val lineNote = state.lineAnnotationOnLine(lineIndex)
    if (lineNote != null && lineNote.text.isNotEmpty()) {
        val noteStyle = if (lineNote.color != null) {
            metrics.ghostExtraStyle.copy(color = lineNote.color)
        } else {
            metrics.ghostExtraStyle
        }
        val noteKey = if (lineNote.color != null) "${lineNote.color.toArgb()}:${lineNote.text}" else lineNote.text
        val noteLayout = caches.annotationLayouts.getOrPut(noteKey) {
            if (caches.annotationLayouts.size > 256) caches.annotationLayouts.clear()

            measurer.measure(
                text = AnnotatedString(lineNote.text),
                style = noteStyle,
                softWrap = false,
                maxLines = 1,
                skipCache = true
            )
        }
        val noteX = tailX + charWidth * 2.5f
        val noteWidth = noteLayout.size.width * zoom

        if (zoom > 0f) {
            val rightUnscaled = (noteX + noteWidth - lineLeft) / zoom
            if (rightUnscaled > state.maxDecorationWidth) state.maxDecorationWidth = rightUnscaled
        }

        if (noteX <= size.width && noteX + noteWidth >= gutterWidth) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.withTranslation(
                    x = noteX,
                    y = tailY + (lineHeight - noteLayout.size.height * zoom) * 0.5f,
                ) {
                    if (zoom != 1f) scale(zoom, zoom)
                    noteLayout.multiParagraph.paint(canvas)
                }
            }
        }
        tailX = noteX + noteWidth + charWidth * 0.8f
    }

    val inlineDiagOptions = state.settings.inlineDiagnostics
    if (
        inlineDiagOptions.enabled &&
        state.diagnosticsByLine.isNotEmpty() &&
        (!inlineDiagOptions.onlyCurrentLine || lineIndex == state.cursorLine)
    ) {
        val entries = state.diagnosticsOnLine(lineIndex).inlineEntriesForLine(inlineDiagOptions)
        if (entries.isNotEmpty()) {
            val padH = if (inlineDiagOptions.showPillBackground) scaledPadH else 0f
            val isBelow = inlineDiagOptions.position == InlineDiagnosticsPosition.BelowLine
            val accentWidth = if (isBelow && inlineDiagOptions.showAccentBar) {
                (metrics.dividerWidth * inlineDiagOptions.accentBarWidth.value * zoom).coerceAtLeast(1.5f)
            } else {
                0f
            }
            val accentGap = if (accentWidth > 0f) accentWidth + charWidth * 0.45f else 0f
            val pillGap = charWidth * inlineDiagOptions.pillGapChars.coerceAtLeast(0.25f)
            val startX = if (isBelow) {
                lineLeft + cachedLine.indentSpaces * charWidth
            } else {
                tailX + charWidth * inlineDiagOptions.paddingChars.coerceAtLeast(0.5f)
            }

            var currentX = startX
            for (entryIndex in entries.indices) {
                (val severity, val text) = entries[entryIndex]

                val baseColor = severity.resolveInlineColor(
                    options = inlineDiagOptions,
                    fallbackError = colors.diagnosticError,
                    fallbackWarning = colors.diagnosticWarning,
                    fallbackInfo = colors.diagnosticInfo,
                    fallbackHint = colors.diagnosticHint,
                )

                val textColor = baseColor.copy(alpha = (baseColor.alpha * inlineDiagOptions.textAlpha).coerceIn(0f, 1f))
                val key = "${textColor.toArgb()}:$text"
                val diagLayout = caches.inlineDiagLayouts.getOrPut(key) {
                    if (caches.inlineDiagLayouts.size > 256) caches.inlineDiagLayouts.clear()
                    measurer.measure(
                        AnnotatedString(text),
                        metrics.inlineDiagStyle.copy(color = textColor),
                        softWrap = false,
                        maxLines = 1,
                        skipCache = true,
                    )
                }
                val pillX = if (isBelow) startX else currentX
                val pillY = if (isBelow) belowDiagStartY + entryIndex * lineHeight else tailY
                val pillWidth = diagLayout.size.width * zoom + padH * 2f + accentGap

                if (zoom > 0f) {
                    val rightUnscaled = (pillX + pillWidth - lineLeft) / zoom
                    if (rightUnscaled > state.maxDecorationWidth) state.maxDecorationWidth = rightUnscaled
                }

                if (pillX <= size.width && pillX + pillWidth >= gutterWidth) {
                    if (inlineDiagOptions.showPillBackground && inlineDiagOptions.pillBackgroundAlpha > 0f) {
                        val pillBg = baseColor.copy(
                            alpha = (baseColor.alpha * inlineDiagOptions.pillBackgroundAlpha).coerceIn(0f, 1f),
                        )
                        drawRoundRect(
                            color = pillBg,
                            topLeft = Offset(pillX, pillY + scaledPadV),
                            size = Size(pillWidth, lineHeight - scaledPadV * 2f),
                            cornerRadius = metrics.pillRadius,
                        )
                    }
                    if (accentWidth > 0f) {
                        drawRoundRect(
                            color = textColor,
                            topLeft = Offset(pillX, pillY + scaledPadV),
                            size = Size(accentWidth, lineHeight - scaledPadV * 2f),
                            cornerRadius = metrics.pillRadius,
                        )
                    }
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.withTranslation(
                            x = pillX + padH + accentGap,
                            y = pillY + (lineHeight - diagLayout.size.height * zoom) * 0.5f,
                        ) {
                            if (zoom != 1f) scale(zoom, zoom)
                            diagLayout.multiParagraph.paint(canvas)
                        }
                    }
                }
                if (!isBelow) {
                    currentX += pillWidth + pillGap
                }
            }
        }
    }
}
