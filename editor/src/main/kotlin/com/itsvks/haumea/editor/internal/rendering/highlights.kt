package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.language.highlight.DocumentHighlightKind
import com.itsvks.haumea.style.EditorColors
import kotlin.math.abs
import kotlin.math.min

internal fun DrawScope.drawBracketBox(
    cachedLine: CachedLine,
    documentColumn: Int,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    charWidth: Float,
    stroke: Stroke,
    bgColor: Color,
    borderColor: Color,
    zoom: Float = 1f
) {
    val displayColumn = cachedLine.documentToDisplay(documentColumn)

    val layout = cachedLine.layout
    if (layout == null) {
        if (displayColumn !in cachedLine.text.indices) return

        val rectTopLeft = Offset(lineLeft + displayColumn * charWidth * zoom - 1f, lineTopY + 1f)
        val rectSize = Size((charWidth * zoom + 2f).coerceAtLeast(4f), lineHeight - 2f)

        drawRect(bgColor, rectTopLeft, rectSize)
        drawRect(borderColor, rectTopLeft, rectSize, style = stroke)
        return
    }

    val maxOffset = layout.layoutInput.text.length
    if (displayColumn !in 0 until maxOffset) return

    val box = layout.getBoundingBox(displayColumn)
    val line = layout.getLineForOffset(displayColumn)
    val boxLeft = min(box.left, box.right)
    val boxWidth = abs(box.width)

    val rectTopLeft = Offset(lineLeft + boxLeft * zoom - 1f, lineTopY + line * lineHeight + 1f)
    val rectSize = Size((boxWidth * zoom + 2f).coerceAtLeast(4f), lineHeight - 2f)
    drawRect(bgColor, rectTopLeft, rectSize)
    drawRect(borderColor, rectTopLeft, rectSize, style = stroke)
}

internal fun DrawScope.drawLineHighlights(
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
    zoom: Float,
    matchOpenLine: Int,
    matchOpenColumn: Int,
    matchCloseLine: Int,
    matchCloseColumn: Int,
) {
    val documentHighlights = state.documentHighlightsOnLine(lineIndex)
    for ((val range, val kind) in documentHighlights) {
        val segment = range.segmentOnLine(lineIndex, lineLength) ?: continue

        val displayStart = cachedLine.documentToDisplay(segment.first, biasRight = true)
        val displayEnd = cachedLine.documentToDisplay(segment.last, biasRight = false)

        val bg = when (kind) {
            DocumentHighlightKind.Text -> colors.highlightTextBg
            DocumentHighlightKind.Read -> colors.highlightReadBg
            DocumentHighlightKind.Write -> colors.highlightWriteBg
        }

        cachedLine.forEachSegment(displayStart, displayEnd, metrics.charWidth) { visualLine, left, right ->
            drawRoundRect(
                color = bg,
                topLeft = Offset(
                    x = lineLeft + left * zoom,
                    y = lineTopY + visualLine * lineHeight + 1f
                ),
                size = Size((right - left) * zoom, lineHeight - 2f),
                cornerRadius = metrics.pillRadius
            )
        }
    }

    val searchMatches = state.searchMatchesOnLine(lineIndex)
    if (searchMatches.isNotEmpty()) {
        val activeMatch = state.searchState.activeMatch

        for ((val range, val startOffset, val endOffset) in searchMatches) {
            val segment = range.segmentOnLine(lineIndex, lineLength) ?: continue

            val displayStart = cachedLine.documentToDisplay(segment.first, biasRight = true)
            val displayEnd = cachedLine.documentToDisplay(segment.last, biasRight = false)

            val isActive = activeMatch != null &&
                    activeMatch.startOffset == startOffset &&
                    activeMatch.endOffset == endOffset

            val bg = if (isActive) colors.searchActiveMatchBg else colors.searchMatchBg

            cachedLine.forEachSegment(displayStart, displayEnd, metrics.charWidth) { visualLine, left, right ->
                val topLeft = Offset(lineLeft + left * zoom, lineTopY + visualLine * lineHeight + 1f)
                val size = Size((right - left) * zoom, lineHeight - 2f)

                drawRoundRect(
                    color = bg,
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = metrics.pillRadius
                )

                if (isActive) {
                    drawRoundRect(
                        color = colors.searchActiveMatchBorder,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = metrics.pillRadius,
                        style = caches.bracketStroke
                    )
                }
            }
        }
    }

    if (lineIndex == matchOpenLine && matchOpenColumn in 0 until lineLength) {
        drawBracketBox(
            cachedLine = cachedLine,
            documentColumn = matchOpenColumn,
            lineLeft = lineLeft,
            lineTopY = lineTopY,
            lineHeight = lineHeight,
            charWidth = metrics.charWidth,
            stroke = caches.bracketStroke,
            bgColor = colors.bracketMatchBg,
            borderColor = colors.bracketMatchBorder,
            zoom = zoom
        )
    }

    if (lineIndex == matchCloseLine && matchCloseColumn in 0 until lineLength) {
        drawBracketBox(
            cachedLine = cachedLine,
            documentColumn = matchCloseColumn,
            lineLeft = lineLeft,
            lineTopY = lineTopY,
            lineHeight = lineHeight,
            charWidth = metrics.charWidth,
            stroke = caches.bracketStroke,
            bgColor = colors.bracketMatchBg,
            borderColor = colors.bracketMatchBorder,
            zoom = zoom
        )
    }

    if (state.isSnippetActive) {
        val stops = state.snippetStopsOnLine(lineIndex)
        for ([columnRange, isActiveStop] in stops) {
            val displayStart = cachedLine.documentToDisplay(columnRange.first, biasRight = true)
            val displayEnd = cachedLine.documentToDisplay(columnRange.last, biasRight = false)

            val bg = if (isActiveStop) colors.bracketMatchBg else colors.highlightTextBg

            if (displayStart < displayEnd) {
                cachedLine.forEachSegment(displayStart, displayEnd, metrics.charWidth) { visualLine, left, right ->
                    val topLeft = Offset(lineLeft + left * zoom, lineTopY + visualLine * lineHeight + 1f)
                    val size = Size((right - left) * zoom, lineHeight - 2f)

                    drawRoundRect(
                        color = bg,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = metrics.pillRadius
                    )

                    if (isActiveStop) {
                        drawRoundRect(
                            color = colors.bracketMatchBorder,
                            topLeft = topLeft,
                            size = size,
                            cornerRadius = metrics.pillRadius,
                            style = caches.bracketStroke
                        )
                    }
                }
            } else {
                val x = lineLeft + cachedLine.horizontalPosition(displayStart, metrics.charWidth) * zoom
                val visualLine = cachedLine.visualLineOf(displayStart)

                drawRect(
                    color = if (isActiveStop) colors.bracketMatchBorder else colors.highlightTextBg,
                    topLeft = Offset(x - 1f, lineTopY + visualLine * lineHeight + 2f),
                    size = Size(3f, lineHeight - 4f),
                )
            }
        }
    }

    if (state.isLinkedEditingActive) {
        val linked = state.linkedRangesOnLine(lineIndex)
        for ([columnRange, isActiveRange] in linked) {
            val displayStart = cachedLine.documentToDisplay(columnRange.first, biasRight = true)
            val displayEnd = cachedLine.documentToDisplay(columnRange.last, biasRight = false)

            val bg = if (isActiveRange) colors.bracketMatchBg else colors.highlightTextBg
            val border = if (isActiveRange) colors.bracketMatchBorder else colors.bracketMatchBorder.copy(alpha = 0.7f)

            if (displayStart < displayEnd) {
                cachedLine.forEachSegment(displayStart, displayEnd, metrics.charWidth) { visualLine, left, right ->
                    val topLeft = Offset(lineLeft + left * zoom, lineTopY + visualLine * lineHeight + 1f)
                    val size = Size((right - left) * zoom, lineHeight - 2f)

                    drawRoundRect(
                        color = bg,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = metrics.pillRadius
                    )

                    drawRoundRect(
                        color = border,
                        topLeft = topLeft,
                        size = size,
                        cornerRadius = metrics.pillRadius,
                        style = caches.bracketStroke
                    )
                }
            } else {
                val x = lineLeft + cachedLine.horizontalPosition(displayStart, metrics.charWidth) * zoom
                val visualLine = cachedLine.visualLineOf(displayStart)

                drawRect(
                    color = border,
                    topLeft = Offset(x - 1f, lineTopY + visualLine * lineHeight + 2f),
                    size = Size(2.5f, lineHeight - 4f),
                )
            }
        }
    }
}
