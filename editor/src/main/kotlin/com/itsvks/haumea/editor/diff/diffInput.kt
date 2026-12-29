package com.itsvks.haumea.editor.diff

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

internal fun Modifier.diffCanvasKeyCommands(
    state: DiffState,
    lineHeight: Float,
    isSplit: Boolean,
    onCopy: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val hasModifier = event.isCtrlPressed || event.isMetaPressed
    when {
        event.key == Key.F7 && event.isShiftPressed -> {
            state.previousHunk(lineHeight, isSplit); true
        }

        event.key == Key.F7 -> {
            state.nextHunk(lineHeight, isSplit); true
        }

        hasModifier && event.key == Key.F -> {
            state.openDiffFind(); true
        }

        hasModifier && (event.key == Key.Equals || event.key == Key.NumPadAdd) -> {
            state.setZoom(state.zoomFactor + 0.1f); true
        }

        hasModifier && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> {
            state.setZoom(state.zoomFactor - 0.1f); true
        }

        hasModifier && (event.key == Key.Zero || event.key == Key.NumPad0) -> {
            state.resetZoom(); true
        }

        hasModifier && event.key == Key.Z && event.isShiftPressed -> {
            state.redo(); true
        }

        hasModifier && event.key == Key.Z -> {
            state.undo(); true
        }

        hasModifier && event.key == Key.Y -> {
            state.redo(); true
        }

        hasModifier && event.key == Key.C && state.hasSelection -> {
            onCopy(); true
        }

        event.key == Key.Escape -> {
            when {
                state.hasSelection -> {
                    state.clearSelection(); true
                }

                state.showFindBar -> {
                    state.clearDiffFind(); true
                }

                else -> false
            }
        }

        else -> false
    }
}

internal fun Modifier.diffCanvasScroll(
    verticalScroll: ScrollableState,
    horizontalScroll: ScrollableState,
    verticalFling: FlingBehavior,
    horizontalFling: FlingBehavior,
    pinching: Boolean,
    draggingVerticalScrollbar: Boolean,
    draggingHorizontalScrollbar: Boolean,
    wordWrap: Boolean,
): Modifier = scrollable(
    verticalScroll,
    Orientation.Vertical,
    reverseDirection = true,
    flingBehavior = verticalFling,
    enabled = !pinching && !draggingVerticalScrollbar && !draggingHorizontalScrollbar,
).scrollable(
    horizontalScroll,
    Orientation.Horizontal,
    reverseDirection = true,
    flingBehavior = horizontalFling,
    enabled = !pinching && !wordWrap && !draggingVerticalScrollbar && !draggingHorizontalScrollbar,
)
