package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.text.Cursor

internal fun DrawScope.drawLineSelections(
    state: EditorState,
    color: Color,
    cachedLine: CachedLine,
    lineIndex: Int,
    lineLength: Int,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    charWidth: Float,
    zoom: Float,
    selectionStart: Int,
    selectionEnd: Int,
    hasExtraCursors: Boolean,
    extraCursors: List<Cursor>,
    selectionCornerRadius: CornerRadius,
) {
    val unscaledCharWidth = if (zoom > 0f) charWidth / zoom else charWidth

    if (selectionStart != selectionEnd && lineIndex in state.loLine..state.hiLine) {
        val docStart = if (lineIndex == state.loLine) (selectionStart - state.loStart).coerceIn(0, lineLength) else 0
        val docEnd = if (lineIndex == state.hiLine) {
            (selectionEnd - state.hiStart).coerceIn(0, lineLength)
        } else lineLength

        val displayStart = cachedLine.documentToDisplay(docStart, biasRight = true)
        val displayEnd = cachedLine.documentToDisplay(docEnd, biasRight = false)

        if (displayStart < displayEnd) {
            cachedLine.forEachSegment(displayStart, displayEnd, unscaledCharWidth) { visualLine, left, right ->
                val trailingWidth = if (lineIndex < state.hiLine && visualLine == cachedLine.visualLines - 1) {
                    charWidth
                } else 0f

                drawRoundRect(
                    color = color,
                    topLeft = Offset(lineLeft + left * zoom, lineTopY + visualLine * lineHeight),
                    size = Size((right - left) * zoom + trailingWidth, lineHeight),
                    cornerRadius = selectionCornerRadius,
                )
            }
        } else if (lineIndex < state.hiLine) {
            val lastVisualLine = (cachedLine.visualLines - 1).coerceAtLeast(0)

            drawRoundRect(
                color = color,
                topLeft = Offset(
                    lineLeft + cachedLine.lineRight(lastVisualLine, unscaledCharWidth) * zoom,
                    lineTopY + lastVisualLine * lineHeight
                ),
                size = Size(charWidth, lineHeight),
                cornerRadius = selectionCornerRadius,
            )
        }
    }

    if (hasExtraCursors) {
        val lineStartOffset = state.buffer.lineStart(lineIndex)
        val lineEndOffset = lineStartOffset + lineLength

        for (cursor in extraCursors) {
            if (!cursor.hasSelection) continue
            if (cursor.end < lineStartOffset || cursor.start > lineEndOffset) continue

            val docStart = (cursor.start - lineStartOffset).coerceIn(0, lineLength)
            val docEnd = (cursor.end - lineStartOffset).coerceIn(0, lineLength)
            val displayStart = cachedLine.documentToDisplay(docStart, biasRight = true)
            val displayEnd = cachedLine.documentToDisplay(docEnd, biasRight = false)
            val endsAfterLine = cursor.end > lineEndOffset

            if (displayStart < displayEnd) {
                cachedLine.forEachSegment(displayStart, displayEnd, unscaledCharWidth) { visualLine, left, right ->
                    val trailingWidth = if (endsAfterLine && visualLine == cachedLine.visualLines - 1) charWidth else 0f

                    drawRoundRect(
                        color = color,
                        topLeft = Offset(lineLeft + left * zoom, lineTopY + visualLine * lineHeight),
                        size = Size((right - left) * zoom + trailingWidth, lineHeight),
                        cornerRadius = selectionCornerRadius,
                    )
                }
            } else if (endsAfterLine) {
                val lastVisualLine = (cachedLine.visualLines - 1).coerceAtLeast(0)

                drawRoundRect(
                    color = color,
                    topLeft = Offset(
                        lineLeft + cachedLine.lineRight(lastVisualLine, unscaledCharWidth) * zoom,
                        lineTopY + lastVisualLine * lineHeight
                    ),
                    size = Size(charWidth, lineHeight),
                    cornerRadius = selectionCornerRadius,
                )
            }
        }
    }
}

internal fun DrawScope.drawSelectionHandle(
    tipX: Float,
    lineTopY: Float,
    lineHeight: Float,
    radius: Float,
    stemWidth: Float,
    isStart: Boolean,
    color: Color,
) {
    val lineBottomY = lineTopY + lineHeight

    drawRect(
        color = color,
        topLeft = Offset(tipX - stemWidth * 0.5f, lineTopY),
        size = Size(stemWidth, lineHeight + 1f),
    )

    //teardrop
    val cx = if (isStart) tipX - radius else tipX + radius
    val cy = lineBottomY + radius
    drawCircle(
        color = color,
        radius = radius,
        center = Offset(cx, cy)
    )

    val cornerLeft = if (isStart) cx else tipX
    drawRect(
        color = color,
        topLeft = Offset(cornerLeft, lineBottomY),
        size = Size(radius, radius),
    )
}

internal fun DrawScope.drawEditorSelectionHandles(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    zoom: Float,
    visibleGutterRight: Float,
) {
    val lo = state.selStart
    val hi = state.selEnd
    if (lo == hi || zoom != 1f) return

    val startPos = state.screenPositionForDocumentOffset(lo)
    val endPos = state.screenPositionForDocumentOffset(hi)
    val lineHeight = metrics.lineHeight
    val handleRadius = metrics.handleRadius

    if (startPos != null &&
        startPos.x >= visibleGutterRight &&
        startPos.y + lineHeight + handleRadius * 2 >= 0f &&
        startPos.y <= size.height
    ) {
        drawSelectionHandle(
            tipX = startPos.x,
            lineTopY = startPos.y,
            lineHeight = lineHeight,
            radius = handleRadius,
            stemWidth = metrics.handleStemWidth,
            isStart = true,
            color = colors.selectionHandle,
        )
    }

    if (endPos != null &&
        endPos.x >= visibleGutterRight &&
        endPos.y + lineHeight + handleRadius * 2 >= 0f &&
        endPos.y <= size.height
    ) {
        drawSelectionHandle(
            tipX = endPos.x,
            lineTopY = endPos.y,
            lineHeight = lineHeight,
            radius = handleRadius,
            stemWidth = metrics.handleStemWidth,
            isStart = false,
            color = colors.selectionHandle,
        )
    }
}
