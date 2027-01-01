package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextMeasurer
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.input.HitTester
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.gutter.GutterIcon
import kotlin.math.min

internal fun DrawScope.drawEditorStickyLines(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    measurer: TextMeasurer,
    hitTester: HitTester,
    stickyClipTop: StickyClipTop,
    zoom: Float,
    scrollY: Float,
    scrollX: Float,
    gutterOffsetX: Float,
    visibleGutterRight: Float,
) {
    if (!state.settings.stickyLines) {
        stickyClipTop.update(0f)
        return
    }

    val lineHeight = metrics.lineHeight * zoom
    val stickyCount = hitTester.resolveStickyStack(scrollY, lineHeight, caches.stickyDrawLines, caches.stickyDrawYs)
    if (stickyCount == 0) {
        stickyClipTop.update(0f)
        return
    }

    val iconColumnWidth = metrics.iconColumnWidth * zoom
    val numberColumnWidth = metrics.numberColumnWidth * zoom
    val foldColumnWidth = metrics.foldColumnWidth * zoom
    val diffBarWidth = metrics.diffBarWidth * zoom
    val gutterWidth = metrics.gutterWidth * zoom
    val textStartX = metrics.textStartX * zoom
    val iconStartX = gutterOffsetX + numberColumnWidth
    val foldStartX = iconStartX + iconColumnWidth
    val lineLeft = textStartX - scrollX
    val swatchCornerRadius = CornerRadius(2f * zoom * density, 2f * zoom * density)

    val chevronStroke = if (zoom == 1f) {
        metrics.chevronStroke
    } else {
        Stroke(
            width = (metrics.chevronStroke.width * zoom).coerceIn(metrics.chevronMinWidth, metrics.chevronMaxWidth),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    // draw bottom-to-top so upper headers paint cleanly over sliding-up lower ones
    for (index in stickyCount - 1 downTo 0) {
        val stickyLine = caches.stickyDrawLines[index]
        val stickyY = caches.stickyDrawYs[index]

        if (state.cachedLine(stickyLine) == null) {
            state.prefetch(stickyLine, stickyLine, measurer, metrics.style, anchorLine = stickyLine)
        }
        val cachedLine = state.cachedLine(stickyLine)

        drawRect(
            color = colors.background,
            topLeft = Offset(0f, stickyY),
            size = Size(size.width, lineHeight)
        )

        if (cachedLine != null) {
            clipRect(left = visibleGutterRight, top = stickyY, right = size.width, bottom = stickyY + lineHeight) {
                val stickyDepth = if (metrics.rainbowArgbs.isNotEmpty()) state.bracketDepthBefore(stickyLine) else -1

                drawCachedLineText(
                    cachedLine = cachedLine,
                    left = lineLeft,
                    top = stickyY,
                    metrics = metrics,
                    zoom = zoom,
                    clipLeft = visibleGutterRight,
                    clipRight = size.width,
                    startBracketDepth = stickyDepth,
                )

                val inlayMap = cachedLine.inlayMap
                if (inlayMap != null && inlayMap.colorSwatches.isNotEmpty()) {
                    drawDocumentColorSwatches(
                        cachedLine = cachedLine,
                        swatches = inlayMap.colorSwatches,
                        lineLeft = lineLeft,
                        lineTopY = stickyY,
                        lineHeight = lineHeight,
                        borderColor = colors.text.copy(alpha = 0.28f),
                        borderStroke = caches.bracketStroke,
                        cornerRadius = swatchCornerRadius,
                        zoom = zoom,
                    )
                }
            }
        }

        if (visibleGutterRight > 0f) {
            drawRect(
                color = colors.gutterBackground,
                topLeft = Offset(0f, stickyY),
                size = Size(visibleGutterRight, lineHeight)
            )

            drawLine(
                color = colors.gutterDivider,
                start = Offset(visibleGutterRight, stickyY),
                end = Offset(visibleGutterRight, stickyY + lineHeight),
                strokeWidth = metrics.dividerWidth,
            )

            var breakpointIcon: GutterIcon.Breakpoint? = null
            var otherIcon: GutterIcon? = null
            var hasManualDiffMarker = false

            for (marker in state.gutterMarkersOnLine(stickyLine)) {
                when (val icon = marker.icon) {
                    is GutterIcon.Added, is GutterIcon.Modified, is GutterIcon.Deleted -> {
                        hasManualDiffMarker = true
                        val barColor = when (icon) {
                            is GutterIcon.Added -> icon.color
                            is GutterIcon.Modified -> icon.color
                            is GutterIcon.Deleted -> icon.color
                        }

                        val barX = gutterOffsetX + gutterWidth - diffBarWidth - metrics.dividerWidth * 0.5f
                        if (icon is GutterIcon.Deleted) {
                            drawDeletedGutterTick(
                                color = barColor,
                                barX = barX,
                                barWidth = diffBarWidth,
                                lineTopY = stickyY,
                                lineHeight = lineHeight,
                                isFirstLine = stickyLine == 0,
                            )
                        } else {
                            drawRect(barColor, Offset(barX, stickyY), Size(diffBarWidth, lineHeight))
                        }
                    }

                    is GutterIcon.Breakpoint -> if (breakpointIcon == null) breakpointIcon = icon
                    else -> if (otherIcon == null) otherIcon = icon
                }
            }

            if (!hasManualDiffMarker) {
                val vcsHunk = state.vcsHunkOnLine(stickyLine)
                if (vcsHunk != null) {
                    val barX = gutterOffsetX + gutterWidth - diffBarWidth - metrics.dividerWidth * 0.5f
                    when (vcsHunk.kind) {
                        ChangeKind.Added -> {
                            drawRect(
                                color = colors.diffGutterAdded,
                                topLeft = Offset(barX, stickyY),
                                size = Size(diffBarWidth, lineHeight)
                            )
                        }

                        ChangeKind.Modified -> {
                            drawRect(
                                color = colors.diffGutterModified,
                                topLeft = Offset(barX, stickyY),
                                size = Size(diffBarWidth, lineHeight)
                            )
                        }

                        ChangeKind.Deleted -> {
                            drawDeletedGutterTick(
                                color = colors.diffGutterRemoved,
                                barX = barX,
                                barWidth = diffBarWidth,
                                lineTopY = stickyY,
                                lineHeight = lineHeight,
                                isFirstLine = stickyLine == 0,
                            )
                        }
                    }
                }
            }

            if (breakpointIcon != null) {
                val slotWidth = if (numberColumnWidth > 0f) numberColumnWidth else lineHeight
                val iconSize = min(lineHeight * 0.56f, slotWidth * 0.58f)
                val radius = iconSize * 0.45f
                val rightEdge = gutterOffsetX + slotWidth - metrics.gutterNumRightGapPx * zoom

                drawGutterIcon(
                    icon = breakpointIcon,
                    center = Offset(
                        (rightEdge - radius).coerceAtLeast(gutterOffsetX + radius),
                        stickyY + lineHeight * 0.5f,
                    ),
                    iconSize = iconSize,
                    caches = caches,
                )
            } else if (metrics.showLineNumbers) {
                metrics.gutterNumberPaint.textSize = metrics.baseFontPx * zoom
                metrics.gutterNumberPaint.color = if (stickyLine == state.cursorLine) {
                    metrics.gutterTextArgb
                } else {
                    metrics.gutterMutedArgb
                }
                val fontMetrics = if (zoom == 1f) metrics.gutterNumberFm else metrics.gutterNumberPaint.fontMetrics
                val baseline = (lineHeight - (fontMetrics.bottom - fontMetrics.top)) * 0.5f - fontMetrics.top
                val numberX = gutterOffsetX + numberColumnWidth - metrics.gutterNumRightGapPx * zoom

                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText(
                        formatGutterLineNumber(state, caches, stickyLine),
                        numberX,
                        stickyY + baseline,
                        metrics.gutterNumberPaint,
                    )
                }
            }

            if (otherIcon != null && iconColumnWidth > 0f) {
                drawGutterIcon(
                    icon = otherIcon,
                    center = Offset(iconStartX + iconColumnWidth * 0.5f, stickyY + lineHeight * 0.5f),
                    iconSize = min(lineHeight * 0.58f, iconColumnWidth * 0.68f),
                    caches = caches,
                )
            }

            if (metrics.hasFolds && state.foldRangeAt(stickyLine) != null) {
                val centerX = foldStartX + foldColumnWidth * 0.5f
                val centerY = stickyY + lineHeight * 0.5f
                val radius = min(lineHeight * 0.17f, foldColumnWidth * 0.26f)

                caches.reusablePath.reset()
                caches.reusablePath.moveTo(centerX - radius, centerY - radius * 0.5f)
                caches.reusablePath.lineTo(centerX, centerY + radius * 0.7f)
                caches.reusablePath.lineTo(centerX + radius, centerY - radius * 0.5f)
                drawPath(caches.reusablePath, colors.foldChevron, style = chevronStroke)
            }
        }
    }

    val stickyBottom = caches.stickyDrawYs[stickyCount - 1] + lineHeight
    drawLine(
        color = colors.gutterDivider,
        start = Offset(0f, stickyBottom),
        end = Offset(size.width, stickyBottom),
        strokeWidth = metrics.dividerWidth,
    )
    stickyClipTop.update(stickyBottom.coerceAtLeast(0f))
}
