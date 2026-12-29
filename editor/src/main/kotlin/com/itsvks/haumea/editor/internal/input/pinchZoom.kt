package com.itsvks.haumea.editor.internal.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.FontSizeChanged
import kotlin.math.abs

internal fun Modifier.editorPinchZoom(
    enabled: Boolean,
    state: EditorState,
    fontSize: TextUnit,
    minFontSize: TextUnit,
    maxFontSize: TextUnit,
    minZoom: Float,
    maxZoom: Float,
    getZoomFactor: () -> Float,
    onZoomFactorChange: (Float) -> Unit,
    onActivePinchScaleChange: (Float) -> Unit,
    pinchState: PinchState,
    pendingZoomAnchor: PendingZoomAnchor,
    gestureFlags: GestureFlags,
    onFontSizeChange: ((TextUnit) -> Unit)?,
): Modifier {
    if (!enabled) return this

    return pointerInput(state, fontSize, minZoom, maxZoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var started = false
            var cumulativeZoom = 1f
            var lastCentroid = Offset.Zero

            try {
                do {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }

                    if (pressedCount >= 2) {
                        val zoomDelta = event.calculateZoom()
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            lastCentroid = centroid
                        }
                        cumulativeZoom *= zoomDelta

                        if (!started && abs(cumulativeZoom - 1f) > 0.02f) {
                            started = true
                            gestureFlags.pinching = true

                            val lineHeight = state.lineHeightPx.coerceAtLeast(1f)
                            val textStartX = state.textStartXPx
                            val charWidth = state.charWidthPx.coerceAtLeast(1f)

                            pinchState.pivotX = lastCentroid.x
                            pinchState.pivotY = lastCentroid.y
                            pinchState.anchorRow = (state.scrollY + lastCentroid.y) / lineHeight
                            pinchState.anchorColumn = if (state.settings.wordWrap) 0f else {
                                (state.scrollX + (lastCentroid.x - textStartX).coerceAtLeast(0f)) / charWidth
                            }
                            state.dismissPopups()
                        }

                        if (started) {
                            val zoomFactor = getZoomFactor()
                            val minFactor = minZoom / zoomFactor
                            val maxFactor = maxZoom / zoomFactor
                            pinchState.pivotX = lastCentroid.x
                            pinchState.pivotY = lastCentroid.y
                            onActivePinchScaleChange(cumulativeZoom.coerceIn(minFactor, maxFactor))
                            event.changes.forEach { it.consume() }
                        }
                    } else if (started) {
                        event.changes.forEach { it.consume() }
                        break
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                if (started) {
                    val zoomFactor = getZoomFactor()
                    val rawZoom = (zoomFactor * cumulativeZoom.coerceIn(minZoom / zoomFactor, maxZoom / zoomFactor))
                        .coerceIn(minZoom, maxZoom)
                    val targetSp = (fontSize.value * rawZoom).coerceIn(minFontSize.value, maxFontSize.value)
                    val targetZoom = (targetSp / fontSize.value).coerceIn(minZoom, maxZoom)

                    if (abs(targetZoom - zoomFactor) > 0.005f) {
                        pendingZoomAnchor.active = true
                        pendingZoomAnchor.row = pinchState.anchorRow
                        pendingZoomAnchor.column = pinchState.anchorColumn
                        pendingZoomAnchor.pivotX = pinchState.pivotX
                        pendingZoomAnchor.pivotY = pinchState.pivotY
                        onZoomFactorChange(targetZoom)
                        onFontSizeChange?.invoke(targetSp.sp)
                        state.emitEvent { FontSizeChanged(targetSp) }
                    }

                    onActivePinchScaleChange(1f)
                    gestureFlags.pinching = false
                }
            }
        }
    }
}
