package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.input.PinchState
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.cursor.CursorMovementMode
import com.itsvks.haumea.style.cursor.CursorOptions
import com.itsvks.haumea.style.cursor.CursorStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal fun DrawScope.drawEditorCarets(
    state: EditorState,
    colors: EditorColors,
    metrics: EditorMetrics,
    measurer: TextMeasurer,
    cursorOptions: CursorOptions,
    pinchState: PinchState,
    stickyClipTop: StickyClipTop,
    focused: Boolean,
    zoom: Float,
    motion: CaretMotion? = null,
) {
    if (!focused && !cursorOptions.showWhenUnfocused) return

    val version = state.version
    val foldVersion = state.foldVersion
    val textVersion = state.textVersion
    val docCursor = (if (state.isVimEnabled && state.vimVisualCaretOffset >= 0) {
        state.vimVisualCaretOffset
    } else {
        state.cursor
    }).coerceIn(0, state.length)
    val lineHeight = metrics.lineHeight * zoom
    val charWidth = metrics.charWidth * zoom
    val gutterWidth = metrics.gutterWidth * zoom
    val textStartX = metrics.textStartX * zoom
    val [scrollY, scrollX] = resolveFrameViewport(state, metrics, pinchState, zoom, size.height)
    val gutterOffsetX = if (state.settings.pinLineNumbers || state.settings.wordWrap) 0f else -scrollX
    val visibleGutterRight = (gutterWidth + gutterOffsetX).coerceAtLeast(0f)
    val extraCursors = state.extraCursors
    val baseWidth = cursorOptions.width.toPx() * zoom
    val radiusPx = cursorOptions.cornerRadius.toPx() * zoom
    val verticalPadding = (cursorOptions.verticalPadding.toPx() * zoom).coerceIn(0f, lineHeight * 0.35f)
    val cornerRadius = CornerRadius(radiusPx, radiusPx)

    val snapForTextEdit = !cursorOptions.smoothWhileTyping &&
            motion != null &&
            motion.lastTextVersion >= 0 &&
            motion.lastTextVersion != textVersion

    val useMotion = motion != null &&
            motion.active &&
            !snapForTextEdit &&
            cursorOptions.smoothMovement &&
            cursorOptions.movementMode != CursorMovementMode.Instant

    fun drawCaretAt(rawOffset: Int, isPrimary: Boolean) {
        val safeOffset = rawOffset.coerceIn(0, state.length)
        val caretLine = state.buffer.lineOf(safeOffset)
        if (!isPrimary && state.isLineHidden(caretLine)) return

        var cachedLine = state.cachedLine(caretLine)
        if (cachedLine == null) {
            state.prefetch(caretLine, caretLine, measurer, metrics.style, anchorLine = caretLine)
            cachedLine = state.cachedLine(caretLine)
            if (cachedLine == null && (!isPrimary || !useMotion)) return
        }

        val layout = cachedLine?.layout
        val maxOffset = layout?.layoutInput?.text?.length ?: cachedLine?.text?.length ?: 0
        val displayColumn = if (cachedLine != null) {
            val lineStart = state.buffer.lineStart(caretLine)
            val docColumn = (safeOffset - lineStart).coerceIn(0, cachedLine.text.length)
            cachedLine.documentToDisplay(docColumn)
        } else 0

        val isRtlCaret = layout != null &&
                !cachedLine.isFastMono &&
                maxOffset > 0 &&
                layout.getBidiRunDirection(displayColumn.coerceIn(0, maxOffset - 1)) == ResolvedTextDirection.Rtl

        val caretX: Float
        val lineTopY: Float
        val boxLeftX: Float
        val boxWidth: Float

        if (isPrimary && useMotion) {
            val motionX = textStartX + motion.x.value * zoom - scrollX
            val motionY = motion.y.value * zoom - scrollY
            if (motionY + lineHeight < 0f || motionY > size.height) return

            caretX = motionX
            lineTopY = motionY
            boxLeftX = motionX
            boxWidth = max(2f, motion.width.value * zoom)
        } else {
            val resolvedLine = cachedLine ?: return
            if (state.isLineHidden(caretLine)) return

            val leftX = resolvedLine.cursorLeft(displayColumn, metrics.charWidth)
            val visualLine = resolvedLine.visualLineOf(displayColumn)
            val extraTopRows = state.topExtraLineCount(caretLine)

            val scrollYD = if (zoom == 1f) state.scrollYD else scrollY.toDouble()
            lineTopY =
                ((state.visualIndex.prefixSum(caretLine) + extraTopRows).toDouble() * lineHeight.toDouble() - scrollYD + visualLine.toDouble() * lineHeight.toDouble()).toFloat()
            if (lineTopY + lineHeight < 0f || lineTopY > size.height) return

            caretX = textStartX + leftX * zoom - scrollX

            val glyphRect = if (layout != null &&
                cursorOptions.style != CursorStyle.Line &&
                !resolvedLine.isFastMono &&
                displayColumn in 0 until maxOffset
            ) {
                layout.getBoundingBox(displayColumn)
            } else null

            boxLeftX = if (glyphRect != null) {
                textStartX + min(glyphRect.left, glyphRect.right) * zoom - scrollX
            } else caretX

            boxWidth = if (glyphRect != null) {
                max(2f, abs(glyphRect.width) * zoom)
            } else max(2f, charWidth)
        }

        when (cursorOptions.style) {
            CursorStyle.Line -> {
                val stemWidth = max(1f, baseWidth)
                drawRoundRect(
                    color = colors.cursor,
                    topLeft = Offset(caretX, lineTopY + verticalPadding),
                    size = Size(stemWidth, max(1f, lineHeight - verticalPadding * 2)),
                    cornerRadius = cornerRadius,
                )
                // left-pointing top flag when the caret sits inside an RTL run
                if (isRtlCaret) {
                    val flagWidth = max(3f, stemWidth * 2.2f)
                    val flagHeight = max(1.5f, stemWidth * 0.9f)
                    drawRect(
                        color = colors.cursor,
                        topLeft = Offset(caretX - flagWidth + stemWidth, lineTopY + verticalPadding),
                        size = Size(flagWidth, flagHeight),
                    )
                }
            }

            CursorStyle.Block -> drawRoundRect(
                color = colors.cursor.copy(alpha = colors.cursor.alpha * 0.38f),
                topLeft = Offset(boxLeftX, lineTopY + verticalPadding),
                size = Size(boxWidth, max(1f, lineHeight - verticalPadding * 2)),
                cornerRadius = cornerRadius,
            )

            CursorStyle.Underline -> {
                val underlineHeight = max(1.5f, baseWidth)
                drawRoundRect(
                    color = colors.cursor,
                    topLeft = Offset(boxLeftX, lineTopY + lineHeight - verticalPadding - underlineHeight),
                    size = Size(boxWidth, underlineHeight),
                    cornerRadius = cornerRadius,
                )
            }
        }
    }

    clipRect(
        left = visibleGutterRight,
        top = stickyClipTop.height.floatValue.coerceAtLeast(0f),
        right = size.width,
        bottom = size.height,
    ) {
        drawCaretAt(docCursor, isPrimary = true)
        for (extraCursor in extraCursors) {
            drawCaretAt(extraCursor.cursor, isPrimary = false)
        }
    }

    //do not remove this line!!!
    if (version == Int.MIN_VALUE || foldVersion == Int.MIN_VALUE) return
}
