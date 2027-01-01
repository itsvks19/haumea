package com.itsvks.haumea.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.internal.effects.CaretBlinkEffect
import com.itsvks.haumea.editor.internal.effects.CaretMotionEffect
import com.itsvks.haumea.editor.internal.effects.CaretRevealEffect
import com.itsvks.haumea.editor.internal.effects.ScrollbarFadeEffect
import com.itsvks.haumea.editor.internal.effects.SyncStateMetrics
import com.itsvks.haumea.editor.internal.foldRangeCount
import com.itsvks.haumea.editor.internal.input.GestureFlags
import com.itsvks.haumea.editor.internal.input.HitTester
import com.itsvks.haumea.editor.internal.input.PendingZoomAnchor
import com.itsvks.haumea.editor.internal.input.PinchState
import com.itsvks.haumea.editor.internal.input.WindowOrigin
import com.itsvks.haumea.editor.internal.input.editorColumnBoxDrag
import com.itsvks.haumea.editor.internal.input.editorHorizontalScrollbarDrag
import com.itsvks.haumea.editor.internal.input.editorHoverPointer
import com.itsvks.haumea.editor.internal.input.editorInput
import com.itsvks.haumea.editor.internal.input.editorKeyShortcuts
import com.itsvks.haumea.editor.internal.input.editorPinchZoom
import com.itsvks.haumea.editor.internal.input.editorSelectionHandleDrag
import com.itsvks.haumea.editor.internal.input.editorSemantics
import com.itsvks.haumea.editor.internal.input.editorTapAndLongPress
import com.itsvks.haumea.editor.internal.input.editorVerticalScrollbarDrag
import com.itsvks.haumea.editor.internal.maxScrollXPx
import com.itsvks.haumea.editor.internal.maxScrollYPxD
import com.itsvks.haumea.editor.internal.overlay.PopupOverlays
import com.itsvks.haumea.editor.internal.overlay.VimCommandBar
import com.itsvks.haumea.editor.internal.overlay.rememberMagnifier
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.editor.internal.rendering.CaretMotion
import com.itsvks.haumea.editor.internal.rendering.MinimapCache
import com.itsvks.haumea.editor.internal.rendering.OVERSCAN_LINES
import com.itsvks.haumea.editor.internal.rendering.StickyClipTop
import com.itsvks.haumea.editor.internal.rendering.drawEditorCarets
import com.itsvks.haumea.editor.internal.rendering.drawEditorGutter
import com.itsvks.haumea.editor.internal.rendering.drawEditorLines
import com.itsvks.haumea.editor.internal.rendering.drawEditorScrollbars
import com.itsvks.haumea.editor.internal.rendering.drawEditorSelectionHandles
import com.itsvks.haumea.editor.internal.rendering.drawEditorStickyLines
import com.itsvks.haumea.editor.internal.rendering.drawMinimapScrollbar
import com.itsvks.haumea.editor.internal.rendering.rememberDrawCaches
import com.itsvks.haumea.editor.internal.rendering.rememberEditorMetrics
import com.itsvks.haumea.editor.internal.rendering.resolveFrameViewport
import com.itsvks.haumea.editor.overlay.EditorPopups
import com.itsvks.haumea.event.Event
import com.itsvks.haumea.event.EventListener
import com.itsvks.haumea.event.FocusChanged
import com.itsvks.haumea.event.ScrollChanged
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.util.requestHighRefreshRate
import com.itsvks.haumea.util.thenIf

@Composable
fun CodeEditor(
    state: EditorState,
    modifier: Modifier = Modifier,
    colors: EditorColors = EditorColors.dark(),
    popups: EditorPopups = EditorPopups(),
    onFontSizeChange: ((TextUnit) -> Unit)? = null,
    contentDescription: String? = null,
    onEvent: ((Event) -> Unit)? = null
) {
    (
        val fontSize,
        val fontFamily,
        val fontFeatureSettings,
        val lineHeightMultiplier,
        val minFontSize,
        val maxFontSize,
        val showLineNumbers,
        val showFoldingControls,
        val showIndentGuides,
        val showScrollbars,
        val rightMarginColumn,
        val renderWhitespace,
        val showEndOfLine,
        val selectionCornerRadius,
        val cursorOptions,
        val pinchZoomEnabled,
        val linkClickMode,
        val hoverDwellMillis,
        val showDocsInTextMenu,
        val showMagnifier,
        val wordWrap,
        val minimap
    ) = state.settings

    val currentOnEvent by rememberUpdatedState(onEvent)
    val hasOnEvent = onEvent != null

    DisposableEffect(state, hasOnEvent) {
        if (!hasOnEvent) return@DisposableEffect onDispose {}

        val listener = EventListener { currentOnEvent?.invoke(it) }
        state.addEventListener(listener)
        onDispose { state.removeEventListener(listener) }
    }

    val density = LocalDensity.current
    val view = LocalView.current
    val clipboard = LocalClipboard.current
    val keyboard = LocalSoftwareKeyboardController.current
    val measurer = rememberTextMeasurer()
    val focus = remember { FocusRequester() }

    val vimEnabled = state.settings.vim.enabled
    val vimCursorShapes = state.settings.vim.cursorShapes
    val vimState = state.vimState
    val effectiveCursorOptions = remember(cursorOptions, vimEnabled, vimCursorShapes, vimState.mode) {
        if (!vimEnabled) {
            cursorOptions
        } else {
            val targetStyle = when (vimState.mode) {
                VimMode.Insert -> vimCursorShapes.insert ?: cursorOptions.style
                VimMode.Replace -> vimCursorShapes.replace
                VimMode.Visual, VimMode.VisualLine -> vimCursorShapes.visual
                VimMode.Command, VimMode.SearchForward, VimMode.SearchBackward -> vimCursorShapes.command
                VimMode.Normal -> vimCursorShapes.normal
            }
            if (targetStyle == cursorOptions.style) cursorOptions else cursorOptions.copy(style = targetStyle)
        }
    }

    DisposableEffect(state, view) {
        val cm = view.context.getSystemService(ClipboardManager::class.java)
        state.vimHost.clipboardReader = {
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(view.context)?.toString()
        }
        state.vimHost.clipboardWriter = { text ->
            cm?.setPrimaryClip(ClipData.newPlainText("haumea", text))
        }
        onDispose {
            state.vimHost.clipboardReader = null
            state.vimHost.clipboardWriter = null
        }
    }

    val windowOrigin = remember { WindowOrigin() }
    val magnifier = rememberMagnifier(view, density, showMagnifier)

    val minZoom = (minFontSize.value / fontSize.value).coerceAtLeast(0.25f)
    val maxZoom = (maxFontSize.value / fontSize.value).coerceAtLeast(minZoom)
    var zoomFactor by remember(fontSize) { mutableFloatStateOf(1f) }
    var activePinchScale by remember { mutableFloatStateOf(1f) }
    val pinchState = remember { PinchState() }
    val pendingZoomAnchor = remember { PendingZoomAnchor() }
    val effectiveFontSize = (fontSize.value * zoomFactor).sp

    val digits by remember(state) {
        derivedStateOf {
            state.lineCount.toString().length
        }
    }
    val hasFolds by remember(state, showFoldingControls) {
        derivedStateOf {
            @Suppress("UNUSED_EXPRESSION") state.foldVersion
            showFoldingControls && state.foldRangeCount() > 0
        }
    }

    val metrics = rememberEditorMetrics(
        state = state,
        colors = colors,
        effectiveFontSize = effectiveFontSize,
        fontFamily = fontFamily,
        fontFeatureSettings = fontFeatureSettings,
        lineHeightMultiplier = lineHeightMultiplier,
        showLineNumbers = showLineNumbers,
        hasFolds = hasFolds,
        digits = digits,
        selectionCornerRadius = selectionCornerRadius,
        density = density,
        measurer = measurer,
    )
    SyncStateMetrics(state, metrics, pendingZoomAnchor)

    SideEffect {
        view.requestHighRefreshRate()
    }

    var scrollbarActiveTick by remember { mutableIntStateOf(0) }
    var draggingScrollbar by remember { mutableStateOf(false) }
    var draggingHScrollbar by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val scrollbarAlpha = remember { Animatable(0f) }
    val caretAlpha = remember { Animatable(if (effectiveCursorOptions.showWhenUnfocused) 0.35f else 0f) }
    val caretMotion = remember { CaretMotion() }
    val stickyClipTop = remember { StickyClipTop() }
    val vFlingBehavior = ScrollableDefaults.flingBehavior()
    val hFlingBehavior = ScrollableDefaults.flingBehavior()

    ScrollbarFadeEffect(scrollbarActiveTick, draggingScrollbar || draggingHScrollbar, scrollbarAlpha)
    CaretBlinkEffect(focused, state, effectiveCursorOptions, caretAlpha)
    CaretRevealEffect(state, measurer, metrics.style)
    CaretMotionEffect(state, effectiveCursorOptions, metrics, measurer, focused, caretMotion)

    val vScroll = rememberScrollableState { d ->
        val maxY = state.maxScrollYPxD(metrics.lineHeight, state.viewportHeight.toFloat())
        val old = state.scrollYD
        val next = (old + d.toDouble()).coerceIn(0.0, maxY)
        state.setScrollYD(next)
        val consumed = (next - old).toFloat()
        if (consumed != 0f) {
            scrollbarActiveTick++
            if (state.hasEventListeners) {
                val row = (next / metrics.lineHeight.coerceAtLeast(1f).toDouble()).toInt().coerceAtLeast(0)
                state.emit(ScrollChanged(state.scrollX, state.scrollY, state.visualIndex.findLineAtRow(row)))
            }
        }
        consumed
    }
    val hScroll = rememberScrollableState { d ->
        if (wordWrap) return@rememberScrollableState 0f
        val maxX = state.maxScrollXPx(metrics.charWidth, state.viewportWidth - metrics.textStartX)
        val old = state.scrollX
        state.scrollX = (old + d).coerceIn(0f, maxX)
        val consumed = state.scrollX - old
        if (consumed != 0f) {
            scrollbarActiveTick++
            if (state.hasEventListeners) {
                val row = (state.scrollY / metrics.lineHeight.coerceAtLeast(1f)).toInt().coerceAtLeast(0)
                state.emit(ScrollChanged(state.scrollX, state.scrollY, state.visualIndex.findLineAtRow(row)))
            }
        }
        consumed
    }

    val caches = rememberDrawCaches(measurer, metrics)
    val gestureFlags = remember { GestureFlags() }
    var lastViewportSize by remember { mutableStateOf(IntSize.Zero) }

    if (
        lastViewportSize.width > 0 &&
        lastViewportSize.height > 0 &&
        (state.viewportWidth != lastViewportSize.width || state.viewportHeight != lastViewportSize.height)
    ) {
        state.viewportWidth = lastViewportSize.width
        state.viewportHeight = lastViewportSize.height
        val newWrapW = (lastViewportSize.width - metrics.textStartX - metrics.charWidth * 0.6f).toInt().coerceAtLeast(1)
        if (newWrapW != state.wrapWidthPx) {
            state.wrapWidthPx = newWrapW
            if (wordWrap) state.invalidateLayouts()
        }
        state.clampScroll()
    }

    val hitTester = remember(state, measurer, metrics, caches, linkClickMode) {
        HitTester(state, measurer, metrics, caches, linkClickMode)
    }

    val minimapEnabled = minimap.enabled
    val minimapWidthPx = if (minimapEnabled) with(density) { minimap.width.toPx() } else 0f
    val minimapMaxRowPitchPx = if (minimapEnabled) with(density) {
        (minimap.lineHeight + minimap.lineGap).toPx()
    } else 0f
    val minimapCache = remember { MinimapCache() }
    DisposableEffect(minimapCache) {
        onDispose { minimapCache.dispose() }
    }

    Box(modifier = modifier) {
        val hoverScope = rememberCoroutineScope()
        val scope = rememberCoroutineScope()

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .onGloballyPositioned { coordinates ->
                    windowOrigin.position = coordinates.positionInWindow()
                }
                .onSizeChanged {
                    val heightChanged = it.height != state.viewportHeight
                    lastViewportSize = it
                    state.viewportWidth = it.width
                    state.viewportHeight = it.height
                    val newWrapW = (it.width - metrics.textStartX - metrics.charWidth * 0.6f).toInt().coerceAtLeast(1)
                    if (newWrapW != state.wrapWidthPx) {
                        state.wrapWidthPx = newWrapW
                        if (wordWrap) state.invalidateLayouts()
                    }
                    state.clampScroll()
                    if (focused && heightChanged) state.revealTick++
                }
                .editorHoverPointer(state, metrics, hoverDwellMillis, hoverScope, gestureFlags, hitTester)
                .editorPinchZoom(
                    enabled = pinchZoomEnabled,
                    state = state,
                    fontSize = fontSize,
                    minFontSize = minFontSize,
                    maxFontSize = maxFontSize,
                    minZoom = minZoom,
                    maxZoom = maxZoom,
                    getZoomFactor = { zoomFactor },
                    onZoomFactorChange = { zoomFactor = it },
                    onActivePinchScaleChange = { activePinchScale = it },
                    pinchState = pinchState,
                    pendingZoomAnchor = pendingZoomAnchor,
                    gestureFlags = gestureFlags,
                    onFontSizeChange = onFontSizeChange,
                )
                .editorVerticalScrollbarDrag(
                    enabled = showScrollbars || minimapEnabled,
                    state = state,
                    metrics = metrics,
                    gestureFlags = gestureFlags,
                    onDraggingChange = { draggingScrollbar = it },
                    onScrollTick = { scrollbarActiveTick++ },
                    overrideHitWidthPx = minimapWidthPx,
                )
                .editorHorizontalScrollbarDrag(
                    enabled = showScrollbars,
                    wordWrap = wordWrap,
                    state = state,
                    metrics = metrics,
                    gestureFlags = gestureFlags,
                    onDraggingChange = { draggingHScrollbar = it },
                    onScrollTick = { scrollbarActiveTick++ },
                    rightReservePx = minimapWidthPx,
                )
                .editorSelectionHandleDrag(
                    state = state,
                    metrics = metrics,
                    gestureFlags = gestureFlags,
                    magnifier = magnifier,
                    editorWindowOrigin = windowOrigin,
                    hoverScope = hoverScope,
                    hitTester = hitTester,
                    onScrollTick = { scrollbarActiveTick++ },
                )
                .editorColumnBoxDrag(state, metrics, gestureFlags, hitTester, focus)
                .scrollable(vScroll, Orientation.Vertical, reverseDirection = true, flingBehavior = vFlingBehavior)
                .thenIf(!wordWrap) {
                    scrollable(hScroll, Orientation.Horizontal, reverseDirection = true, flingBehavior = hFlingBehavior)
                }
                .editorTapAndLongPress(state, metrics, linkClickMode, gestureFlags, focus, keyboard, hitTester)
                .editorKeyShortcuts(state, gestureFlags, clipboard, scope)
                .onFocusChanged {
                    val nowFocused = it.isFocused
                    if (focused != nowFocused) {
                        focused = nowFocused
                        state.emitEvent { FocusChanged(nowFocused) }
                    }
                }
                .editorSemantics(state, focused, contentDescription, focus, clipboard, scope)
                .editorInput(state, state.readOnly)
                .focusRequester(focus)
                .focusable()
        ) {
            val frameVersion = state.version

            val zoom = activePinchScale
            val lineHeight = metrics.lineHeight * zoom
            val [scrollY0, scrollX] = resolveFrameViewport(state, metrics, pinchState, zoom, size.height)

            val totalRows = state.visualIndex.total().coerceAtLeast(1)
            val scrollY0D = if (zoom != 1f) scrollY0.toDouble() else state.scrollYD
            val lineHeightD = lineHeight.toDouble()
            val firstRow = (scrollY0D / lineHeightD).toInt().coerceIn(0, totalRows - 1)
            val lastRow = ((scrollY0D + size.height.toDouble()) / lineHeightD).toInt().coerceIn(firstRow, totalRows - 1)
            val firstLine = state.visualIndex.findLineAtRow(firstRow)
            val lastLine = state.visualIndex.findLineAtRow(lastRow)

            drawRect(colors.background)

            state.prefetch(
                from = firstLine - OVERSCAN_LINES,
                to = lastLine + OVERSCAN_LINES,
                measurer = measurer,
                style = metrics.style,
                anchorLine = firstLine,
            )

            val scrollY = if (zoom != 1f) scrollY0 else state.scrollY
            state.refreshSelectionInfo()

            val gutterOffsetX = if (state.settings.pinLineNumbers || wordWrap) 0f else -scrollX
            val visibleGutterRight = (metrics.gutterWidth * zoom + gutterOffsetX).coerceAtLeast(0f)

            drawEditorLines(
                state = state,
                colors = colors,
                metrics = metrics,
                caches = caches,
                measurer = measurer,
                renderWhitespace = renderWhitespace,
                showEndOfLine = showEndOfLine,
                showIndentGuides = showIndentGuides,
                rightMarginColumn = rightMarginColumn,
                zoom = zoom,
                scrollY = scrollY,
                scrollX = scrollX,
                visibleGutterRight = visibleGutterRight,
            )
            drawEditorGutter(
                state = state,
                colors = colors,
                metrics = metrics,
                caches = caches,
                zoom = zoom,
                gutterOffsetX = gutterOffsetX,
                visibleGutterRight = visibleGutterRight,
            )
            drawEditorSelectionHandles(
                state = state,
                colors = colors,
                metrics = metrics,
                zoom = zoom,
                visibleGutterRight = visibleGutterRight,
            )
            drawEditorStickyLines(
                state = state,
                colors = colors,
                metrics = metrics,
                caches = caches,
                measurer = measurer,
                hitTester = hitTester,
                stickyClipTop = stickyClipTop,
                zoom = zoom,
                scrollY = scrollY,
                scrollX = scrollX,
                gutterOffsetX = gutterOffsetX,
                visibleGutterRight = visibleGutterRight,
            )
            if (minimapEnabled) {
                drawMinimapScrollbar(
                    state = state,
                    colors = colors,
                    options = minimap,
                    cache = minimapCache,
                    typeface = metrics.gutterNumberPaint.typeface ?: Typeface.MONOSPACE,
                    widthPx = minimapWidthPx,
                    maxRowPitchPx = minimapMaxRowPitchPx,
                    minThumbPx = metrics.scrollbarMinThumbPx,
                    zoom = zoom,
                    scrollY = scrollY,
                    lineHeight = metrics.lineHeight,
                    draggingScrollbar = draggingScrollbar,
                )
            }
            if (showScrollbars) {
                drawEditorScrollbars(
                    state = state,
                    colors = colors,
                    metrics = metrics,
                    scrollbarAlpha = scrollbarAlpha.value,
                    zoom = zoom,
                    scrollY = scrollY,
                    scrollX = scrollX,
                    visibleGutterRight = visibleGutterRight,
                    drawVerticalScrollbar = !minimapEnabled,
                    draggingScrollbar = draggingScrollbar,
                    draggingHorizontalScrollbar = draggingHScrollbar,
                    horizontalRightReservePx = minimapWidthPx,
                )
            }
            //do not remove!!!
            if (frameVersion == Int.MIN_VALUE) return@Canvas
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = caretAlpha.value
                }
        ) {
            drawEditorCarets(
                state = state,
                colors = colors,
                metrics = metrics,
                measurer = measurer,
                cursorOptions = effectiveCursorOptions,
                pinchState = pinchState,
                stickyClipTop = stickyClipTop,
                focused = focused,
                zoom = activePinchScale,
                motion = caretMotion,
            )
        }

        PopupOverlays(
            state = state,
            colors = colors,
            fontFamily = fontFamily,
            popups = popups,
            showDocsInTextMenu = showDocsInTextMenu,
        )

        if (vimEnabled && state.settings.vim.showCommandBar && vimState.mode.isCommandLine) {
            VimCommandBar(
                vimState = vimState,
                colors = colors,
                fontFamily = fontFamily,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}
