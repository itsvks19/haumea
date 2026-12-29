package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.contentHeightPx
import com.itsvks.haumea.editor.settings.MinimapOptions
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.style.EditorColors
import kotlin.math.max

internal fun DrawScope.drawMinimapScrollbar(
    state: EditorState,
    colors: EditorColors,
    options: MinimapOptions,
    cache: MinimapCache,
    typeface: Typeface,
    widthPx: Float,
    maxRowPitchPx: Float,
    minThumbPx: Float,
    zoom: Float,
    scrollY: Float,
    lineHeight: Float,
    draggingScrollbar: Boolean,
) {
    val mapWidth = widthPx.coerceIn(16f, size.width * 0.4f)
    val trackLeft = size.width - mapWidth
    val totalLines = state.lineCount.coerceAtLeast(1)
    val drawLineHeight = lineHeight * zoom
    val scrollContentHeight = state.contentHeightPx(drawLineHeight, size.height)

    val layout = MinimapMath.computeTrackLayout(
        totalLines = totalLines,
        maxSampledLines = options.maxSampledLines,
        trackHeight = size.height,
        viewportHeight = size.height,
        scrollContentHeight = scrollContentHeight,
        scrollY = scrollY,
        maxRowPitchPx = maxRowPitchPx,
        minThumbPx = minThumbPx,
    )

    drawRect(
        color = colors.minimapBackground.copy(alpha = 0.86f),
        topLeft = Offset(trackLeft, 0f),
        size = Size(mapWidth, size.height),
    )

    drawLine(
        color = colors.minimapDivider,
        start = Offset(trackLeft, 0f),
        end = Offset(trackLeft, size.height),
        strokeWidth = 1f,
    )

    // miniature code texture
    val bitmap = cache.getOrRender(state, colors, options, typeface, mapWidth.toInt(), size.height.toInt(), layout)
    if (bitmap != null) {
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(bitmap, trackLeft, 0f, null)
        }
    }

    // VCS change bars along the left edge
    if (options.showVcsChanges && state.vcsHunks.isNotEmpty()) {
        val hunks = state.vcsHunks
        val step = (hunks.size / 300).coerceAtLeast(1)
        var index = 0
        while (index < hunks.size) {
            val hunk = hunks[index]
            val y0 = MinimapMath.lineToY(hunk.startLine, totalLines, layout.contentHeightPx)
            val color = when (hunk.kind) {
                ChangeKind.Added -> colors.diffGutterAdded
                ChangeKind.Modified -> colors.diffGutterModified
                ChangeKind.Deleted -> colors.diffGutterRemoved
            }
            val tickHeight = if (hunk.kind == ChangeKind.Deleted) {
                2.5f
            } else {
                val y1 = MinimapMath.lineToY(hunk.endLine, totalLines, layout.contentHeightPx)
                max(2.5f, y1 - y0)
            }
            drawRect(color.copy(alpha = 0.92f), Offset(trackLeft + 1f, y0), Size(2.5f, tickHeight))
            index += step
        }
    }

    // search match ticks
    if (options.showSearchMatches && state.searchState.matches.isNotEmpty()) {
        val matches = state.searchState.matches
        val active = state.searchState.activeMatch
        val step = (matches.size / 300).coerceAtLeast(1)

        var index = 0
        while (index < matches.size) {
            (val range, val startOffset, val endOffset) = matches[index]

            val y = MinimapMath.lineToY(range.startLine, totalLines, layout.contentHeightPx)

            val isActive = active != null &&
                    active.startOffset == startOffset &&
                    active.endOffset == endOffset

            val color = if (isActive) colors.searchActiveMatchBorder else colors.searchMatchBg
            drawRect(
                color = color.copy(alpha = 0.9f),
                topLeft = Offset(trackLeft + 4f, y),
                size = Size(mapWidth - 6f, if (isActive) 3f else 2f)
            )

            index += step
        }
    }

    // diagnostic ticks
    if (options.showDiagnostics) {
        val diagnostics = state.allDiagnostics()
        if (diagnostics.isNotEmpty()) {
            val step = (diagnostics.size / 200).coerceAtLeast(1)
            var index = 0
            while (index < diagnostics.size) {
                (val range, val severity) = diagnostics[index]

                val color: Color = when (severity) {
                    DiagnosticSeverity.Warning -> colors.diagnosticWarning
                    DiagnosticSeverity.Information -> colors.diagnosticInfo
                    DiagnosticSeverity.Hint -> colors.diagnosticHint
                    DiagnosticSeverity.Error -> {
                        index += step
                        continue
                    }
                }
                val y = MinimapMath.lineToY(range.startLine, totalLines, layout.contentHeightPx)
                drawRect(color.copy(alpha = 0.92f), Offset(size.width - 4f, y), Size(3.5f, 2.5f))
                index += step
            }

            var drawnErrors = 0
            for ((val range, val severity) in diagnostics) {
                if (severity == DiagnosticSeverity.Error) {
                    val y = MinimapMath.lineToY(range.startLine, totalLines, layout.contentHeightPx)
                    drawRect(
                        color = colors.diagnosticError,
                        topLeft = Offset(size.width - 4f, y),
                        size = Size(3.5f, 2.5f)
                    )
                    if (++drawnErrors >= 200) break
                }
            }
        }
    }

    // current caret line marker
    if (!state.isLineHidden(state.cursorLine)) {
        val caretY = MinimapMath.lineToY(state.cursorLine, totalLines, layout.contentHeightPx)
        drawRect(
            color = colors.cursor.copy(alpha = 0.65f),
            topLeft = Offset(trackLeft + 1f, caretY),
            size = Size(mapWidth - 2f, 1.5f)
        )
    }

    // viewport slider thumb
    val thumbBackground = if (draggingScrollbar) {
        colors.minimapViewportBg.copy(alpha = (colors.minimapViewportBg.alpha * 1.6f).coerceAtMost(0.55f))
    } else {
        colors.minimapViewportBg
    }
    drawRect(
        color = thumbBackground,
        topLeft = Offset(trackLeft, layout.sliderTop),
        size = Size(mapWidth, layout.sliderHeight),
    )

    if (options.showViewportBorder) {
        val borderColor = if (draggingScrollbar) colors.scrollbarThumbActive else colors.minimapViewportBorder
        drawRect(
            color = borderColor,
            topLeft = Offset(trackLeft + 0.5f, layout.sliderTop + 0.5f),
            size = Size((mapWidth - 1f).coerceAtLeast(1f), (layout.sliderHeight - 1f).coerceAtLeast(1f)),
            style = cache.borderStroke,
        )
    }
}
