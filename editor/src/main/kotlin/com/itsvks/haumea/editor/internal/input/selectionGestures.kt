package com.itsvks.haumea.editor.internal.input

import android.os.Build
import android.widget.Magnifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.SoftwareKeyboardController
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.LinkClickMode
import com.itsvks.haumea.editor.internal.computeEdgeAutoScrollDelta
import com.itsvks.haumea.editor.internal.maxScrollXPx
import com.itsvks.haumea.editor.internal.maxScrollYPxD
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import com.itsvks.haumea.editor.internal.selectColumnBoxImpl
import com.itsvks.haumea.event.DoubleTap
import com.itsvks.haumea.event.GutterIconLongClick
import com.itsvks.haumea.event.GutterLongClick
import com.itsvks.haumea.event.LinkLongClick
import com.itsvks.haumea.event.LongPress
import com.itsvks.haumea.event.Tap
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterSlot
import com.itsvks.haumea.text.TextPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal fun Modifier.editorSelectionHandleDrag(
    state: EditorState,
    metrics: EditorMetrics,
    gestureFlags: GestureFlags,
    magnifier: Magnifier?,
    editorWindowOrigin: WindowOrigin,
    hoverScope: CoroutineScope,
    hitTester: HitTester,
    onScrollTick: () -> Unit,
): Modifier = pointerInput(
    state,
    metrics.gutterWidth,
    metrics.textStartX,
    metrics.lineHeight,
    metrics.handleRadius,
    metrics.handleHitRadius,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed || gestureFlags.pinching || gestureFlags.draggingScrollbar || !state.hasSelection) {
            return@awaitEachGesture
        }

        val lineHeight = metrics.lineHeight
        val handleRadius = metrics.handleRadius
        val startPos = state.screenPositionForDocumentOffset(state.selStart)
        val endPos = state.screenPositionForDocumentOffset(state.selEnd)
        val minHandleY = lineHeight - handleRadius * 0.2f

        val startCenter = startPos?.takeIf {
            it.x >= metrics.gutterWidth - handleRadius && down.position.y >= it.y + minHandleY
        }?.let {
            Offset(it.x - handleRadius, it.y + lineHeight + handleRadius)
        }
        val endCenter = endPos?.takeIf {
            it.x >= metrics.gutterWidth - handleRadius && down.position.y >= it.y + minHandleY
        }?.let {
            Offset(it.x + handleRadius, it.y + lineHeight + handleRadius)
        }

        val startDistance = startCenter?.let { (down.position - it).getDistance() } ?: Float.MAX_VALUE
        val endDistance = endCenter?.let { (down.position - it).getDistance() } ?: Float.MAX_VALUE
        val draggingStart = when {
            startDistance <= metrics.handleHitRadius && startDistance <= endDistance -> true
            endDistance <= metrics.handleHitRadius -> false
            else -> return@awaitEachGesture
        }

        down.consume()
        gestureFlags.draggingHandle = true
        state.dismissTextMenu()

        val fixedOffset = if (draggingStart) state.selEnd else state.selStart
        val liftY = handleRadius + lineHeight * 0.5f
        var lastPosition = down.position
        var loupeShown = false
        var needsMagnifierUpdate = false

        fun showLoupe(localTarget: Offset) {
            val mag = magnifier ?: return
            val viewportWidth = state.viewportWidth.toFloat()
            val viewportHeight = state.viewportHeight.toFloat()
            if (viewportWidth <= 0f || viewportHeight <= 0f) return
            val minX = if (viewportWidth > metrics.textStartX) metrics.textStartX else 0f
            val screenX = editorWindowOrigin.position.x + localTarget.x.coerceIn(minX, viewportWidth)
            val screenY = editorWindowOrigin.position.y + localTarget.y.coerceIn(0f, viewportHeight)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val halfWidth = mag.width * 0.5f
                val halfHeight = mag.height * 0.5f
                val verticalOffset = mag.defaultVerticalSourceToMagnifierOffset.toFloat()
                val aboveY = screenY + verticalOffset
                val topBound = editorWindowOrigin.position.y + halfHeight
                val belowOffset = maxOf(-verticalOffset, lineHeight * 0.5f + handleRadius * 2f + halfHeight)
                val bottomBound = editorWindowOrigin.position.y + viewportHeight - halfHeight
                val magnifierY = if (aboveY < topBound) {
                    (screenY + belowOffset).coerceAtMost(maxOf(topBound, bottomBound))
                } else {
                    aboveY
                }
                val minMagX = editorWindowOrigin.position.x + halfWidth
                val maxMagX = maxOf(minMagX, editorWindowOrigin.position.x + viewportWidth - halfWidth)
                val magnifierX = screenX.coerceIn(minMagX, maxMagX)
                mag.show(screenX, screenY, magnifierX, magnifierY)
            } else {
                mag.show(screenX, screenY)
            }
            loupeShown = true
        }

        showLoupe(Offset(lastPosition.x, lastPosition.y - liftY))

        val autoScrollJob = hoverScope.launch {
            while (isActive && gestureFlags.draggingHandle) {
                withFrameNanos {
                    // refresh the loupe on the frame after scrolling draws to the surface
                    if (needsMagnifierUpdate) {
                        needsMagnifierUpdate = false
                        if (magnifier != null) {
                            if (loupeShown) magnifier.update() else showLoupe(
                                Offset(
                                    lastPosition.x,
                                    lastPosition.y - liftY
                                )
                            )
                        }
                    }

                    val viewportHeight = state.viewportHeight.toFloat()
                    val viewportWidth = state.viewportWidth.toFloat()
                    val targetY = lastPosition.y - liftY
                    val deltaY = computeEdgeAutoScrollDelta(
                        posPx = targetY,
                        edgeStartPx = 0f,
                        edgeEndPx = viewportHeight,
                        zonePx = metrics.edgeZonePx,
                        maxSpeedPx = metrics.maxAutoScrollPxPerFrame,
                    )
                    val deltaX = if (state.settings.wordWrap) 0f else computeEdgeAutoScrollDelta(
                        posPx = lastPosition.x,
                        edgeStartPx = metrics.textStartX,
                        edgeEndPx = viewportWidth,
                        zonePx = metrics.edgeZonePx * 0.65f,
                        maxSpeedPx = metrics.maxAutoScrollPxPerFrame,
                    )
                    if (deltaY != 0f || deltaX != 0f) {
                        var scrolled = false
                        if (deltaY != 0f) {
                            val maxY = state.maxScrollYPxD(lineHeight, viewportHeight)
                            val oldY = state.scrollYD
                            state.setScrollYD((oldY + deltaY.toDouble()).coerceIn(0.0, maxY))
                            if (state.scrollYD != oldY) scrolled = true
                        }
                        if (deltaX != 0f) {
                            val maxX = state.maxScrollXPx(metrics.charWidth, viewportWidth - metrics.textStartX)
                            val oldX = state.scrollX
                            state.scrollX = (oldX + deltaX).coerceIn(0f, maxX)
                            if (state.scrollX != oldX) scrolled = true
                        }

                        if (scrolled) {
                            onScrollTick()
                            val target = Offset(lastPosition.x, lastPosition.y - liftY)
                            state.selectRange(fixedOffset, hitTester.hitOffset(target), reveal = false)
                            needsMagnifierUpdate = true
                        }
                    }
                }
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    change.consume()
                    break
                }

                change.consume()
                lastPosition = change.position
                val target = Offset(lastPosition.x, lastPosition.y - liftY)
                state.selectRange(fixedOffset, hitTester.hitOffset(target), reveal = false)
                showLoupe(target)
            }
        } finally {
            autoScrollJob.cancel()
            magnifier?.dismiss()
            gestureFlags.draggingHandle = false
            if (state.hasSelection) {
                state.showTextMenu()
            }
        }
    }
}

internal fun Modifier.editorTapAndLongPress(
    state: EditorState,
    metrics: EditorMetrics,
    linkClickMode: LinkClickMode,
    gestureFlags: GestureFlags,
    focus: FocusRequester,
    keyboard: SoftwareKeyboardController?,
    hitTester: HitTester,
): Modifier = pointerInput(
    state,
    metrics.gutterWidth,
    metrics.textStartX,
    metrics.lineHeight,
    metrics.hasFolds,
    linkClickMode
) {
    val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis
    val longPressMs = viewConfiguration.longPressTimeoutMillis
    val doubleTapSlop = viewConfiguration.touchSlop * 4

    var lastTapAt = 0L
    var lastTapPosition = Offset.Zero
    var tapCount = 0

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed || gestureFlags.draggingHandle || gestureFlags.draggingScrollbar || gestureFlags.pinching) {
            return@awaitEachGesture
        }
        gestureFlags.longPressHandled = false
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture

        // do not treat finger release after a long press, handle drag, or pinch zoom as a tap
        if (gestureFlags.draggingHandle ||
            gestureFlags.pinching ||
            gestureFlags.longPressHandled ||
            up.uptimeMillis - down.uptimeMillis >= longPressMs
        ) {
            lastTapAt = 0L
            tapCount = 0
            return@awaitEachGesture
        }

        if (hitTester.handleSpecialTap(up.position, gestureFlags.ctrlHeld)) {
            lastTapAt = 0L
            tapCount = 0
            return@awaitEachGesture
        }

        focus.requestFocus()
        state.dismissPopups()

        val offset = hitTester.hitOffset(up.position)

        val chained = lastTapAt != 0L &&
                up.uptimeMillis - lastTapAt <= doubleTapMs &&
                (up.position - lastTapPosition).getDistance() <= doubleTapSlop

        tapCount = if (chained && !gestureFlags.altHeld) (tapCount % 3) + 1 else 1

        when {
            tapCount == 3 -> {
                state.selectLineAt(offset)
                if (state.hasSelection) state.showTextMenu()
                lastTapAt = 0L
                tapCount = 0
            }

            tapCount == 2 -> {
                state.selectWordAt(offset)
                if (state.hasSelection) state.showTextMenu()

                if (state.hasEventListeners) {
                    val line = state.buffer.lineOf(offset)
                    val column = offset - state.buffer.lineStart(line)
                    state.emit(DoubleTap(TextPosition(line, column), offset, up.position))
                }
                lastTapAt = up.uptimeMillis
                lastTapPosition = up.position
            }

            gestureFlags.altHeld -> {
                if (!state.readOnly) keyboard?.show()
                state.addCursor(offset)

                if (state.hasEventListeners) {
                    val line = state.buffer.lineOf(offset)
                    val column = offset - state.buffer.lineStart(line)
                    state.emit(Tap(TextPosition(line, column), offset, up.position))
                }
                lastTapAt = 0L
                tapCount = 0
            }

            else -> {
                if (!state.readOnly) keyboard?.show()
                state.moveCursorTo(offset)
                if (state.isVimEnabled) state.vimEngine.clampCursorForCurrentMode()

                if (state.hasEventListeners) {
                    val line = state.buffer.lineOf(offset)
                    val column = offset - state.buffer.lineStart(line)
                    state.emit(Tap(TextPosition(line, column), offset, up.position))
                }

                lastTapAt = up.uptimeMillis
                lastTapPosition = up.position
            }
        }
    }
}.pointerInput(state, metrics.gutterWidth, metrics.textStartX, metrics.lineHeight, linkClickMode) {
    var activeLinkPress = false
    var dragStarted = false

    detectDragGesturesAfterLongPress(
        onDragStart = { position ->
            if (gestureFlags.draggingHandle || gestureFlags.pinching) {
                return@detectDragGesturesAfterLongPress
            }

            val gutterShift = if (state.settings.pinLineNumbers || state.settings.wordWrap) {
                0f
            } else {
                -state.scrollX
            }

            val gutterRight = metrics.gutterWidth + gutterShift

            if (position.x < gutterRight) {
                gestureFlags.longPressHandled = true
                activeLinkPress = false
                dragStarted = false

                val stickyLine = hitTester.stickyLineAtY(position.y)
                val line = if (stickyLine >= 0) stickyLine else hitTester.lineAtY(position.y)
                val slot = hitTester.classifyGutterSlot(position.x - gutterShift)
                val marker = hitTester.markerForSlot(line, slot)

                if (
                    marker != null &&
                    (slot == GutterSlot.Icon || (slot == GutterSlot.LineNumber && marker.icon is GutterIcon.Breakpoint))
                ) {
                    state.emitEvent { GutterIconLongClick(line, marker) }
                }

                state.emitEvent { GutterLongClick(line, slot, marker) }
                return@detectDragGesturesAfterLongPress
            }

            gestureFlags.longPressHandled = true
            dragStarted = true

            if (linkClickMode == LinkClickMode.LongPress) {
                val hitLink = hitTester.linkAt(position)

                if (hitLink != null) {
                    state.dismissPopups()
                    state.showLinkMenu(
                        link = hitLink,
                        anchor = position,
                        anchorLine = hitLink.range.startLine,
                        anchorCol = hitLink.range.startColumn,
                    )
                    state.emitEvent { LinkLongClick(hitLink) }
                    activeLinkPress = true
                    return@detectDragGesturesAfterLongPress
                }
            }

            activeLinkPress = false
            state.dismissPopups()
            val offset = hitTester.hitOffset(position)

            if (state.hasEventListeners) {
                val line = state.buffer.lineOf(offset)
                val column = offset - state.buffer.lineStart(line)
                state.emit(LongPress(TextPosition(line, column), offset, position))
            }

            state.selectWordAt(offset)

            if (!state.hasSelection) {
                state.moveCursorTo(offset)
            }
        },
        onDrag = { change, _ ->
            if (!activeLinkPress && !gestureFlags.draggingHandle) {
                state.dismissTextMenu()
                state.moveCursorTo(hitTester.hitOffset(change.position), extend = true)
            }
        },
        onDragEnd = {
            if (dragStarted && !activeLinkPress) {
                state.showTextMenu()
            }
            activeLinkPress = false
            dragStarted = false
        },
        onDragCancel = {
            activeLinkPress = false
            dragStarted = false
        },
    )
}

/**
 * Turns `Alt`+drag (or single-finger drag when [EditorState.columnSelectionMode] is enabled)
 * outside the gutter into a rectangular column selection.
 */
internal fun Modifier.editorColumnBoxDrag(
    state: EditorState,
    metrics: EditorMetrics,
    gestureFlags: GestureFlags,
    hitTester: HitTester,
    focus: FocusRequester,
): Modifier = pointerInput(
    state,
    metrics.gutterWidth,
    metrics.textStartX,
    metrics.charWidth,
    metrics.lineHeight
) {
    val touchSlop = viewConfiguration.touchSlop

    fun columnAt(position: Offset): Int {
        val scrollX = if (state.settings.wordWrap) 0f else state.scrollX
        val localX = position.x - (metrics.textStartX - scrollX)
        return if (metrics.charWidth > 0f) (localX / metrics.charWidth).toInt().coerceAtLeast(0) else 0
    }

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val activeMode = gestureFlags.altHeld || state.columnSelectionMode

        if (!activeMode || gestureFlags.pinching || gestureFlags.draggingHandle || gestureFlags.draggingScrollbar) {
            return@awaitEachGesture
        }

        val gutterShift = if (state.settings.pinLineNumbers || state.settings.wordWrap) 0f else -state.scrollX
        if (down.position.x < metrics.gutterWidth + gutterShift) return@awaitEachGesture

        val startLine = hitTester.lineAtY(down.position.y)
        val startColumn = columnAt(down.position)
        val startedFromTouchMode = state.columnSelectionMode
        var started = false

        try {
            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break

                if (!started) {
                    if ((change.position - down.position).getDistance() < touchSlop) continue
                    started = true
                    gestureFlags.longPressHandled = true
                    focus.requestFocus()
                    state.dismissPopups()
                }

                change.consume()
                val currentLine = hitTester.lineAtY(change.position.y)
                val currentColumn = columnAt(change.position)

                state.selectColumnBoxImpl(
                    startLine = startLine,
                    startCol = startColumn,
                    endLine = currentLine,
                    endCol = currentColumn,
                    skipShortLines = false,
                    reveal = false,
                )
            }
        } finally {
            if (started) {
                if (startedFromTouchMode) state.setColumnSelectionMode(false)
                if (state.hasSelection) state.showTextMenu()
            }
        }
    }
}
