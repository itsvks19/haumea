package com.itsvks.haumea.editor.internal.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.editor.internal.rendering.CaretMotion
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import com.itsvks.haumea.style.cursor.CursorBlinking
import com.itsvks.haumea.style.cursor.CursorEasing
import com.itsvks.haumea.style.cursor.CursorMovementMode
import com.itsvks.haumea.style.cursor.CursorOptions
import com.itsvks.haumea.style.cursor.CursorStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun CaretBlinkEffect(
    focused: Boolean,
    state: EditorState,
    cursorOptions: CursorOptions,
    caretAlpha: Animatable<Float, AnimationVector1D>,
) {
    LaunchedEffect(
        focused,
        state,
        cursorOptions.blinking,
        cursorOptions.blinkIntervalMs,
        cursorOptions.fadeDurationMs,
        cursorOptions.showWhenUnfocused,
    ) {
        if (!focused) {
            caretAlpha.snapTo(if (cursorOptions.showWhenUnfocused) 0.35f else 0f)
            return@LaunchedEffect
        }

        val smoothEase = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)
        val interval = cursorOptions.blinkIntervalMs.coerceAtLeast(100L)
        val fadeMs = cursorOptions.fadeDurationMs.coerceAtLeast(0)

        snapshotFlow { state.revealTick }.collectLatest {
            state.caretOn = true
            caretAlpha.snapTo(1f)
            when (cursorOptions.blinking) {
                CursorBlinking.Solid -> Unit

                CursorBlinking.Blink -> {
                    while (true) {
                        delay(interval.milliseconds)
                        caretAlpha.snapTo(0f)
                        delay(interval.milliseconds)
                        caretAlpha.snapTo(1f)
                    }
                }

                CursorBlinking.Smooth -> {
                    val holdOff = (interval * 0.4f).toLong().coerceIn(100L, 260L)
                    while (true) {
                        delay(interval.milliseconds)
                        if (fadeMs > 0) {
                            caretAlpha.animateTo(0f, tween(fadeMs, easing = smoothEase))
                        } else {
                            caretAlpha.snapTo(0f)
                        }
                        delay(holdOff.milliseconds)
                        if (fadeMs > 0) {
                            caretAlpha.animateTo(1f, tween(fadeMs, easing = smoothEase))
                        } else {
                            caretAlpha.snapTo(1f)
                        }
                    }
                }

                CursorBlinking.Phase -> {
                    val phaseMs = interval.coerceAtLeast(350L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    while (true) {
                        caretAlpha.animateTo(0.12f, tween(phaseMs, easing = smoothEase))
                        caretAlpha.animateTo(1f, tween(phaseMs, easing = smoothEase))
                    }
                }
            }
        }
    }
}

/**
 * Keeps the caret scrolled into view after edits or cursor movement, accounting for word wrap and
 * folds.
 */
@Composable
internal fun CaretRevealEffect(
    state: EditorState,
    measurer: TextMeasurer,
    style: TextStyle,
) {
    val latestStyle = remember {
        object {
            var value = style
        }
    }.also { it.value = style }

    LaunchedEffect(state) {
        var lastTick = state.revealTick

        snapshotFlow { state.revealTick }.collect { tick ->
            if (tick == lastTick) return@collect
            lastTick = tick

            val lineHeight = state.lineHeightPx.coerceAtLeast(1f)
            val textStartX = state.textStartXPx
            val charWidth = state.charWidthPx.coerceAtLeast(1f)
            val cursor = state.cursor
            val line = state.buffer.lineOf(cursor)
            state.revealLine(line)

            if (state.viewportWidth > 0 && state.settings.wordWrap) {
                val wrapWidth = (state.viewportWidth - textStartX - charWidth * 0.6f).toInt().coerceAtLeast(1)
                if (wrapWidth != state.wrapWidthPx) {
                    state.wrapWidthPx = wrapWidth
                    state.invalidateLayouts()
                }
            }

            state.prefetch(line, line, measurer, latestStyle.value)
            state.refreshSelectionInfo()

            val cachedLine = state.cachedLine(line)
            val rowStart = state.visualIndex.prefixSum(line)
            val extraTopRows = state.topExtraLineCount(line)
            val subRow = if (cachedLine != null && state.settings.wordWrap && cachedLine.visualLines > 1) {
                val displayColumn = cachedLine.documentToDisplay(
                    documentColumn = (cursor - state.buffer.lineStart(line)).coerceIn(0, cachedLine.text.length),
                )
                cachedLine.visualLineOf(displayColumn)
            } else 0

            val top = (rowStart + extraTopRows + subRow).toDouble() * lineHeight.toDouble()
            if (top < state.scrollYD) {
                state.setScrollYD(top)
            } else if (top + lineHeight > state.scrollYD + state.viewportHeight) {
                state.setScrollYD(top + lineHeight - state.viewportHeight)
            }

            if (cachedLine != null) {
                val displayColumn = cachedLine.documentToDisplay(
                    documentColumn = (cursor - state.buffer.lineStart(line)).coerceIn(0, cachedLine.text.length),
                )
                val x = cachedLine.cursorLeft(displayColumn, charWidth)
                if (!state.settings.wordWrap) {
                    val viewportWidth = state.viewportWidth - textStartX
                    if (x < state.scrollX) {
                        state.scrollX = max(0f, x - charWidth * 2)
                    } else if (x + charWidth > state.scrollX + viewportWidth) {
                        state.scrollX = x + charWidth * 3 - viewportWidth
                    }
                } else {
                    state.scrollX = 0f
                }

                val screenX = textStartX + x - state.scrollX
                val screenY = (top - state.scrollYD).toFloat()
                state.caretPopupAnchor = Offset(screenX, screenY)
            }
        }
    }
}

private val EaseOutCubicEasing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)
private val EaseInOutCubicEasing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private val EaseOutExpoEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

internal fun resolveCursorEasing(easing: CursorEasing): Easing = when (easing) {
    CursorEasing.Linear -> LinearEasing
    CursorEasing.EaseOutCubic -> EaseOutCubicEasing
    CursorEasing.EaseInOutCubic -> EaseInOutCubicEasing
    CursorEasing.EaseOutExpo -> EaseOutExpoEasing
}

internal fun shouldAnimateCursorMove(
    options: CursorOptions,
    initialized: Boolean,
    focused: Boolean,
    lineDelta: Int,
    textChanged: Boolean,
): Boolean {
    if (!options.smoothMovement || options.movementMode == CursorMovementMode.Instant) return false
    if (!initialized || !focused) return false
    if (textChanged && !options.smoothWhileTyping) return false
    val maxDistance = options.smoothMaxDistanceLines
    if (maxDistance in 0..<lineDelta) return false
    return true
}

@Composable
internal fun CaretMotionEffect(
    state: EditorState,
    cursorOptions: CursorOptions,
    metrics: EditorMetrics,
    measurer: TextMeasurer,
    focused: Boolean,
    motion: CaretMotion,
) {
    val latestStyle = remember {
        object {
            var value = metrics.style
        }
    }.also { it.value = metrics.style }

    val latestCharWidth = remember {
        object {
            var value = metrics.charWidth
        }
    }.also { it.value = metrics.charWidth }

    val latestLineHeight = remember {
        object {
            var value = metrics.lineHeight
        }
    }.also { it.value = metrics.lineHeight }

    LaunchedEffect(
        state,
        cursorOptions.smoothMovement,
        cursorOptions.movementMode,
        cursorOptions.movementDurationMs,
        cursorOptions.movementEasing,
        cursorOptions.springStiffness,
        cursorOptions.springDampingRatio,
        cursorOptions.smoothWhileTyping,
        cursorOptions.smoothMaxDistanceLines,
        cursorOptions.smoothBlockWidth,
        cursorOptions.style,
        metrics.lineHeight,
        metrics.charWidth,
        focused,
    ) {
        if (!cursorOptions.smoothMovement || cursorOptions.movementMode == CursorMovementMode.Instant) {
            motion.active = false
            motion.initialized = false
            return@LaunchedEffect
        }

        // Metric changes snap to the new scale instead of sliding diagonally
        motion.initialized = false

        snapshotFlow {
            val activeCursor = if (state.isVimEnabled && state.vimVisualCaretOffset >= 0) {
                state.vimVisualCaretOffset
            } else {
                state.cursor
            }
            val diagKey = if (state.settings.inlineDiagnostics.enabled &&
                state.settings.inlineDiagnostics.position == InlineDiagnosticsPosition.BelowLine
            ) {
                state.diagnosticsVersion
            } else {
                0
            }
            Triple(activeCursor, state.textVersion, state.foldVersion + (diagKey shl 16))
        }
            .collectLatest { [rawCursor, textVersion, _] ->
                // Update visualIndex for BelowLine + onlyCurrentLine diagnostics before reading prefixSum.
                state.refreshSelectionInfo()
                val safeOffset = rawCursor.coerceIn(0, state.length)
                val caretLine = state.buffer.lineOf(safeOffset)
                if (state.isLineHidden(caretLine)) return@collectLatest

                var cachedLine = state.cachedLine(caretLine)
                if (cachedLine == null) {
                    state.prefetch(caretLine, caretLine, measurer, latestStyle.value, anchorLine = caretLine)
                    cachedLine = state.cachedLine(caretLine) ?: return@collectLatest
                }

                val lineStart = state.buffer.lineStart(caretLine)
                val docColumn = (safeOffset - lineStart).coerceIn(0, cachedLine.text.length)
                val displayColumn = cachedLine.documentToDisplay(docColumn)
                val leftX = cachedLine.cursorLeft(displayColumn, latestCharWidth.value)
                val visualLine = cachedLine.visualLineOf(displayColumn)
                val extraTopRows = state.topExtraLineCount(caretLine)
                val targetY = (state.visualIndex.prefixSum(caretLine) + extraTopRows + visualLine) *
                        latestLineHeight.value

                val layout = cachedLine.layout
                val maxOffset = layout?.layoutInput?.text?.length ?: cachedLine.text.length
                val glyphRect = if (layout != null &&
                    cursorOptions.style != CursorStyle.Line &&
                    !cachedLine.isFastMono &&
                    displayColumn in 0 until maxOffset
                ) {
                    layout.getBoundingBox(displayColumn)
                } else null
                val targetX = if (cursorOptions.style != CursorStyle.Line && glyphRect != null) {
                    min(glyphRect.left, glyphRect.right)
                } else {
                    leftX
                }
                val targetWidth = if (glyphRect != null) {
                    max(2f, abs(glyphRect.width))
                } else {
                    max(2f, latestCharWidth.value)
                }

                val lineDelta = if (motion.lastLine >= 0) abs(caretLine - motion.lastLine) else 0
                val textChanged = motion.lastTextVersion >= 0 && textVersion != motion.lastTextVersion
                val animate = shouldAnimateCursorMove(
                    options = cursorOptions,
                    initialized = motion.initialized,
                    focused = focused,
                    lineDelta = lineDelta,
                    textChanged = textChanged,
                )

                motion.initialized = true
                motion.active = true
                motion.lastLine = caretLine
                motion.lastTextVersion = textVersion

                if (!animate) {
                    motion.x.snapTo(targetX)
                    motion.y.snapTo(targetY)
                    motion.width.snapTo(targetWidth)
                    return@collectLatest
                }

                val animateWidth = cursorOptions.smoothBlockWidth && cursorOptions.style != CursorStyle.Line
                if (!animateWidth) motion.width.snapTo(targetWidth)

                when (cursorOptions.movementMode) {
                    CursorMovementMode.Instant -> {
                        motion.x.snapTo(targetX)
                        motion.y.snapTo(targetY)
                        motion.width.snapTo(targetWidth)
                    }

                    CursorMovementMode.Tween -> {
                        val durationMs = cursorOptions.movementDurationMs.coerceIn(16, 1000)
                        val spec = tween<Float>(durationMs, easing = resolveCursorEasing(cursorOptions.movementEasing))
                        coroutineScope {
                            launch { motion.x.animateTo(targetX, spec) }
                            launch { motion.y.animateTo(targetY, spec) }
                            if (animateWidth) launch { motion.width.animateTo(targetWidth, spec) }
                        }
                    }

                    CursorMovementMode.Spring -> {
                        val spec = spring<Float>(
                            dampingRatio = cursorOptions.springDampingRatio.coerceIn(0.3f, 2f),
                            stiffness = cursorOptions.springStiffness.coerceIn(50f, 10_000f),
                        )
                        coroutineScope {
                            launch { motion.x.animateTo(targetX, spec) }
                            launch { motion.y.animateTo(targetY, spec) }
                            if (animateWidth) launch { motion.width.animateTo(targetWidth, spec) }
                        }
                    }
                }
            }
    }
}
