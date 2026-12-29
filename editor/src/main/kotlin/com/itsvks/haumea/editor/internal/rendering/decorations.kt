package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withTranslation
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.style.ColorSwatchSpan
import kotlin.math.max
import kotlin.math.min

internal fun DrawScope.drawSquiggle(
    path: Path,
    startX: Float,
    endX: Float,
    baseY: Float,
    amplitude: Float,
    step: Float,
    color: Color,
    stroke: Stroke,
) {
    if (endX <= startX) return

    path.reset()
    path.moveTo(startX, baseY)

    var x = startX
    var up = true
    while (x + step < endX) {
        x += step
        path.lineTo(x, if (up) baseY - amplitude else baseY + amplitude)
        up = !up
    }

    path.lineTo(endX, baseY)
    drawPath(path, color, style = stroke)
}

internal fun DrawScope.drawDottedLine(
    startX: Float,
    endX: Float,
    baseY: Float,
    color: Color,
    step: Float,
    dotRadius: Float = 1.4f,
) {
    var x = startX
    while (x < endX) {
        drawCircle(color, radius = dotRadius, center = Offset(x, baseY))
        x += step * 1.4f
    }
}

internal fun DrawScope.drawDocumentColorSwatches(
    cachedLine: CachedLine,
    swatches: List<ColorSwatchSpan>,
    lineLeft: Float,
    lineTopY: Float,
    lineHeight: Float,
    borderColor: Color,
    borderStroke: Stroke,
    cornerRadius: CornerRadius,
    zoom: Float = 1f,
    checkerLight: Color = Color(0xFFD0D0D0),
    checkerDark: Color = Color(0xFF707070),
) {
    val layout = cachedLine.layout ?: return
    val maxOffset = layout.layoutInput.text.length

    for (swatch in swatches) {
        if (swatch.displayStart !in 0 until maxOffset) continue

        val displayEnd = swatch.displayEnd.coerceIn(swatch.displayStart + 1, maxOffset)
        val line = layout.getLineForOffset(swatch.displayStart)
        val left = layout.getHorizontalPosition(swatch.displayStart, usePrimaryDirection = true)
        val right = if (displayEnd < maxOffset && layout.getLineForOffset(displayEnd) == line) {
            layout.getHorizontalPosition(displayEnd, usePrimaryDirection = true)
        } else {
            layout.getLineRight(line)
        }

        val lo = min(left, right)
        val hi = max(left, right)

        val slotLeft = lineLeft + lo * zoom
        val slotWidth = (hi - lo) * zoom
        if (slotWidth <= 1f) continue

        val swatchSize = min(lineHeight * 0.58f, slotWidth * 0.78f).coerceAtLeast(2f)
        val sx = slotLeft + (slotWidth - swatchSize) * 0.2f
        val sy = lineTopY + line * lineHeight + (lineHeight - swatchSize) * 0.5f

        val color = swatch.documentColor.color
        val topLeft = Offset(sx, sy)
        val rectSize = Size(swatchSize, swatchSize)

        // 2x2 checkerboard behind translucent colors for alpha
        if (color.alpha < 0.99f) {
            val half = swatchSize * 0.5f
            val halfSize = Size(half, half)
            drawRect(checkerLight, Offset(sx, sy), halfSize)
            drawRect(checkerDark, Offset(sx + half, sy), halfSize)
            drawRect(checkerDark, Offset(sx, sy + half), halfSize)
            drawRect(checkerLight, Offset(sx + half, sy + half), halfSize)
        }

        drawRoundRect(color = color, topLeft = topLeft, size = rectSize, cornerRadius = cornerRadius)
        drawRoundRect(
            color = borderColor,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = cornerRadius,
            style = borderStroke,
        )
    }
}

internal fun DrawScope.drawLineCodeLens(
    state: EditorState,
    caches: DrawCaches,
    line: Int,
    lineLeft: Float,
    rowY: Float,
    lineHeight: Float,
    charWidth: Float,
    indentSpaces: Int,
    zoom: Float
) {
    val lenses = state.codeLensesOnLine(line)
    var lensX = lineLeft + indentSpaces * charWidth

    for (lens in lenses) {
        val layout = caches.lensLayoutFor(lens.title)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.withTranslation(
                x = lensX,
                y = rowY + (lineHeight - layout.size.height * zoom) * 0.62f
            ) {
                if (zoom != 1f) scale(zoom, zoom)
                layout.multiParagraph.paint(it)
            }
        }
        lensX += layout.size.width * zoom + charWidth * 1.4f
    }
}
