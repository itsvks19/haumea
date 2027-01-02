package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.gutter.GutterIcon
import kotlin.math.min
import kotlin.math.roundToInt

internal fun DrawScope.drawGutterIcon(
    icon: GutterIcon,
    center: Offset,
    iconSize: Float,
    caches: DrawCaches
) {
    val path = caches.reusablePath
    val r = iconSize * 0.45f

    when (icon) {
        is GutterIcon.Breakpoint -> drawCircle(icon.color, radius = r, center = center)

        is GutterIcon.Error -> {
            drawCircle(icon.color, radius = r, center = center)

            val d = r * 0.45f
            val s = Stroke(width = (r * 0.35f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
            drawLine(
                color = Color.White,
                start = Offset(center.x - d, center.y - d),
                end = Offset(center.x + d, center.y + d),
                strokeWidth = s.width,
                cap = s.cap
            )
            drawLine(
                color = Color.White,
                start = Offset(center.x + d, center.y - d),
                end = Offset(center.x - d, center.y + d),
                strokeWidth = s.width,
                cap = s.cap
            )
        }

        is GutterIcon.Warning -> {
            path.reset()
            path.moveTo(center.x, center.y - r)
            path.lineTo(center.x + r, center.y + r * 0.85f)
            path.lineTo(center.x - r, center.y + r * 0.85f)
            path.close()
            drawPath(path, icon.color)
        }

        is GutterIcon.Info -> {
            drawCircle(icon.color, radius = r, center = center)
            drawCircle(Color.White, radius = r * 0.22f, center = Offset(center.x, center.y - r * 0.36f))
            drawLine(
                color = Color.White,
                start = Offset(center.x, center.y - r * 0.05f),
                end = Offset(center.x, center.y + r * 0.48f),
                strokeWidth = (r * 0.3f).coerceAtLeast(1.2f),
                cap = StrokeCap.Round
            )
        }

        is GutterIcon.Play -> {
            path.reset()
            path.moveTo(center.x - r * 0.55f, center.y - r * 0.85f)
            path.lineTo(center.x + r * 0.85f, center.y)
            path.lineTo(center.x - r * 0.55f, center.y + r * 0.85f)
            path.close()
            drawPath(path, icon.color)
        }

        is GutterIcon.Bookmark -> {
            path.reset()
            path.moveTo(center.x - r * 0.65f, center.y - r * 0.9f)
            path.lineTo(center.x + r * 0.65f, center.y - r * 0.9f)
            path.lineTo(center.x + r * 0.65f, center.y + r * 0.9f)
            path.lineTo(center.x, center.y + r * 0.35f)
            path.lineTo(center.x - r * 0.65f, center.y + r * 0.9f)
            path.close()
            drawPath(path, icon.color)
        }

        is GutterIcon.Lightbulb -> {
            val bulbR = r * 0.72f
            val bulbCenterY = center.y - r * 0.18f
            drawCircle(icon.color, radius = bulbR, center = Offset(center.x, bulbCenterY))

            val baseW = bulbR * 0.95f
            val strokeW = (r * 0.24f).coerceAtLeast(1.1f)
            drawLine(
                color = icon.color,
                start = Offset(center.x - baseW * 0.5f, center.y + r * 0.58f),
                end = Offset(center.x + baseW * 0.5f, center.y + r * 0.58f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = icon.color,
                start = Offset(center.x - baseW * 0.32f, center.y + r * 0.88f),
                end = Offset(center.x + baseW * 0.32f, center.y + r * 0.88f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }

        is GutterIcon.Vector -> {
            val dim = iconSize.roundToInt().coerceAtLeast(1)
            val bmp = caches.vectorBitmapFor(icon.imageVector, dim, this)

            drawImage(
                image = bmp,
                dstOffset = IntOffset((center.x - dim * 0.5f).roundToInt(), (center.y - dim * 0.5f).roundToInt()),
                dstSize = IntSize(dim, dim),
                colorFilter = icon.tint?.let { ColorFilter.tint(it) },
            )
        }

        is GutterIcon.Image -> {
            val dim = iconSize.roundToInt().coerceAtLeast(1)
            drawImage(
                image = icon.bitmap,
                dstOffset = IntOffset((center.x - dim * 0.5f).roundToInt(), (center.y - dim * 0.5f).roundToInt()),
                dstSize = IntSize(dim, dim),
                colorFilter = icon.tint?.let { ColorFilter.tint(it) },
            )
        }

        is GutterIcon.Painter -> {
            translate(left = center.x - iconSize * 0.5f, top = center.y - iconSize * 0.5f) {
                with(icon.painter) {
                    draw(
                        size = Size(iconSize, iconSize),
                        colorFilter = icon.tint?.let { ColorFilter.tint(it) },
                    )
                }
            }
        }

        is GutterIcon.Custom -> icon.drawer(this, center, iconSize)
        is GutterIcon.Added, is GutterIcon.Modified, is GutterIcon.Deleted -> Unit
    }
}

internal fun DrawScope.drawEditorGutter(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    zoom: Float,
    gutterOffsetX: Float,
    visibleGutterRight: Float,
) {
    if (visibleGutterRight <= 0f) return

    val lineHeight = metrics.lineHeight * zoom
    val iconColumnWidth = metrics.iconColumnWidth * zoom
    val numberColumnWidth = metrics.numberColumnWidth * zoom
    val foldColumnWidth = metrics.foldColumnWidth * zoom
    val diffBarWidth = metrics.diffBarWidth * zoom
    val gutterWidth = metrics.gutterWidth * zoom

    drawRect(colors.gutterBackground, Offset.Zero, Size(visibleGutterRight, size.height))

    drawLine(
        color = colors.gutterDivider,
        start = Offset(visibleGutterRight, 0f),
        end = Offset(visibleGutterRight, size.height),
        strokeWidth = metrics.dividerWidth,
    )

    val iconStartX = gutterOffsetX + numberColumnWidth
    val foldStartX = iconStartX + iconColumnWidth
    val chevronStroke = if (zoom == 1f) {
        metrics.chevronStroke
    } else {
        Stroke(
            width = (metrics.chevronStroke.width * zoom).coerceIn(metrics.chevronMinWidth, metrics.chevronMaxWidth),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    for (index in caches.visibleLines.indices) {
        val line = caches.visibleLines[index]
        val lineTopY = caches.visibleYs[index]
        var breakpointIcon: GutterIcon.Breakpoint? = null
        var otherIcon: GutterIcon? = null
        var hasManualDiffMarker = false
        val markers = state.gutterMarkersOnLine(line)

        for (marker in markers) {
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
                            lineTopY = lineTopY,
                            lineHeight = lineHeight,
                            isFirstLine = line == 0,
                        )
                    } else {
                        drawRect(barColor, Offset(barX, lineTopY), Size(diffBarWidth, lineHeight))
                    }
                }

                is GutterIcon.Breakpoint -> if (breakpointIcon == null) breakpointIcon = icon
                else -> if (otherIcon == null) otherIcon = icon
            }
        }

        if (!hasManualDiffMarker) {
            val vcsHunk = state.vcsHunkOnLine(line)
            if (vcsHunk != null) {
                val barX = gutterOffsetX + gutterWidth - diffBarWidth - metrics.dividerWidth * 0.5f
                when (vcsHunk.kind) {
                    ChangeKind.Added -> {
                        drawRect(colors.diffGutterAdded, Offset(barX, lineTopY), Size(diffBarWidth, lineHeight))
                    }

                    ChangeKind.Modified -> {
                        drawRect(colors.diffGutterModified, Offset(barX, lineTopY), Size(diffBarWidth, lineHeight))
                    }

                    ChangeKind.Deleted -> {
                        drawDeletedGutterTick(
                            color = colors.diffGutterRemoved,
                            barX = barX,
                            barWidth = diffBarWidth,
                            lineTopY = lineTopY,
                            lineHeight = lineHeight,
                            isFirstLine = line == 0,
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
                    lineTopY + lineHeight * 0.5f
                ),
                iconSize = iconSize,
                caches = caches,
            )
        } else if (metrics.showLineNumbers) {
            metrics.gutterNumberPaint.textSize = metrics.baseFontPx * zoom
            metrics.gutterNumberPaint.color = if (line == state.cursorLine) {
                metrics.gutterTextArgb
            } else {
                metrics.gutterMutedArgb
            }
            val fontMetrics = if (zoom == 1f) metrics.gutterNumberFm else metrics.gutterNumberPaint.fontMetrics
            val baseline = (lineHeight - (fontMetrics.bottom - fontMetrics.top)) * 0.5f - fontMetrics.top
            val numberX = gutterOffsetX + numberColumnWidth - metrics.gutterNumRightGapPx * zoom
            val numberText = formatGutterLineNumber(state, caches, line)
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawText(
                    numberText,
                    numberX,
                    lineTopY + baseline,
                    metrics.gutterNumberPaint,
                )
            }
        }

        val displayIcon = otherIcon ?: if (state.codeActions.isNotEmpty() && line == state.cursorLine) {
            GutterIcon.Lightbulb(colors.quickFixLightbulb)
        } else null
        if (displayIcon != null && iconColumnWidth > 0f) {
            drawGutterIcon(
                icon = displayIcon,
                center = Offset(iconStartX + iconColumnWidth * 0.5f, lineTopY + lineHeight * 0.5f),
                iconSize = min(lineHeight * 0.58f, iconColumnWidth * 0.68f),
                caches = caches,
            )
        }

        if (metrics.hasFolds && state.foldRangeAt(line) != null) {
            val folded = state.isFolded(line)
            val centerX = foldStartX + foldColumnWidth * 0.5f
            val centerY = lineTopY + lineHeight * 0.5f
            val radius = min(lineHeight * 0.17f, foldColumnWidth * 0.26f)
            caches.reusablePath.reset()
            if (folded) {
                caches.reusablePath.moveTo(centerX - radius * 0.6f, centerY - radius)
                caches.reusablePath.lineTo(centerX + radius * 0.8f, centerY)
                caches.reusablePath.lineTo(centerX - radius * 0.6f, centerY + radius)
            } else {
                caches.reusablePath.moveTo(centerX - radius, centerY - radius * 0.5f)
                caches.reusablePath.lineTo(centerX, centerY + radius * 0.7f)
                caches.reusablePath.lineTo(centerX + radius, centerY - radius * 0.5f)
            }
            drawPath(caches.reusablePath, colors.foldChevron, style = chevronStroke)
        }
    }
}

/**
 * Draws a compact vertical bar matching the Added/Modified bar width,
 * anchored on the boundary between adjacent lines.
 */
internal fun DrawScope.drawDeletedGutterTick(
    color: Color,
    barX: Float,
    barWidth: Float,
    lineTopY: Float,
    lineHeight: Float,
    isFirstLine: Boolean,
) {
    val halfHeight = (barWidth * 0.9f).coerceIn(2.5f, lineHeight * 0.14f)
    val anchorY = if (isFirstLine) halfHeight else lineTopY
    drawRect(
        color = color,
        topLeft = Offset(barX, anchorY - halfHeight),
        size = Size(barWidth, halfHeight * 2f),
    )
}

/**
 * Formats the gutter line number for [line], respecting Vim hybrid relative line numbers
 * and skipping collapsed fold ranges like Vim's `relativenumber`.
 */
internal fun formatGutterLineNumber(
    state: EditorState,
    caches: DrawCaches,
    line: Int,
): String {
    val useRelative = state.settings.relativeLineNumbers ||
        (state.settings.vim.enabled && state.settings.vim.relativeLineNumbers)
    if (!useRelative) {
        return caches.lineNumberText(line)
    }
    val cursorLine = state.cursorLine
    if (line == cursorLine) {
        return caches.lineNumberText(line)
    }
    val distance = visibleLineDistance(line, cursorLine, state.hiddenRanges)
    return if (distance > 0) caches.lineNumberText(distance - 1) else caches.lineNumberText(0)
}

internal fun visibleLineDistance(
    lineA: Int,
    lineB: Int,
    hiddenRanges: List<IntRange>,
): Int {
    val lo = if (lineA <= lineB) lineA else lineB
    val hi = if (lineA <= lineB) lineB else lineA
    val raw = hi - lo
    if (raw <= 1 || hiddenRanges.isEmpty()) return raw

    var hidden = 0
    val innerStart = lo + 1
    val innerEnd = hi - 1
    for (i in hiddenRanges.indices) {
        val r = hiddenRanges[i]
        if (r.first > innerEnd) break
        if (r.last < innerStart) continue
        val overlapStart = if (r.first > innerStart) r.first else innerStart
        val overlapEnd = if (r.last < innerEnd) r.last else innerEnd
        if (overlapEnd >= overlapStart) {
            hidden += overlapEnd - overlapStart + 1
        }
    }
    return (raw - hidden).coerceAtLeast(1)
}
