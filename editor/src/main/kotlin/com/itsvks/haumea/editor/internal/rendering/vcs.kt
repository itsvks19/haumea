package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withTranslation
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.style.EditorColors

internal fun DrawScope.drawInlineVcsHunk(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    line: Int,
    visibleGutterRight: Float,
    lineLeft: Float,
    lineHeight: Float,
    rowY: Float,
    zoom: Float,
) {
    val hunk = state.expandedVcsHunkByAnchor.get(line) ?: return
    val previewLines = state.expandedVcsLinesByAnchor.get(line) ?: return

    val blockWidth = (size.width - visibleGutterRight).coerceAtLeast(0f)
    val totalHeight = (1 + previewLines.size) * lineHeight

    // header strip (1 row) with hunk label and revert / collapse action
    drawRect(
        color = colors.diffHunkHeaderBg,
        topLeft = Offset(visibleGutterRight, rowY),
        size = Size(blockWidth, lineHeight)
    )

    drawRect(
        color = colors.diffGutterRemoved.copy(alpha = 0.7f),
        topLeft = Offset(visibleGutterRight, rowY),
        size = Size(3f * zoom, totalHeight),
    )

    drawLine(
        color = colors.gutterDivider,
        start = Offset(visibleGutterRight, rowY + lineHeight),
        end = Offset(size.width, rowY + lineHeight),
        strokeWidth = metrics.dividerWidth,
    )

    val label = if (hunk.kind == ChangeKind.Added) {
        "Added ${hunk.lineCount} ${if (hunk.lineCount == 1) "line" else "lines"}"
    } else {
        "− ${hunk.kind.name} (${hunk.baselineLineCount} baseline ${if (hunk.baselineLineCount == 1) "line" else "lines"})"
    }
    val headerLayout = caches.lensLayoutFor(label)
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.withTranslation(
            x = visibleGutterRight + 10f * zoom,
            y = rowY + (lineHeight - headerLayout.size.height * zoom) * 0.5f
        ) {
            if (zoom != 1f) scale(zoom, zoom)
            headerLayout.multiParagraph.paint(it)
        }
    }

    val padRight = 10f * zoom
    val gap = 10f * zoom
    val collapseLayout = caches.lensLayoutFor("Collapse")
    val collapseWidth = collapseLayout.size.width * zoom
    val collapseX = size.width - padRight - collapseWidth
    drawIntoCanvas {
        val canvas = it.nativeCanvas
        canvas.withTranslation(
            x = collapseX,
            y = rowY + (lineHeight - collapseLayout.size.height * zoom) * 0.5f
        ) {
            if (zoom != 1f) scale(zoom, zoom)
            collapseLayout.multiParagraph.paint(it)
        }
    }

    if (!state.readOnly) {
        val revertLayout = caches.lensLayoutFor("Revert")
        val revertW = revertLayout.size.width * zoom
        val revertX = collapseX - gap - revertW
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            canvas.withTranslation(
                x = revertX,
                y = rowY + (lineHeight - revertLayout.size.height * zoom) * 0.5f
            ) {
                if (zoom != 1f) scale(zoom, zoom)
                revertLayout.multiParagraph.paint(c)
            }
        }
    }

    // deleted / baseline preview lines right beneath the header
    if (previewLines.isNotEmpty()) {
        val bodyY = rowY + lineHeight
        drawRect(
            color = colors.diffRemovedBg,
            topLeft = Offset(visibleGutterRight, bodyY),
            size = Size(blockWidth, previewLines.size * lineHeight)
        )

        val paint = metrics.gutterNumberPaint
        val oldAlign = paint.textAlign
        val oldSize = paint.textSize
        val oldColor = paint.color
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = metrics.baseFontPx * zoom

        val fm = paint.fontMetrics
        val baselineOff = (lineHeight - (fm.bottom - fm.top)) * 0.5f - fm.top
        val textArgb = colors.text.toArgb()
        paint.color = textArgb
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            for (idx in previewLines.indices) {
                val py = bodyY + idx * lineHeight + baselineOff
                canvas.drawText(previewLines[idx], lineLeft, py, paint)
            }
        }
        paint.textAlign = oldAlign
        paint.textSize = oldSize
        paint.color = oldColor

        drawLine(
            color = colors.diffGutterRemoved.copy(alpha = 0.45f),
            start = Offset(visibleGutterRight, rowY + totalHeight),
            end = Offset(size.width, rowY + totalHeight),
            strokeWidth = metrics.dividerWidth,
        )
    }
}
