package com.itsvks.haumea.editor.internal.rendering

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.contentWidthPx
import com.itsvks.haumea.editor.internal.input.PinchState
import com.itsvks.haumea.editor.internal.maxScrollYPx

internal fun resolveFrameViewport(
    state: EditorState,
    metrics: EditorMetrics,
    pinchState: PinchState,
    zoom: Float,
    viewportHeight: Float,
): Pair<Float, Float> {
    val drawLineHeight = metrics.lineHeight * zoom
    val drawCharWidth = metrics.charWidth * zoom
    val drawTextStartX = metrics.textStartX * zoom

    val scrollY = if (zoom != 1f) {
        val maxY = state.maxScrollYPx(drawLineHeight, viewportHeight)
        (pinchState.anchorRow * drawLineHeight - pinchState.pivotY).coerceIn(0f, maxY)
    } else {
        state.scrollY
    }

    val scrollX = when {
        state.settings.wordWrap -> 0f
        zoom != 1f -> {
            val anchorX = pinchState.anchorColumn * drawCharWidth
            val pivotOffsetX = (pinchState.pivotX - drawTextStartX).coerceAtLeast(0f)
            val scaledContentWidth = state.contentWidthPx(metrics.charWidth) * zoom
            val maxX = (scaledContentWidth - (state.viewportWidth - drawTextStartX)).coerceAtLeast(0f)
            (anchorX - pivotOffsetX).coerceIn(0f, maxX)
        }

        else -> state.scrollX
    }

    return scrollY to scrollX
}
