package com.itsvks.haumea.editor.internal.input

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextMeasurer
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.LinkClickMode
import com.itsvks.haumea.editor.internal.rendering.DrawCaches
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import com.itsvks.haumea.editor.internal.rendering.forEachSegment
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.event.CodeLensClick
import com.itsvks.haumea.event.DiagnosticClick
import com.itsvks.haumea.event.DocumentColorClick
import com.itsvks.haumea.event.GutterClick
import com.itsvks.haumea.event.GutterIconClick
import com.itsvks.haumea.event.InlayHintClick
import com.itsvks.haumea.event.LinkClick
import com.itsvks.haumea.event.StickyLineClick
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterMarker
import com.itsvks.haumea.style.gutter.GutterSlot
import com.itsvks.haumea.util.replacedOpenerColumn
import kotlin.math.min

internal class HitTester(
    private val state: EditorState,
    private val measurer: TextMeasurer,
    private val metrics: EditorMetrics,
    private val caches: DrawCaches,
    private val linkClickMode: LinkClickMode,
) {
    fun lineAtY(y: Float): Int {
        val visualRow = ((y.toDouble() + state.scrollYD) / metrics.lineHeight.toDouble()).toInt().coerceAtLeast(0)
        return state.visualIndex.findLineAtRow(visualRow)
    }

    fun hitOffset(position: Offset): Int {
        val line = lineAtY(position.y)
        state.prefetch(line, line, measurer, metrics.style)
        val cachedLine = state.cachedLine(line) ?: return state.cursor
        val rowStart = state.visualIndex.prefixSum(line) + state.topExtraLineCount(line)
        val localY = (position.y.toDouble() + state.scrollYD - rowStart.toDouble() * metrics.lineHeight.toDouble()).toFloat()
            .coerceIn(0f, (cachedLine.heightPx(metrics.lineHeight) - 1f).coerceAtLeast(0f))
        val localX = (position.x - metrics.textStartX + state.scrollX).coerceAtLeast(0f)
        val displayColumn = cachedLine.offsetAt(localX, localY, metrics.charWidth)
        val docColumn = cachedLine.displayToDocument(displayColumn).coerceIn(0, cachedLine.text.length)
        return state.buffer.lineStart(line) + docColumn
    }

    fun linkAt(position: Offset): DocumentLink? {
        val gutterRight = metrics.gutterWidth +
                if (state.settings.pinLineNumbers || state.settings.wordWrap) 0f else -state.scrollX
        if (position.x < gutterRight) return null

        val line = lineAtY(position.y)
        state.prefetch(line, line, measurer, metrics.style)
        val cachedLine = state.cachedLine(line) ?: return null
        if (cachedLine.links.isEmpty()) return null

        val rowStart = state.visualIndex.prefixSum(line) + state.topExtraLineCount(line)
        val yInLine = position.y + state.scrollY - rowStart * metrics.lineHeight
        val xInLine = position.x - metrics.textStartX + state.scrollX
        val localY = yInLine.coerceIn(0f, (cachedLine.heightPx(metrics.lineHeight) - 1f).coerceAtLeast(0f))
        val displayColumn = cachedLine.offsetAt(xInLine.coerceAtLeast(0f), localY, metrics.charWidth)
        val docColumn = cachedLine.displayToDocument(displayColumn).coerceIn(0, cachedLine.text.length)
        return cachedLine.links.firstOrNull { it.range.contains(line, docColumn) }
    }

    fun resolveStickyStack(
        scrollY: Float,
        lineHeight: Float,
        outLines: IntArray,
        outYs: FloatArray,
    ): Int {
        if (!state.settings.stickyLines) return 0

        val scrollYD = if (scrollY == state.scrollY) state.scrollYD else scrollY.toDouble()
        val lineHeightD = lineHeight.toDouble()
        val totalRows = state.visualIndex.total().coerceAtLeast(1)
        val firstRow = (scrollYD / lineHeightD).toInt().coerceIn(0, totalRows - 1)
        val maxSticky = state.settings.maxStickyLines.coerceAtLeast(1)
        val probeRow = ((scrollYD + maxSticky * lineHeightD) / lineHeightD).toInt().coerceIn(firstRow, totalRows - 1)
        val firstLine = state.visualIndex.findLineAtRow(firstRow)
        val probeLine = state.visualIndex.findLineAtRow(probeRow) + 1
        val candidateCount = state.collectStickyLines(
            firstVisibleLine = firstLine,
            outLines = caches.stickyLinesBuffer,
            outEnds = caches.stickyEndsBuffer,
            probeLine = probeLine,
        )
        if (candidateCount == 0) return 0

        var outCount = 0
        var stackBottom = 0f
        for (index in 0 until candidateCount) {
            val startLine = caches.stickyLinesBuffer[index]
            val endLine = caches.stickyEndsBuffer[index]
            val startY = (state.visualIndex.prefixSum(startLine).toDouble() * lineHeightD - scrollYD).toFloat()
            val endY = (state.visualIndex.prefixSum(endLine).toDouble() * lineHeightD - scrollYD).toFloat()
            if (startY < stackBottom && endY > stackBottom) {
                val y = min(stackBottom, endY - lineHeight)
                outLines[outCount] = startLine
                outYs[outCount] = y
                outCount++
                stackBottom = y + lineHeight
            }
        }
        return outCount
    }

    fun stickyLineAtY(y: Float): Int {
        val count = resolveStickyStack(state.scrollY, metrics.lineHeight, caches.stickyDrawLines, caches.stickyDrawYs)
        for (index in 0 until count) {
            val top = caches.stickyDrawYs[index]
            if (y >= top && y < top + metrics.lineHeight) return caches.stickyDrawLines[index]
        }
        return -1
    }

    fun classifyGutterSlot(gutterX: Float): GutterSlot {
        val iconLeft = metrics.numberColumnWidth
        val foldLeft = iconLeft + metrics.iconColumnWidth
        val diffLeft = foldLeft + metrics.foldColumnWidth
        return when {
            gutterX < iconLeft -> GutterSlot.LineNumber
            gutterX < foldLeft -> GutterSlot.Icon
            gutterX < diffLeft -> GutterSlot.Fold
            else -> GutterSlot.Diff
        }
    }

    fun markerForSlot(line: Int, slot: GutterSlot): GutterMarker? {
        val markers = state.gutterMarkersOnLine(line)
        if (markers.isEmpty()) return null
        return when (slot) {
            GutterSlot.LineNumber -> markers.firstOrNull { it.icon is GutterIcon.Breakpoint } ?: markers.firstOrNull()

            GutterSlot.Icon -> markers.firstOrNull {
                it.icon !is GutterIcon.Breakpoint &&
                        it.icon !is GutterIcon.Added &&
                        it.icon !is GutterIcon.Modified &&
                        it.icon !is GutterIcon.Deleted
            }

            GutterSlot.Diff -> markers.firstOrNull {
                it.icon is GutterIcon.Added ||
                        it.icon is GutterIcon.Modified ||
                        it.icon is GutterIcon.Deleted
            }

            GutterSlot.Fold -> markers.firstOrNull()
        }
    }

    /**
     * Handles taps on sticky headers, gutter items, fold chevrons or pills, code lenses, inlay hints,
     * and links.
     *
     * @return `true` when the tap was handled and the caret should not move.
     */
    fun handleSpecialTap(position: Offset, ctrlPressed: Boolean): Boolean {
        val stickyLine = stickyLineAtY(position.y)
        val line = if (stickyLine >= 0) stickyLine else lineAtY(position.y)

        // gutter tap (line number or breakpoint, icon, or fold chevron)
        val gutterShift = if (state.settings.pinLineNumbers || state.settings.wordWrap) 0f else -state.scrollX
        val gutterRight = metrics.gutterWidth + gutterShift
        if (position.x < gutterRight) {
            val gutterX = position.x - gutterShift
            val slot = classifyGutterSlot(gutterX)
            if (slot == GutterSlot.Fold && metrics.hasFolds && state.foldRangeAt(line) != null) {
                state.toggleFold(line)
                state.emitEvent { GutterClick(line, slot, markerForSlot(line, slot)) }
                return true
            }
            if (slot == GutterSlot.Icon) {
                val iconMarker = markerForSlot(line, GutterSlot.Icon)
                if (iconMarker != null) {
                    state.emitEvent { GutterIconClick(line, iconMarker) }
                    state.emitEvent { GutterClick(line, slot, iconMarker) }
                    if (state.hasEventListeners) return true
                } else if (state.codeActions.isNotEmpty() && line == state.cursorLine) {
                    state.toggleCodeActionsPopup()
                    return true
                }
            }
            val marker = markerForSlot(line, slot)
            if (slot == GutterSlot.LineNumber && marker?.icon is GutterIcon.Breakpoint) {
                state.emitEvent { GutterIconClick(line, marker) }
            }
            val vcsHunk = state.vcsHunkOnLine(line)
            if (vcsHunk != null && (slot == GutterSlot.Diff || marker == null)) {
                val active = state.activeVcsPopover
                if (active != null && active.hunk == vcsHunk) {
                    state.dismissVcsPopover()
                } else {
                    state.showVcsPopover(vcsHunk, line)
                }
                if (state.hasEventListeners) {
                    state.emit(GutterClick(line, GutterSlot.Diff, marker))
                }
                return true
            }
            if (state.hasEventListeners) {
                state.emitEvent { GutterClick(line, slot, marker) }
                return true
            }
            return false
        }

        // sticky line header tap (scrolls to that scope header)
        if (stickyLine >= 0) {
            state.scrollToLine(stickyLine)
            state.emitEvent { StickyLineClick(stickyLine) }
            return true
        }

        state.prefetch(line, line, measurer, metrics.style)
        val cachedLine = state.cachedLine(line) ?: return false
        val rowStart = state.visualIndex.prefixSum(line)
        val vcsRows = state.vcsInlineExtraLineCount(line)
        val lensRow = state.codeLensExtraLineCount(line)
        val rawYInLine = position.y + state.scrollY - rowStart * metrics.lineHeight
        val xInLine = position.x - metrics.textStartX + state.scrollX

        // inline expanded VCS hunk preview header (Revert / Collapse buttons)
        if (vcsRows > 0 && rawYInLine < vcsRows * metrics.lineHeight) {
            val hunk = state.expandedVcsHunkByAnchor.get(line)
            if (hunk != null && rawYInLine <= metrics.lineHeight) {
                val padRight = 10f
                val gap = 10f
                val collapseWidth = caches.lensLayoutFor("Collapse").size.width.toFloat()
                val collapseLeft = state.viewportWidth - padRight - collapseWidth - 6f
                if (position.x >= collapseLeft) {
                    state.collapseVcsHunkInline(hunk)
                } else if (!state.readOnly) {
                    val revertWidth = caches.lensLayoutFor("Revert").size.width.toFloat()
                    val revertLeft = collapseLeft - gap - revertWidth - 6f
                    if (position.x >= revertLeft) {
                        state.revertVcsHunk(hunk)
                    }
                }
            }
            return true
        }

        val yAfterVcs = rawYInLine - vcsRows * metrics.lineHeight

        // CodeLens row above the line (aligned to line indentation)
        if (lensRow > 0 && yAfterVcs < lensRow * metrics.lineHeight) {
            if (state.hasEventListeners) {
                val lenses = state.codeLensesOnLine(line)
                var lensX = cachedLine.indentSpaces * metrics.charWidth
                for (lens in lenses) {
                    val lensLayout = caches.lensLayoutFor(lens.title)
                    val lensWidth = lensLayout.size.width + metrics.pillPaddingHorizontal * 2
                    if (xInLine in (lensX - metrics.pillPaddingHorizontal)..(lensX + lensWidth)) {
                        state.emitEvent { CodeLensClick(lens) }
                        return true
                    }
                    lensX += lensLayout.size.width + metrics.charWidth * 1.4f
                }
            }
            return true
        }

        val yInLine = yAfterVcs - lensRow * metrics.lineHeight

        // Collapsed fold pill tap
        val fold = state.foldRangeAt(line)
        val isFolded = fold != null && state.isFolded(line)
        val lastVisualLine = (cachedLine.visualLines - 1).coerceAtLeast(0)
        val afterLineX = cachedLine.lineRight(lastVisualLine, metrics.charWidth) + metrics.charWidth * 0.6f
        val onLastVisualLine = yInLine >= lastVisualLine * metrics.lineHeight &&
                yInLine <= (lastVisualLine + 1) * metrics.lineHeight

        if (isFolded && onLastVisualLine) {
            val pillLayout = caches.pillLayoutFor(fold.collapsedText)
            val pillWidth = pillLayout.size.width + metrics.pillPaddingHorizontal * 2
            val openColumn = replacedOpenerColumn(cachedLine.text, fold.collapsedText)
            val pillLeft = if (openColumn >= 0) {
                cachedLine.horizontalPosition(cachedLine.documentToDisplay(openColumn), metrics.charWidth)
            } else {
                afterLineX
            }
            if (xInLine in pillLeft..(pillLeft + pillWidth)) {
                state.unfoldLine(line)
                return true
            }
        }

        // Inlay hint and document color swatch tap (pixel-bounded so edge taps still place the caret)
        val localY = yInLine.coerceIn(0f, (cachedLine.heightPx(metrics.lineHeight) - 1f).coerceAtLeast(0f))
        val lineInlayMap = cachedLine.inlayMap
        if (lineInlayMap != null && state.hasEventListeners) {
            val tappedVisualLine = cachedLine.layout?.getLineForVerticalPosition(localY) ?: 0
            val edgeX = xInLine
            if (edgeX >= 0f) {
                for (i in lineInlayMap.spans.indices) {
                    val span = lineInlayMap.spans[i]
                    if (isPointInsideDisplayRange(
                            cachedLine = cachedLine,
                            tappedVisualLine = tappedVisualLine,
                            xInLine = edgeX,
                            charWidth = metrics.charWidth,
                            displayStart = span.pillStart,
                            displayEnd = span.pillEnd,
                            shrinkEdges = true,
                        )
                    ) {
                        state.emitEvent { InlayHintClick(span.hint) }
                        return true
                    }
                }
                for (i in lineInlayMap.colorSwatches.indices) {
                    val swatch = lineInlayMap.colorSwatches[i]
                    if (isPointInsideDisplayRange(
                            cachedLine = cachedLine,
                            tappedVisualLine = tappedVisualLine,
                            xInLine = edgeX,
                            charWidth = metrics.charWidth,
                            displayStart = swatch.displayStart,
                            displayEnd = swatch.displayEnd,
                            shrinkEdges = false,
                        )
                    ) {
                        state.emitEvent { DocumentColorClick(swatch.documentColor) }
                        return true
                    }
                }
            }
        }

        val displayColumn = cachedLine.offsetAt(xInLine.coerceAtLeast(0f), localY, metrics.charWidth)
        val docColumn = cachedLine.displayToDocument(displayColumn).coerceIn(0, cachedLine.text.length)

        // Document link tap
        if (state.hasEventListeners && cachedLine.links.isNotEmpty()) {
            val canTrigger = linkClickMode == LinkClickMode.SingleTap || ctrlPressed
            if (canTrigger) {
                val hitLink = cachedLine.links.firstOrNull { it.range.contains(line, docColumn) }
                if (hitLink != null) {
                    state.emitEvent { LinkClick(hitLink) }
                    return true
                }
            }
        }

        // Diagnostic notification (does not consume the tap so the caret still moves)
        if (state.hasEventListeners) {
            val hitDiagnostic = state.diagnosticsAt(line, docColumn).firstOrNull()
            if (hitDiagnostic != null) {
                state.emitEvent { DiagnosticClick(hitDiagnostic) }
            }
        }
        return false
    }
}

private fun isPointInsideDisplayRange(
    cachedLine: CachedLine,
    tappedVisualLine: Int,
    xInLine: Float,
    charWidth: Float,
    displayStart: Int,
    displayEnd: Int,
    shrinkEdges: Boolean,
): Boolean {
    var hit = false
    cachedLine.forEachSegment(displayStart, displayEnd, charWidth) { visualLine, left, right ->
        if (hit || visualLine != tappedVisualLine) return@forEachSegment
        val inset = if (shrinkEdges) min(charWidth * 0.25f, (right - left) * 0.25f) else 0f
        if (xInLine > left + inset && xInLine < right - inset) {
            hit = true
        }
    }
    return hit
}
