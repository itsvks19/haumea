package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.computeThumbGeometry
import com.itsvks.haumea.editor.internal.contentHeightPx
import com.itsvks.haumea.editor.internal.contentWidthPx
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.style.EditorColors

internal fun DrawScope.drawEditorScrollbars(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    scrollbarAlpha: Float,
    zoom: Float,
    scrollY: Float,
    scrollX: Float,
    visibleGutterRight: Float,
    drawVerticalScrollbar: Boolean = true,
    draggingScrollbar: Boolean,
    draggingHorizontalScrollbar: Boolean = false,
    horizontalRightReservePx: Float = 0f,
) {
    val lineHeight = metrics.lineHeight * zoom
    val charWidth = metrics.charWidth * zoom
    val contentHeight = state.contentHeightPx(lineHeight, size.height)
    val verticalGeometry = computeThumbGeometry(size.height, contentHeight, scrollY, metrics.scrollbarMinThumbPx)
    val diagnostics = state.allDiagnostics()
    val searchMatches = state.searchState.matches
    val activeSearch = state.searchState.activeMatch
    val vcsHunks = state.vcsHunks
    val hasTicks = diagnostics.isNotEmpty() || searchMatches.isNotEmpty() || vcsHunks.isNotEmpty()

    if (drawVerticalScrollbar && (verticalGeometry != null || hasTicks)) {
        val trackLeft = size.width - metrics.scrollbarTrackWidth
        if (hasTicks || draggingScrollbar) {
            drawRect(colors.scrollbarTrack, Offset(trackLeft, 0f), Size(metrics.scrollbarTrackWidth, size.height))
        }
        val maxLine = (state.lineCount - 1).coerceAtLeast(0)
        val totalRows = state.visualIndex.total().coerceAtLeast(1).toFloat()

        // VCS change bars along the left strip of the track
        if (vcsHunks.isNotEmpty()) {
            val step = (vcsHunks.size / 300).coerceAtLeast(1)
            val barWidth = (metrics.scrollbarTrackWidth * 0.28f).coerceIn(2f, 4f)
            var index = 0
            while (index < vcsHunks.size) {
                val hunk = vcsHunks[index]
                val startLine = hunk.startLine.coerceIn(0, maxLine)
                val topRatio = state.visualIndex.prefixSum(startLine) / totalRows
                val color = when (hunk.kind) {
                    ChangeKind.Added -> colors.diffGutterAdded
                    ChangeKind.Modified -> colors.diffGutterModified
                    ChangeKind.Deleted -> colors.diffGutterRemoved
                }
                val tickHeight = if (hunk.kind == ChangeKind.Deleted) {
                    3f
                } else {
                    val endLine = hunk.endLine.coerceIn(startLine + 1, maxLine + 1)
                    val endRatio = if (endLine <= maxLine) {
                        state.visualIndex.prefixSum(endLine) / totalRows
                    } else 1f
                    ((endRatio - topRatio) * size.height).coerceAtLeast(3f)
                }
                val tickY = (topRatio * size.height).coerceIn(0f, (size.height - tickHeight).coerceAtLeast(0f))
                drawRect(color.copy(alpha = 0.9f), Offset(trackLeft, tickY), Size(barWidth, tickHeight))
                index += step
            }
        }

        // caret position marker
        if (!state.isLineHidden(state.cursorLine)) {
            val caretRatio = state.visualIndex.prefixSum(state.cursorLine.coerceIn(0, maxLine)) / totalRows
            val caretY = (caretRatio * size.height).coerceIn(0f, (size.height - 2f).coerceAtLeast(0f))
            drawRect(
                color = colors.cursor.copy(alpha = 0.45f),
                topLeft = Offset(trackLeft + 1f, caretY),
                size = Size(metrics.scrollbarTrackWidth - 2f, 2f),
            )
        }

        // search match ticks
        if (searchMatches.isNotEmpty()) {
            val step = (searchMatches.size / 300).coerceAtLeast(1)
            val tickColor = colors.searchMatchBg.copy(alpha = 0.9f)
            var index = 0
            while (index < searchMatches.size) {
                val match = searchMatches[index]
                val ratio = state.visualIndex.prefixSum(match.range.startLine.coerceIn(0, maxLine)) / totalRows
                val tickY = (ratio * size.height).coerceIn(0f, (size.height - 3f).coerceAtLeast(0f))
                drawRect(tickColor, Offset(trackLeft + 2f, tickY), Size(metrics.scrollbarTrackWidth - 4f, 3f))
                index += step
            }
            if (activeSearch != null) {
                val ratio = state.visualIndex.prefixSum(activeSearch.range.startLine.coerceIn(0, maxLine)) / totalRows
                val tickY = (ratio * size.height).coerceIn(0f, (size.height - 4f).coerceAtLeast(0f))
                drawRect(
                    color = colors.searchActiveMatchBorder,
                    topLeft = Offset(trackLeft, tickY),
                    size = Size(metrics.scrollbarTrackWidth, 4f),
                )
            }
        }

        // diagnostic ticks
        if (diagnostics.isNotEmpty()) {
            val step = (diagnostics.size / 200).coerceAtLeast(1)
            var index = 0
            while (index < diagnostics.size) {
                (val range, val severity) = diagnostics[index]

                val color = when (severity) {
                    DiagnosticSeverity.Warning -> colors.diagnosticWarning
                    DiagnosticSeverity.Information -> colors.diagnosticInfo
                    DiagnosticSeverity.Hint -> colors.diagnosticHint
                    DiagnosticSeverity.Error -> {
                        index += step
                        continue
                    }
                }
                val ratio = state.visualIndex.prefixSum(range.startLine.coerceIn(0, maxLine)) / totalRows
                val tickY = (ratio * size.height).coerceIn(0f, (size.height - 3f).coerceAtLeast(0f))
                drawRect(color, Offset(trackLeft + 1f, tickY), Size(metrics.scrollbarTrackWidth - 2f, 3f))
                index += step
            }

            var drawnErrors = 0
            for ((val range, val severity) in diagnostics) {
                if (severity == DiagnosticSeverity.Error) {
                    val ratio = state.visualIndex.prefixSum(range.startLine.coerceIn(0, maxLine)) / totalRows
                    val tickY = (ratio * size.height).coerceIn(0f, (size.height - 3f).coerceAtLeast(0f))
                    drawRect(
                        color = colors.diagnosticError,
                        topLeft = Offset(trackLeft + 1f, tickY),
                        size = Size(metrics.scrollbarTrackWidth - 2f, 3f),
                    )
                    if (++drawnErrors >= 200) break
                }
            }
        }

        if (verticalGeometry != null && scrollbarAlpha > 0.01f) {
            val [thumbTop, thumbHeight] = verticalGeometry
            val thumbWidth = if (draggingScrollbar) metrics.scrollbarThumbActiveWidth else metrics.scrollbarThumbWidth
            val thumbColor = (if (draggingScrollbar) colors.scrollbarThumbActive else colors.scrollbarThumb)
                .let { it.copy(alpha = it.alpha * scrollbarAlpha) }
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(size.width - thumbWidth - 2f, thumbTop),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = metrics.scrollbarRadius,
            )
        }
    }

    if (!state.settings.wordWrap && scrollbarAlpha > 0.01f) {
        val codeWidth = (size.width - visibleGutterRight - horizontalRightReservePx).coerceAtLeast(1f)
        val contentWidth = state.contentWidthPx(charWidth)
        val horizontalGeometry = computeThumbGeometry(codeWidth, contentWidth, scrollX, metrics.scrollbarMinThumbPx)
        if (horizontalGeometry != null) {
            val [thumbLeft, thumbWidth] = horizontalGeometry
            val thumbHeight = if (draggingHorizontalScrollbar) {
                metrics.scrollbarThumbActiveWidth
            } else {
                metrics.scrollbarThumbWidth
            }
            val thumbColor = (if (draggingHorizontalScrollbar) colors.scrollbarThumbActive else colors.scrollbarThumb)
                .let { it.copy(alpha = it.alpha * scrollbarAlpha) }
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(visibleGutterRight + thumbLeft, size.height - thumbHeight - 2f),
                size = Size(thumbWidth, thumbHeight),
                cornerRadius = metrics.scrollbarRadius,
            )
        }
    }
}
