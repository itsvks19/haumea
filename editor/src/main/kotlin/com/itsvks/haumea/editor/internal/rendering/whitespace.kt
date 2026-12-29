package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.style.EditorWhitespace
import com.itsvks.haumea.style.RenderWhitespace
import kotlin.math.max
import kotlin.math.min

internal fun DrawScope.collectLineWhitespace(
    state: EditorState,
    metrics: EditorMetrics,
    batch: WhitespaceBatch,
    cachedLine: CachedLine,
    lineIndex: Int,
    renderWhitespace: RenderWhitespace,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    charWidth: Float,
    dotMidOffset: Float,
    gutterWidth: Float,
    zoom: Float,
    lo: Int,
    hi: Int,
) {
    val inlayMap = cachedLine.inlayMap

    if (renderWhitespace == RenderWhitespace.All) {
        if (!cachedLine.wsReady) {
            cacheLineWhitespace(state, metrics, cachedLine)
        }

        val dots = cachedLine.wsDots
        if (dots != null) {
            var index = 0
            while (index + 1 < dots.size) {
                val dotX = lineLeft + dots[index] * zoom
                if (dotX in gutterWidth..size.width) {
                    batch.addDot(dotX, lineTopY + dots[index + 1] * zoom)
                }
                index += 2
            }
        }

        val tabs = cachedLine.wsTabs
        if (tabs != null) {
            var index = 0
            while (index + 3 < tabs.size) {
                val x0 = lineLeft + tabs[index] * zoom
                val x1 = lineLeft + tabs[index + 2] * zoom
                if (max(x0, x1) >= gutterWidth && min(x0, x1) <= size.width) {
                    batch.addLine(x0, lineTopY + tabs[index + 1] * zoom, x1, lineTopY + tabs[index + 3] * zoom)
                }
                index += 4
            }
        }
        return
    }

    val lineText = cachedLine.text
    val textEnd = if (lineText.endsWith('\r')) lineText.length - 1 else lineText.length
    val trailingStart = if (renderWhitespace == RenderWhitespace.Trailing) {
        EditorWhitespace.trailingStart(lineText)
    } else 0

    val startColumn = if (renderWhitespace == RenderWhitespace.Trailing) trailingStart else 0
    val lineDocStart = if (renderWhitespace == RenderWhitespace.Selection) state.buffer.lineStart(lineIndex) else 0
    val fastMono = !state.settings.wordWrap && inlayMap == null && cachedLine.isFastMono

    if (fastMono) {
        val visibleStart = ((gutterWidth - lineLeft) / charWidth).toInt().coerceAtLeast(startColumn)
        val visibleEnd = (((size.width - lineLeft) / charWidth).toInt() + 1).coerceAtMost(textEnd)
        val midY = lineTopY + dotMidOffset

        var column = visibleStart
        while (column < visibleEnd) {
            val isSelected = renderWhitespace != RenderWhitespace.Selection || (lineDocStart + column) in lo until hi
            if (lineText[column] == ' ' && isSelected) {
                batch.addDot(lineLeft + (column + 0.5f) * charWidth, midY)
            }
            column++
        }
        return
    }

    var column = startColumn
    while (column < textEnd) {
        val ch = lineText[column]
        val shouldRender = (ch == ' ' || ch == '\t') && EditorWhitespace.shouldRenderAt(
            mode = renderWhitespace,
            column = column,
            trailingStartCol = trailingStart,
            lineStartOffset = lineDocStart,
            selStart = lo,
            selEnd = hi,
        )

        if (shouldRender) {
            val displayColumn = if (inlayMap == null) column else cachedLine.documentToDisplay(column)
            val visualLine = cachedLine.visualLineOf(displayColumn)
            val x0 = lineLeft + cachedLine.horizontalPosition(displayColumn, metrics.charWidth) * zoom
            val nextDisplayColumn = if (column + 1 < textEnd) {
                if (inlayMap == null) column + 1 else cachedLine.documentToDisplay(column + 1)
            } else {
                displayColumn
            }
            val x1 = if (column + 1 < textEnd && cachedLine.visualLineOf(nextDisplayColumn) == visualLine) {
                lineLeft + cachedLine.horizontalPosition(nextDisplayColumn, metrics.charWidth) * zoom
            } else {
                x0 + charWidth
            }
            val leftX = min(x0, x1)
            val rightX = max(x0, x1)

            if (rightX >= gutterWidth && leftX <= size.width) {
                val midY = lineTopY + visualLine * lineHeight + dotMidOffset
                if (ch == ' ') {
                    batch.addDot((leftX + rightX) * 0.5f, midY)
                } else {
                    val pad = min(charWidth * 0.25f, (rightX - leftX) * 0.2f)
                    val arrowStartX = leftX + pad
                    val arrowEndX = (rightX - pad).coerceAtLeast(arrowStartX + charWidth * 0.2f)
                    val tip = min(charWidth * 0.22f, lineHeight * 0.16f)
                    batch.addLine(arrowStartX, midY, arrowEndX, midY)
                    batch.addLine(arrowEndX - tip, midY - tip, arrowEndX, midY)
                    batch.addLine(arrowEndX - tip, midY + tip, arrowEndX, midY)
                }
            }
        }
        column++
    }
}

private fun cacheLineWhitespace(
    state: EditorState,
    metrics: EditorMetrics,
    cachedLine: CachedLine,
) {
    val inlayMap = cachedLine.inlayMap
    val lineText = cachedLine.text
    val textEnd = if (lineText.endsWith('\r')) lineText.length - 1 else lineText.length
    val fastMono = !state.settings.wordWrap && inlayMap == null && cachedLine.isFastMono
    val midOffsetY = metrics.lineHeight * 0.5f

    var dotTmp: FloatArray? = null
    var dotCount = 0
    var tabTmp: FloatArray? = null
    var tabCount = 0

    var column = 0
    while (column < textEnd) {
        val ch = lineText[column]
        if (ch == ' ' || ch == '\t') {
            if (fastMono) {
                var buffer = dotTmp ?: FloatArray(16).also { dotTmp = it }
                if (dotCount + 2 > buffer.size) {
                    buffer = buffer.copyOf(buffer.size * 2)
                    dotTmp = buffer
                }
                buffer[dotCount++] = (column + 0.5f) * metrics.charWidth
                buffer[dotCount++] = midOffsetY
            } else {
                val displayColumn = if (inlayMap == null) column else cachedLine.documentToDisplay(column)
                val visualLine = cachedLine.visualLineOf(displayColumn)
                val x0 = cachedLine.horizontalPosition(displayColumn, metrics.charWidth)
                val nextDisplayColumn = if (column + 1 < textEnd) {
                    if (inlayMap == null) column + 1 else cachedLine.documentToDisplay(column + 1)
                } else {
                    displayColumn
                }
                val x1 = if (column + 1 < textEnd && cachedLine.visualLineOf(nextDisplayColumn) == visualLine) {
                    cachedLine.horizontalPosition(nextDisplayColumn, metrics.charWidth)
                } else {
                    x0 + metrics.charWidth
                }
                val leftX = min(x0, x1)
                val rightX = max(x0, x1)
                val centerY = visualLine * metrics.lineHeight + midOffsetY

                if (ch == ' ') {
                    var buffer = dotTmp ?: FloatArray(16).also { dotTmp = it }
                    if (dotCount + 2 > buffer.size) {
                        buffer = buffer.copyOf(buffer.size * 2)
                        dotTmp = buffer
                    }
                    buffer[dotCount++] = (leftX + rightX) * 0.5f
                    buffer[dotCount++] = centerY
                } else {
                    var buffer = tabTmp ?: FloatArray(24).also { tabTmp = it }
                    if (tabCount + 12 > buffer.size) {
                        buffer = buffer.copyOf(buffer.size * 2)
                        tabTmp = buffer
                    }
                    val pad = min(metrics.charWidth * 0.25f, (rightX - leftX) * 0.2f)
                    val arrowStartX = leftX + pad
                    val arrowEndX = (rightX - pad).coerceAtLeast(arrowStartX + metrics.charWidth * 0.2f)
                    val tip = min(metrics.charWidth * 0.22f, metrics.lineHeight * 0.16f)
                    buffer[tabCount++] = arrowStartX
                    buffer[tabCount++] = centerY
                    buffer[tabCount++] = arrowEndX
                    buffer[tabCount++] = centerY
                    buffer[tabCount++] = arrowEndX - tip
                    buffer[tabCount++] = centerY - tip
                    buffer[tabCount++] = arrowEndX
                    buffer[tabCount++] = centerY
                    buffer[tabCount++] = arrowEndX - tip
                    buffer[tabCount++] = centerY + tip
                    buffer[tabCount++] = arrowEndX
                    buffer[tabCount++] = centerY
                }
            }
        }
        column++
    }

    cachedLine.wsDots = dotTmp?.let { if (dotCount == it.size) it else it.copyOf(dotCount) }
    cachedLine.wsTabs = tabTmp?.let { if (tabCount == it.size) it else it.copyOf(tabCount) }
    cachedLine.wsReady = true
}
