package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderNode
import android.os.Build
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.core.graphics.withTranslation
import androidx.core.util.isNotEmpty
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.belowDiagLineCount
import com.itsvks.haumea.editor.internal.resolveInlineColor
import com.itsvks.haumea.editor.internal.resolveInlineSeverity
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.RainbowBrackets
import com.itsvks.haumea.style.RenderWhitespace
import kotlin.math.max
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

internal fun DrawScope.drawEditorLines(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    caches: DrawCaches,
    measurer: TextMeasurer,
    renderWhitespace: RenderWhitespace,
    showEndOfLine: Boolean,
    showIndentGuides: Boolean,
    rightMarginColumn: Int,
    zoom: Float,
    scrollY: Float,
    scrollX: Float,
    visibleGutterRight: Float,
) {
    val lineHeight = metrics.lineHeight * zoom
    val charWidth = metrics.charWidth * zoom
    val gutterWidth = metrics.gutterWidth * zoom
    val textStartX = metrics.textStartX * zoom

    val lo = state.selStart
    val hi = state.selEnd
    val extraCursors = state.extraCursors
    val hasExtraCursors = extraCursors.isNotEmpty()
    val matchOpenLine = state.matchBracketOpenLine
    val matchOpenColumn = state.matchBracketOpenColumn
    val matchCloseLine = state.matchBracketCloseLine
    val matchCloseColumn = state.matchBracketCloseColumn

    val scrollYD = if (zoom == 1f) state.scrollYD else scrollY.toDouble()
    val lineHeightD = lineHeight.toDouble()
    val totalRows = state.visualIndex.total().coerceAtLeast(1)
    val firstRow = (scrollYD / lineHeightD).toInt().coerceIn(0, totalRows - 1)
    val lastRow = ((scrollYD + size.height.toDouble()) / lineHeightD).toInt().coerceIn(firstRow, totalRows - 1)
    val startLine = state.visualIndex.findLineAtRow(firstRow)
    val endLine = state.visualIndex.findLineAtRow(lastRow)
    var currentVisualRow = state.visualIndex.prefixSum(startLine)

    caches.visibleLines.clear()
    caches.visibleYs.clear()

    clipRect(left = visibleGutterRight) {
        if (rightMarginColumn > 0 && !state.settings.wordWrap) {
            val marginX = textStartX - scrollX + rightMarginColumn * charWidth
            if (marginX in visibleGutterRight..size.width) {
                val marginStrokeWidth = state.settings.rightMarginWidth.toPx().coerceAtLeast(0.5f)
                drawLine(
                    color = colors.rightMarginLine,
                    start = Offset(marginX, 0f),
                    end = Offset(marginX, size.height),
                    strokeWidth = marginStrokeWidth,
                )
            }
        }

        caches.whitespaceBatch.reset()
        val drawEolGlyphs = showEndOfLine || renderWhitespace == RenderWhitespace.All
        val dotMidOffset = lineHeight * 0.5f
        val selectionRadiusPx = metrics.selectionCornerRadius.toPx() * zoom
        val selectionCorner = CornerRadius(selectionRadiusPx, selectionRadiusPx)
        val swatchCorner = CornerRadius(2f * zoom * density, 2f * zoom * density)
        val indentSize = state.settings.indentSize.coerceAtLeast(1)
        val lineCount = state.lineCount

        val isBlankAt: (Int) -> Boolean = { line ->
            state.cachedLine(line)?.isBlank ?: CachedLine.computeIsBlank(state.buffer.line(line))
        }
        val indentOf: (Int) -> Int = { line ->
            state.cachedLine(line)?.indentSpaces ?: CachedLine.computeIndentSpaces(state.buffer.line(line), indentSize)
        }

        val activeIndentColumn = if (showIndentGuides && state.cursorLine in 0 until lineCount) {
            val currentCached = state.cachedLine(state.cursorLine)
            val currentIsBlank = currentCached?.isBlank ?: isBlankAt(state.cursorLine)
            val currentIndent = currentCached?.indentSpaces ?: indentOf(state.cursorLine)
            val effectiveCurrentIndent = CachedLine.computeIndentGuideDepth(
                line = state.cursorLine,
                isBlank = currentIsBlank,
                indentSpaces = currentIndent,
                lineCount = lineCount,
                isBlankAt = isBlankAt,
                indentOf = indentOf,
            )
            if (effectiveCurrentIndent > 0) ((effectiveCurrentIndent - 1) / indentSize) * indentSize else -1
        } else {
            -1
        }

        val rainbowEnabled = metrics.rainbowArgbs.isNotEmpty()
        var rainbowDepth = if (rainbowEnabled) state.bracketDepthBefore(startLine) else 0
        var lastDepthLine = startLine

        var lineIndex = startLine
        while (lineIndex in 0..endLine) {
            val cachedLine = state.cachedLine(lineIndex)
            val visualHeight = state.visualIndex.heightOf(lineIndex)
            val rowY = (currentVisualRow.toDouble() * lineHeightD - scrollYD).toFloat()
            val vcsRows = state.vcsInlineExtraLineCount(lineIndex)
            val lensRows = state.codeLensExtraLineCount(lineIndex)
            val belowDiagRows = state.belowDiagLineCount(lineIndex)
            val topExtraRows = vcsRows + lensRows
            val lineTopY = rowY + topExtraRows * lineHeight
            val contentRows = (visualHeight - topExtraRows - belowDiagRows).coerceAtLeast(1)
            val lineBlockHeight = contentRows * lineHeight
            val belowDiagStartY = lineTopY + lineBlockHeight

            caches.visibleLines.add(lineIndex)
            caches.visibleYs.add(lineTopY)

            if (cachedLine != null) {
                val lineLength = cachedLine.text.length
                val lineLeft = textStartX - scrollX

                if (vcsRows > 0) {
                    drawInlineVcsHunk(
                        state = state,
                        colors = colors,
                        metrics = metrics,
                        caches = caches,
                        line = lineIndex,
                        visibleGutterRight = visibleGutterRight,
                        lineLeft = lineLeft,
                        lineHeight = lineHeight,
                        rowY = rowY,
                        zoom = zoom,
                    )
                }

                if (lensRows > 0) {
                    drawLineCodeLens(
                        state = state,
                        caches = caches,
                        line = lineIndex,
                        lineLeft = lineLeft,
                        rowY = rowY + vcsRows * lineHeight,
                        lineHeight = lineHeight,
                        charWidth = charWidth,
                        indentSpaces = cachedLine.indentSpaces,
                        zoom = zoom,
                    )
                }

                if (state.lineBackgroundsByLine.isNotEmpty()) {
                    state.lineBackgroundsByLine.get(lineIndex)?.let { tint ->
                        drawRect(
                            color = tint,
                            topLeft = Offset(visibleGutterRight, lineTopY),
                            size = Size(size.width - visibleGutterRight, lineBlockHeight),
                        )
                    }
                }

                val inlineDiagOptions = state.settings.inlineDiagnostics
                if (
                    inlineDiagOptions.enabled &&
                    inlineDiagOptions.highlightLineBackground &&
                    inlineDiagOptions.lineBackgroundAlpha > 0f &&
                    state.diagnosticsByLine.isNotEmpty() &&
                    (!inlineDiagOptions.onlyCurrentLine || lineIndex == state.cursorLine)
                ) {
                    val severity = state.diagnosticsOnLine(lineIndex).resolveInlineSeverity(inlineDiagOptions)
                    if (severity != null) {
                        val baseColor = severity.resolveInlineColor(
                            options = inlineDiagOptions,
                            fallbackError = colors.diagnosticError,
                            fallbackWarning = colors.diagnosticWarning,
                            fallbackInfo = colors.diagnosticInfo,
                            fallbackHint = colors.diagnosticHint,
                        )
                        val tint = baseColor.copy(
                            alpha = (baseColor.alpha * inlineDiagOptions.lineBackgroundAlpha).coerceIn(0f, 1f),
                        )
                        drawRect(
                            color = tint,
                            topLeft = Offset(visibleGutterRight, lineTopY),
                            size = Size(size.width - visibleGutterRight, lineBlockHeight),
                        )
                    }
                }

                if (lineIndex == state.cursorLine && lo == hi) {
                    drawRect(
                        color = colors.currentLine,
                        topLeft = Offset(visibleGutterRight, lineTopY),
                        size = Size(size.width - visibleGutterRight, lineBlockHeight),
                    )
                }

                drawLineHighlights(
                    state = state,
                    colors = colors,
                    metrics = metrics,
                    caches = caches,
                    cachedLine = cachedLine,
                    lineIndex = lineIndex,
                    lineLength = lineLength,
                    lineLeft = lineLeft,
                    lineTopY = lineTopY,
                    lineHeight = lineHeight,
                    zoom = zoom,
                    matchOpenLine = matchOpenLine,
                    matchOpenColumn = matchOpenColumn,
                    matchCloseLine = matchCloseLine,
                    matchCloseColumn = matchCloseColumn,
                )

                drawLineSelections(
                    state = state,
                    color = colors.selection,
                    cachedLine = cachedLine,
                    lineIndex = lineIndex,
                    lineLength = lineLength,
                    lineLeft = lineLeft,
                    lineTopY = lineTopY,
                    lineHeight = lineHeight,
                    charWidth = charWidth,
                    zoom = zoom,
                    selectionStart = lo,
                    selectionEnd = hi,
                    hasExtraCursors = hasExtraCursors,
                    extraCursors = extraCursors,
                    selectionCornerRadius = selectionCorner,
                )

                if (showIndentGuides) {
                    val effectiveIndent = if (cachedLine.isBlank) {
                        CachedLine.computeIndentGuideDepth(
                            line = lineIndex,
                            isBlank = true,
                            indentSpaces = 0,
                            lineCount = lineCount,
                            isBlankAt = isBlankAt,
                            indentOf = indentOf,
                        )
                    } else {
                        cachedLine.indentSpaces
                    }
                    if (effectiveIndent > indentSize) {
                        var column = indentSize
                        while (column < effectiveIndent) {
                            val x = lineLeft + column * charWidth
                            val isActive = column == activeIndentColumn && activeIndentColumn > 0
                            drawLine(
                                color = if (isActive) colors.activeIndentGuide else colors.indentGuide,
                                start = Offset(x, lineTopY),
                                end = Offset(x, lineTopY + lineHeight),
                                strokeWidth = if (isActive) {
                                    metrics.activeIndentGuideStrokeWidth
                                } else {
                                    metrics.indentGuideStrokeWidth
                                },
                            )
                            column += indentSize
                        }
                    }
                }

                val inlayMap = cachedLine.inlayMap
                if (inlayMap != null) {
                    val scaledPadV = metrics.pillPaddingVertical * zoom
                    for (span in inlayMap.spans) {
                        val background = span.hint.backgroundColor ?: colors.inlayBg
                        cachedLine.forEachSegment(
                            span.pillStart,
                            span.pillEnd,
                            metrics.charWidth
                        ) { visualLine, left, right ->
                            drawRoundRect(
                                color = background,
                                topLeft = Offset(
                                    lineLeft + left * zoom - 2f,
                                    lineTopY + visualLine * lineHeight + scaledPadV
                                ),
                                size = Size((right - left) * zoom + 4f, lineHeight - scaledPadV * 2f),
                                cornerRadius = metrics.pillRadius,
                            )
                        }
                    }
                }

                val lineBracketDepth = if (rainbowEnabled) {
                    if (lineIndex != lastDepthLine) {
                        rainbowDepth = state.bracketDepthBefore(lineIndex)
                    }
                    rainbowDepth
                } else {
                    -1
                }
                drawCachedLineText(
                    cachedLine = cachedLine,
                    left = lineLeft,
                    top = lineTopY,
                    metrics = metrics,
                    zoom = zoom,
                    clipLeft = visibleGutterRight,
                    clipRight = size.width,
                    startBracketDepth = lineBracketDepth,
                )
                if (rainbowEnabled) {
                    rainbowDepth = RainbowBrackets.advanceDepth(lineBracketDepth, cachedLine.text, cachedLine.monoSpans)
                    lastDepthLine = lineIndex + 1
                }

                val shouldCollectWhitespace = renderWhitespace != RenderWhitespace.None &&
                        cachedLine.text.isNotEmpty() &&
                        (renderWhitespace != RenderWhitespace.Selection || lineIndex in state.loLine..state.hiLine)

                if (shouldCollectWhitespace) {
                    collectLineWhitespace(
                        state = state,
                        metrics = metrics,
                        batch = caches.whitespaceBatch,
                        cachedLine = cachedLine,
                        lineIndex = lineIndex,
                        renderWhitespace = renderWhitespace,
                        lineLeft = lineLeft,
                        lineTopY = lineTopY,
                        lineHeight = lineHeight,
                        charWidth = charWidth,
                        dotMidOffset = dotMidOffset,
                        gutterWidth = gutterWidth,
                        zoom = zoom,
                        lo = lo,
                        hi = hi,
                    )
                }

                if (inlayMap != null && inlayMap.colorSwatches.isNotEmpty()) {
                    drawDocumentColorSwatches(
                        cachedLine = cachedLine,
                        swatches = inlayMap.colorSwatches,
                        lineLeft = lineLeft,
                        lineTopY = lineTopY,
                        lineHeight = lineHeight,
                        borderColor = colors.text.copy(alpha = 0.28f),
                        borderStroke = caches.bracketStroke,
                        cornerRadius = swatchCorner,
                        zoom = zoom,
                        checkerLight = colors.colorSwatchCheckerLight,
                        checkerDark = colors.colorSwatchCheckerDark,
                    )
                }

                val ghostExtras = state.activeGhostExtraLinesFor(lineIndex)
                if (ghostExtras.isNotEmpty()) {
                    for (ghostIndex in ghostExtras.indices) {
                        val ghostText = ghostExtras[ghostIndex]
                        if (ghostText.isEmpty()) continue
                        val ghostLayout = caches.ghostExtraLayoutFor(ghostText)
                        val ghostY = lineTopY + (cachedLine.visualLines + ghostIndex) * lineHeight
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.withTranslation(x = lineLeft, y = ghostY) {
                                if (zoom != 1f) scale(zoom, zoom)
                                ghostLayout.multiParagraph.paint(canvas)
                            }
                        }
                    }
                }

                drawLineFoldAndNote(
                    state = state,
                    colors = colors,
                    metrics = metrics,
                    caches = caches,
                    measurer = measurer,
                    cachedLine = cachedLine,
                    lineIndex = lineIndex,
                    lineLeft = lineLeft,
                    lineTopY = lineTopY,
                    lineHeight = lineHeight,
                    charWidth = charWidth,
                    gutterWidth = gutterWidth,
                    zoom = zoom,
                    lo = lo,
                    hi = hi,
                    drawEolGlyphs = drawEolGlyphs,
                    belowDiagStartY = belowDiagStartY,
                )

                drawLineDiagnostics(
                    state = state,
                    colors = colors,
                    metrics = metrics,
                    caches = caches,
                    cachedLine = cachedLine,
                    lineIndex = lineIndex,
                    lineLength = lineLength,
                    lineLeft = lineLeft,
                    lineTopY = lineTopY,
                    lineHeight = lineHeight,
                    charWidth = charWidth,
                    zoom = zoom,
                )
            }

            currentVisualRow += visualHeight
            val nextLine = state.visualIndex.nextVisibleLine(lineIndex)
            if (nextLine !in 0..endLine) break
            lineIndex = nextLine
        }

        val batch = caches.whitespaceBatch
        if (batch.dotLength > 0 || batch.lineLength > 0) {
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                if (batch.dotLength > 0) {
                    caches.whitespaceDotPaint.color = metrics.whitespaceGlyphArgb
                    caches.whitespaceDotPaint.strokeWidth = max(2f, charWidth * 0.26f)
                    nativeCanvas.drawPoints(batch.dotBuffer, 0, batch.dotLength, caches.whitespaceDotPaint)
                }
                if (batch.lineLength > 0) {
                    caches.whitespaceLinePaint.color = metrics.whitespaceGlyphArgb
                    caches.whitespaceLinePaint.strokeWidth = max(1f, zoom)
                    nativeCanvas.drawLines(batch.lineBuffer, 0, batch.lineLength, caches.whitespaceLinePaint)
                }
            }
        }
    }
}

internal fun DrawScope.drawCachedLineText(
    cachedLine: CachedLine,
    left: Float,
    top: Float,
    metrics: EditorMetrics,
    zoom: Float = 1f,
    clipLeft: Float = 0f,
    clipRight: Float = size.width,
    startBracketDepth: Int = -1,
) {
    val layout = cachedLine.layout

    if (layout == null) {
        val text = cachedLine.text
        if (text.isEmpty()) return

        val paint = metrics.textPaint
        val fm = metrics.textPaintFm
        val charWidth = metrics.charWidth
        val baseline = (metrics.lineHeight - (fm.bottom - fm.top)) * 0.5f - fm.top
        val textLength = text.length
        val spans = cachedLine.monoSpans
        val textArgb = metrics.textArgb
        val argbs = metrics.styleArgbs
        val italics = metrics.styleItalics

        val rainbowArgbs = metrics.rainbowArgbs
        val useRainbow = startBracketDepth >= 0 && rainbowArgbs.isNotEmpty()

        val maxColumn = if (charWidth > 0f) {
            (((clipRight - left) / (charWidth * zoom)) + 1f).toInt().coerceAtMost(textLength)
        } else textLength

        val minColumn = if (charWidth > 0f) {
            (((clipLeft - left) / (charWidth * zoom)) - 1f).toInt().coerceAtLeast(0)
        } else 0

        if (minColumn >= maxColumn) return

        drawIntoCanvas {
            val canvas = it.nativeCanvas
            if (zoom != 1f) {
                canvas.save()
                canvas.translate(left, top)
                canvas.scale(zoom, zoom)
            }

            val baseX = if (zoom != 1f) 0f else left
            val baseY = if (zoom != 1f) baseline else top + baseline

            if (spans == null || spans.isEmpty()) {
                if (!useRainbow) {
                    paint.color = textArgb
                    paint.textSkewX = 0f
                    canvas.drawText(text, minColumn, maxColumn, baseX + minColumn * charWidth, baseY, paint)
                } else {
                    canvas.drawPlainMonoWithRainbow(
                        text = text,
                        minColumn = minColumn,
                        maxColumn = maxColumn,
                        startDepth = startBracketDepth,
                        baseColor = textArgb,
                        charWidth = charWidth,
                        baseX = baseX,
                        baseY = baseY,
                        paint = paint,
                        rainbowArgbs = rainbowArgbs
                    )
                }
            } else {
                var depth = if (useRainbow && minColumn > 0) {
                    advanceDepthPrefix(text, minColumn, spans, startBracketDepth)
                } else {
                    startBracketDepth
                }

                var cursor = minColumn
                var i = 0
                while (i + 2 < spans.size) {
                    val rawStart = spans[i]
                    val rawEnd = spans[i + 1]
                    val styleId = spans[i + 2]
                    i += 3

                    if (rawEnd <= minColumn) continue
                    if (rawStart >= maxColumn) break

                    val startColumn = rawStart.coerceIn(minColumn, maxColumn)
                    val endColumn = rawEnd.coerceIn(startColumn, maxColumn)
                    if (startColumn > cursor) {
                        if (useRainbow) {
                            depth = canvas.drawMonoRunWithRainbow(
                                text = text,
                                segmentStart = cursor,
                                segmentEnd = startColumn,
                                baseColor = textArgb,
                                baseSkew = 0f,
                                charWidth = charWidth,
                                baseX = baseX,
                                baseY = baseY,
                                paint = paint,
                                rainbowArgbs = rainbowArgbs,
                                startDepth = depth
                            )
                        } else {
                            paint.color = textArgb
                            paint.textSkewX = 0f
                            canvas.drawText(text, cursor, startColumn, baseX + cursor * charWidth, baseY, paint)
                        }
                    }

                    if (endColumn > startColumn) {
                        val skew = if (italics[styleId]) -0.25f else 0f

                        if (useRainbow && RainbowBrackets.isSkippedStyle(styleId)) {
                            paint.color = argbs[styleId]
                            paint.textSkewX = skew
                            canvas.drawText(text, startColumn, endColumn, baseX + startColumn * charWidth, baseY, paint)
                        } else {
                            paint.color = argbs[styleId]
                            paint.textSkewX = skew
                            canvas.drawText(text, startColumn, endColumn, baseX + startColumn * charWidth, baseY, paint)
                        }
                    }
                    cursor = endColumn
                }

                if (cursor < maxColumn) {
                    if (useRainbow) {
                        canvas.drawMonoRunWithRainbow(
                            text = text,
                            segmentStart = cursor,
                            segmentEnd = maxColumn,
                            baseColor = textArgb,
                            baseSkew = 0f,
                            charWidth = charWidth,
                            baseX = baseX,
                            baseY = baseY,
                            paint = paint,
                            rainbowArgbs = rainbowArgbs,
                            startDepth = depth,
                        )
                    } else {
                        paint.color = textArgb
                        paint.textSkewX = 0f
                        canvas.drawText(text, cursor, maxColumn, baseX + cursor * charWidth, baseY, paint)
                    }
                }
                paint.textSkewX = 0f
            }
            if (zoom != 1f) canvas.restore()
        }
        return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            if (canvas.isHardwareAccelerated) {
                cachedLine.drawCount++

                val existingNode = cachedLine.renderNode as? RenderNode
                if (existingNode != null && existingNode.hasDisplayList()) {
                    canvas.withTranslation(left, top) {
                        if (zoom != 1f) scale(zoom, zoom)
                        drawRenderNode(existingNode)
                    }
                    return@drawIntoCanvas
                }

                if (cachedLine.drawCount >= 2) {
                    val w = layout.size.width.coerceAtLeast(1)
                    val h = layout.size.height.coerceAtLeast(1)

                    val node = RenderNode("line").apply {
                        setPosition(0, 0, w, h)

                        val rc = beginRecording(w, h)
                        try {
                            layout.multiParagraph.paint(ComposeCanvas(rc))
                        } finally {
                            endRecording()
                        }
                    }
                    cachedLine.renderNode = node

                    canvas.withTranslation(left, top) {
                        if (zoom != 1f) scale(zoom, zoom)
                        drawRenderNode(node)
                    }
                    return@drawIntoCanvas
                }
            }

            if (zoom != 1f) {
                canvas.withTranslation(left, top) {
                    scale(zoom, zoom)
                    layout.multiParagraph.paint(it)
                }
            } else {
                drawText(layout, topLeft = Offset(left, top))
            }
        }
    } else if (zoom != 1f) {
        drawIntoCanvas {
            it.nativeCanvas.withTranslation(left, top) {
                scale(zoom, zoom)
                layout.multiParagraph.paint(it)
            }
        }
    } else {
        drawText(layout, topLeft = Offset(left, top))
    }
}

private fun advanceDepthPrefix(text: String, endColumn: Int, spans: IntArray, startDepth: Int): Int {
    var depth = startDepth.coerceAtLeast(0)
    var spanIdx = 0
    val spansSize = spans.size

    for (col in 0 until endColumn) {
        while (spanIdx + 2 < spansSize && spans[spanIdx + 1] <= col) {
            spanIdx += 3
        }

        val skipped = spanIdx + 2 < spansSize &&
                spans[spanIdx] <= col &&
                col < spans[spanIdx + 1] &&
                RainbowBrackets.isSkippedStyle(spans[spanIdx + 2])

        if (skipped) continue

        val c = text[col]
        if (RainbowBrackets.isOpenBracket(c)) {
            depth++
        } else if (RainbowBrackets.isCloseBracket(c) && depth > 0) {
            depth--
        }
    }
    return depth
}

@IgnorableReturnValue
private fun Canvas.drawMonoRunWithRainbow(
    text: String,
    segmentStart: Int,
    segmentEnd: Int,
    baseColor: Int,
    baseSkew: Float,
    charWidth: Float,
    baseX: Float,
    baseY: Float,
    paint: Paint,
    rainbowArgbs: IntArray,
    startDepth: Int,
): Int {
    var depth = startDepth
    val n = rainbowArgbs.size

    var runStart = segmentStart
    for (idx in segmentStart until segmentEnd) {
        val ch = text[idx]
        if (RainbowBrackets.isOpenBracket(ch)) {
            if (idx > runStart) {
                paint.color = baseColor
                paint.textSkewX = baseSkew
                drawText(text, runStart, idx, baseX + runStart * charWidth, baseY, paint)
            }
            paint.color = rainbowArgbs[depth % n]
            paint.textSkewX = 0f
            drawText(text, idx, idx + 1, baseX + idx * charWidth, baseY, paint)
            depth++
            runStart = idx + 1
        } else if (RainbowBrackets.isCloseBracket(ch)) {
            if (idx > runStart) {
                paint.color = baseColor
                paint.textSkewX = baseSkew
                drawText(text, runStart, idx, baseX + runStart * charWidth, baseY, paint)
            }
            if (depth > 0) depth--
            paint.color = rainbowArgbs[depth % n]
            paint.textSkewX = 0f
            drawText(text, idx, idx + 1, baseX + idx * charWidth, baseY, paint)
            runStart = idx + 1
        }
    }

    if (runStart < segmentEnd) {
        paint.color = baseColor
        paint.textSkewX = baseSkew
        drawText(text, runStart, segmentEnd, baseX + runStart * charWidth, baseY, paint)
    }
    return depth
}

private fun Canvas.drawPlainMonoWithRainbow(
    text: String,
    minColumn: Int,
    maxColumn: Int,
    startDepth: Int,
    baseColor: Int,
    charWidth: Float,
    baseX: Float,
    baseY: Float,
    paint: Paint,
    rainbowArgbs: IntArray,
) {
    var depth = startDepth.coerceAtLeast(0)
    val n = rainbowArgbs.size

    var quote = '\u0000'
    var inLineComment = false
    var runStart = minColumn

    var idx = 0
    while (idx < maxColumn) {
        val ch = text[idx]
        if (!inLineComment) {
            if (quote != '\u0000') {
                if (ch == '\\' && idx + 1 < text.length) {
                    idx += 2
                    continue
                }

                if (ch == quote) quote = '\u0000'
                idx++
                continue
            }

            if (ch == '/' && idx + 1 < text.length && text[idx + 1] == '/') {
                inLineComment = true
                idx++
                continue
            }

            if (ch == '"' || ch == '\'') {
                quote = ch
                idx++
                continue
            }

            if (RainbowBrackets.isOpenBracket(ch)) {
                if (idx >= minColumn) {
                    if (idx > runStart) {
                        paint.color = baseColor
                        paint.textSkewX = 0f
                        drawText(text, runStart, idx, baseX + runStart * charWidth, baseY, paint)
                    }
                    paint.color = rainbowArgbs[depth % n]
                    paint.textSkewX = 0f
                    drawText(text, idx, idx + 1, baseX + idx * charWidth, baseY, paint)
                    runStart = idx + 1
                }
                depth++
            } else if (RainbowBrackets.isCloseBracket(ch)) {
                if (depth > 0) depth--

                if (idx >= minColumn) {
                    if (idx > runStart) {
                        paint.color = baseColor
                        paint.textSkewX = 0f
                        drawText(text, runStart, idx, baseX + runStart * charWidth, baseY, paint)
                    }
                    paint.color = rainbowArgbs[depth % n]
                    paint.textSkewX = 0f
                    drawText(text, idx, idx + 1, baseX + idx * charWidth, baseY, paint)
                    runStart = idx + 1
                }
            }
        }
        idx++
    }

    if (runStart < maxColumn) {
        paint.color = baseColor
        paint.textSkewX = 0f
        drawText(text, runStart, maxColumn, baseX + runStart * charWidth, baseY, paint)
    }
}
