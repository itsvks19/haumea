package com.itsvks.haumea.editor.internal.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import com.itsvks.haumea.event.HoverExit
import com.itsvks.haumea.event.HoverRequest
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.text.TextPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

internal fun Modifier.editorHoverPointer(
    state: EditorState,
    metrics: EditorMetrics,
    hoverDwellMillis: Long,
    hoverScope: CoroutineScope,
    gestureFlags: GestureFlags,
    hitTester: HitTester,
): Modifier = pointerInput(
    state,
    metrics.gutterWidth,
    metrics.textStartX,
    metrics.lineHeight,
    hoverDwellMillis
) {
    var dwellJob: Job? = null

    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: continue
            if (change.type == PointerType.Touch) continue

            val position = change.position
            when (event.type) {
                PointerEventType.Enter, PointerEventType.Move -> {
                    dwellJob?.cancel()
                    val gutterShift = if (state.settings.pinLineNumbers || state.settings.wordWrap) {
                        0f
                    } else {
                        -state.scrollX
                    }

                    val gutterRight = metrics.gutterWidth + gutterShift
                    if (!state.hasEventListeners || position.x < gutterRight || gestureFlags.pinching) {
                        continue
                    }

                    dwellJob = hoverScope.launch {
                        delay(hoverDwellMillis.coerceAtLeast(0L).milliseconds)
                        if (!state.hasEventListeners) return@launch

                        val offset = hitTester.hitOffset(position)
                        val line = state.buffer.lineOf(offset)
                        val column = offset - state.buffer.lineStart(line)

                        state.emit(
                            HoverRequest(
                                position = TextPosition(line, column),
                                offset = offset,
                                screenPos = position,
                                source = HoverSource.Pointer,
                            ),
                        )
                    }
                }

                PointerEventType.Press, PointerEventType.Scroll -> dwellJob?.cancel()

                PointerEventType.Exit -> {
                    dwellJob?.cancel()
                    state.emitEvent { HoverExit }
                }

                else -> Unit
            }
        }
    }
}
