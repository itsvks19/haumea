package com.itsvks.haumea.editor.internal.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.computeScrollFromThumbTop
import com.itsvks.haumea.editor.internal.computeScrollFromThumbTopD
import com.itsvks.haumea.editor.internal.computeThumbGeometry
import com.itsvks.haumea.editor.internal.contentHeightPxD
import com.itsvks.haumea.editor.internal.contentWidthPx
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import com.itsvks.haumea.event.ScrollChanged
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import kotlin.math.abs
import kotlin.math.max

internal fun resolveOverviewTickLine(
    state: EditorState,
    tapY: Float,
    viewportHeight: Float,
    hitRadiusPx: Float,
): Int {
    if (viewportHeight <= 0f || state.lineCount <= 0) return -1

    val maxLine = (state.lineCount - 1).coerceAtLeast(0)
    val totalRows = state.visualIndex.total().coerceAtLeast(1).toFloat()

    var bestLine = -1
    var bestDistance = hitRadiusPx

    fun consider(line: Int) {
        val safeLine = line.coerceIn(0, maxLine)
        val y = (state.visualIndex.prefixSum(safeLine) / totalRows) * viewportHeight
        val distance = abs(y - tapY)
        if (distance <= bestDistance) {
            bestDistance = distance
            bestLine = safeLine
        }
    }

    // priority order: errors, other diagnostics, search matches, then VCS hunks
    val diagnostics = state.allDiagnostics()
    for ((val range, val severity) in diagnostics) {
        if (severity == DiagnosticSeverity.Error) consider(range.startLine)
    }
    if (bestLine >= 0) return bestLine

    for ((val range, val severity) in diagnostics) {
        if (severity != DiagnosticSeverity.Error) consider(range.startLine)
    }
    if (bestLine >= 0) return bestLine

    state.searchState.activeMatch?.let { consider(it.range.startLine) }
    for (match in state.searchState.matches) {
        consider(match.range.startLine)
    }
    if (bestLine >= 0) return bestLine

    for (hunk in state.vcsHunks) {
        consider(hunk.startLine)
    }
    return bestLine
}

internal fun Modifier.editorVerticalScrollbarDrag(
    enabled: Boolean,
    state: EditorState,
    metrics: EditorMetrics,
    gestureFlags: GestureFlags,
    onDraggingChange: (Boolean) -> Unit,
    onScrollTick: () -> Unit,
    overrideHitWidthPx: Float = 0f,
): Modifier {
    if (!enabled) return this
    val hitWidth = max(metrics.scrollbarHitWidth, overrideHitWidthPx)

    return pointerInput(state, metrics.lineHeight, hitWidth, metrics.scrollbarMinThumbPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed || gestureFlags.pinching) return@awaitEachGesture

            val viewportWidth = state.viewportWidth.toFloat()
            val viewportHeight = state.viewportHeight.toFloat()
            if (down.position.x < viewportWidth - hitWidth || viewportHeight <= 0f) {
                return@awaitEachGesture
            }

            val contentHeightD = state.contentHeightPxD(metrics.lineHeight, viewportHeight)
            val contentHeight = contentHeightD.toFloat()
            val hasOverviewTicks = state.allDiagnostics().isNotEmpty() ||
                    state.searchState.matches.isNotEmpty() ||
                    state.vcsHunks.isNotEmpty()

            val isScrollable = contentHeight > viewportHeight + 1f
            if (!isScrollable && !hasOverviewTicks) return@awaitEachGesture

            val tickRadiusPx = max(metrics.lineHeight * 0.65f, 16f)
            val geometry = if (isScrollable) {
                computeThumbGeometry(viewportHeight, contentHeight, state.scrollY, metrics.scrollbarMinThumbPx)
            } else null

            val onThumb = geometry != null && down.position.y in geometry.first..(geometry.first + geometry.second)

            down.consume()
            state.dismissPopups()

            if (!onThumb) {
                val tickLine = if (hasOverviewTicks) {
                    resolveOverviewTickLine(state, down.position.y, viewportHeight, tickRadiusPx)
                } else -1

                if (tickLine >= 0) {
                    state.goToPosition(line = tickLine, column = 0, oneBased = false, centerVertically = true)
                    onScrollTick()
                } else if (isScrollable) {
                    val totalRows = state.visualIndex.total().coerceAtLeast(1)
                    val ratio = (down.position.y / viewportHeight).coerceIn(0f, 1f)
                    val targetRow = (ratio * totalRows).toInt().coerceIn(0, totalRows - 1)
                    val targetLine = state.visualIndex.findLineAtRow(targetRow)
                    state.goToPosition(line = targetLine, column = 0, oneBased = false, centerVertically = true)
                    onScrollTick()
                }
                if (!isScrollable || geometry == null) return@awaitEachGesture
            }

            val [thumbTop, thumbSize] = geometry

            // grab relative offset on the thumb, or switch to centered drag only past touchSlop
            val grabOffset = if (onThumb) down.position.y - thumbTop else thumbSize * 0.5f
            val touchSlop = viewConfiguration.touchSlop
            var scrubbing = onThumb
            if (scrubbing) {
                gestureFlags.draggingScrollbar = true
                onDraggingChange(true)
            }

            fun scrubTo(yPos: Float) {
                val targetTop = yPos - grabOffset
                state.setScrollYD(computeScrollFromThumbTopD(targetTop, viewportHeight, contentHeightD, thumbSize))
                onScrollTick()
                if (state.hasEventListeners) {
                    val row = (state.scrollYD / metrics.lineHeight.coerceAtLeast(1f).toDouble()).toInt().coerceAtLeast(0)
                    state.emit(ScrollChanged(state.scrollX, state.scrollY, state.visualIndex.findLineAtRow(row)))
                }
            }

            if (onThumb) scrubTo(down.position.y)
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    change.consume()
                    if (!scrubbing && abs(change.position.y - down.position.y) > touchSlop) {
                        scrubbing = true
                        gestureFlags.draggingScrollbar = true
                        onDraggingChange(true)
                    }
                    if (scrubbing) scrubTo(change.position.y)
                }
            } finally {
                if (scrubbing) {
                    gestureFlags.draggingScrollbar = false
                    onDraggingChange(false)
                }
            }
        }
    }
}

internal fun Modifier.editorHorizontalScrollbarDrag(
    enabled: Boolean,
    wordWrap: Boolean,
    state: EditorState,
    metrics: EditorMetrics,
    gestureFlags: GestureFlags,
    onDraggingChange: (Boolean) -> Unit,
    onScrollTick: () -> Unit,
    rightReservePx: Float = 0f,
): Modifier {
    if (!enabled || wordWrap) return this

    return pointerInput(
        state,
        metrics.charWidth,
        metrics.scrollbarHitWidth,
        metrics.scrollbarMinThumbPx,
        rightReservePx,
    ) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed || gestureFlags.pinching || gestureFlags.draggingScrollbar) {
                return@awaitEachGesture
            }

            val viewportWidth = state.viewportWidth.toFloat()
            val viewportHeight = state.viewportHeight.toFloat()
            if (viewportHeight <= 0f || down.position.y < viewportHeight - metrics.scrollbarHitWidth) {
                return@awaitEachGesture
            }

            val visibleGutterRight = (metrics.gutterWidth + if (state.settings.pinLineNumbers) 0f else -state.scrollX)
                .coerceAtLeast(0f)

            val trackRight = (viewportWidth - rightReservePx).coerceAtLeast(visibleGutterRight + 1f)
            if (down.position.x !in visibleGutterRight..trackRight) {
                return@awaitEachGesture
            }

            val codeWidth = (trackRight - visibleGutterRight).coerceAtLeast(1f)
            val contentWidth = state.contentWidthPx(metrics.charWidth)

            val [thumbLeft, thumbWidth] = computeThumbGeometry(
                viewportPx = codeWidth,
                contentPx = contentWidth,
                scrollPx = state.scrollX,
                minThumbPx = metrics.scrollbarMinThumbPx
            ) ?: return@awaitEachGesture

            val touchLocalX = down.position.x - visibleGutterRight
            val onThumb = touchLocalX in thumbLeft..(thumbLeft + thumbWidth)
            down.consume()
            state.dismissPopups()

            val grabOffset = if (onThumb) touchLocalX - thumbLeft else thumbWidth * 0.5f
            val touchSlop = viewConfiguration.touchSlop
            var scrubbing = onThumb
            if (scrubbing) {
                gestureFlags.draggingScrollbar = true
                onDraggingChange(true)
            }

            fun scrubTo(xPos: Float) {
                val targetLeft = (xPos - visibleGutterRight) - grabOffset
                state.scrollX = computeScrollFromThumbTop(targetLeft, codeWidth, contentWidth, thumbWidth)
                onScrollTick()
                if (state.hasEventListeners) {
                    val row = (state.scrollY / metrics.lineHeight.coerceAtLeast(1f)).toInt().coerceAtLeast(0)
                    state.emit(ScrollChanged(state.scrollX, state.scrollY, state.visualIndex.findLineAtRow(row)))
                }
            }

            if (onThumb) scrubTo(down.position.x)
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        if (!scrubbing) scrubTo(change.position.x)
                        break
                    }
                    change.consume()
                    if (!scrubbing && abs(change.position.x - down.position.x) > touchSlop) {
                        scrubbing = true
                        gestureFlags.draggingScrollbar = true
                        onDraggingChange(true)
                    }
                    if (scrubbing) scrubTo(change.position.x)
                }
            } finally {
                if (scrubbing) {
                    gestureFlags.draggingScrollbar = false
                    onDraggingChange(false)
                }
            }
        }
    }
}
