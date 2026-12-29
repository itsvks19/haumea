package com.itsvks.haumea.editor.diff

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.withTranslation
import com.itsvks.haumea.editor.CodeEditor
import com.itsvks.haumea.editor.ExperimentalHaumeaApi
import com.itsvks.haumea.editor.FindReplaceBar
import com.itsvks.haumea.editor.internal.computeThumbGeometry
import com.itsvks.haumea.editor.internal.input.DiffPendingZoomAnchor
import com.itsvks.haumea.editor.internal.maxScrollYPx
import com.itsvks.haumea.event.Event
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.toStyleTable
import com.itsvks.haumea.util.setText
import com.itsvks.haumea.util.thenIf
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

private const val DIFF_OVERSCAN_ROWS = 12

/**
 * Displays a syntax-highlighted comparison between an original and a modified document, with
 * optional inline editing, search, selection, and per-hunk revert or accept actions.
 *
 * The layout adapts between side-by-side and unified views based on [DiffState.mode] and the
 * available width.
 *
 * @param state Holds the documents, comparison settings, scroll position, and diff actions.
 * @param modifier Modifier applied to the outer container.
 * @param colors Color palette used for syntax highlighting, change highlights, and toolbars.
 * @param showToolbar Whether to show the top toolbar with navigation and view controls.
 * @param onEvent Optional callback invoked for editor events when editing the modified document.
 */
@ExperimentalHaumeaApi
@Composable
fun DiffEditor(
    state: DiffState,
    modifier: Modifier = Modifier,
    colors: EditorColors = EditorColors.dark(),
    showToolbar: Boolean = true,
    onEvent: ((Event) -> Unit)? = null,
) {
    val styleTable = remember(colors.syntax) { colors.syntax.toStyleTable() }

    (val fontSize, val lineHeightMultiplier) = state.modified.settings

    val density = LocalDensity.current
    val clipboard = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()

    val lineHeight = with(density) {
        (fontSize.value * state.zoomFactor * lineHeightMultiplier.coerceIn(1.0f, 3.0f)).sp.toPx()
    }

    Column(
        modifier = modifier.background(colors.background)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isSplit = when (state.mode) {
                DiffMode.Auto -> maxWidth >= 600.dp
                DiffMode.SideBySide -> true
                DiffMode.Unified -> false
            }

            Column(modifier = Modifier.fillMaxSize()) {
                if (showToolbar) {
                    DiffToolbar(state = state, colors = colors, lineHeight = lineHeight, isSplit = isSplit)
                }

                if (state.showFindBar) {
                    if (state.editingModified && state.editable) {
                        FindReplaceBar(
                            state = state.modified,
                            colors = colors,
                            onClose = {
                                state.modified.clearSearch()
                                state.clearDiffFind()
                            },
                        )
                    } else {
                        DiffFindBar(
                            state = state,
                            colors = colors,
                            lineHeight = lineHeight,
                            isSplit = isSplit,
                        )
                    }
                }

                if (state.hasSelection && !state.editingModified) {
                    DiffSelectionBar(
                        state = state,
                        colors = colors,
                        isSplit = isSplit,
                        onCopy = {
                            val selected = state.selectedText(isSplit)
                            if (selected.isNotEmpty()) clipboardScope.launch { clipboard.setText(selected) }
                        },
                    )
                }

                if (state.editingModified && state.editable) {
                    if (isSplit) {
                        LaunchedEffect(state.original, state.modified) {
                            var syncing = false
                            launch {
                                snapshotFlow { state.modified.scrollY to state.modified.scrollX }
                                    .collectLatest { [scrollY, scrollX] ->
                                        if (syncing) return@collectLatest

                                        syncing = true
                                        try {
                                            val maxScrollY = state.original.maxScrollYPx(
                                                lineHeight = lineHeight,
                                                viewportHeightPx = state.original.viewportHeight.toFloat()
                                            )
                                            state.original.scrollY = scrollY.coerceIn(0f, maxScrollY)
                                            state.original.scrollX = scrollX.coerceAtLeast(0f)
                                        } finally {
                                            syncing = false
                                        }
                                    }
                            }
                            launch {
                                snapshotFlow { state.original.scrollY to state.original.scrollX }
                                    .collectLatest { [scrollY, scrollX] ->
                                        if (syncing) return@collectLatest

                                        syncing = true
                                        try {
                                            val maxScrollY = state.modified.maxScrollYPx(
                                                lineHeight = lineHeight,
                                                viewportHeightPx = state.modified.viewportHeight.toFloat()
                                            )
                                            state.modified.scrollY = scrollY.coerceIn(0f, maxScrollY)
                                            state.modified.scrollX = scrollX.coerceAtLeast(0f)
                                        } finally {
                                            syncing = false
                                        }
                                    }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                DiffPaneHeader(state.originalTitle, "read-only (synced)", colors)

                                CodeEditor(
                                    state = state.original,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    colors = colors,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(colors.gutterDivider)
                            )

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                DiffPaneHeader(state.modifiedTitle, "editing (synced)", colors)

                                CodeEditor(
                                    state = state.modified,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    colors = colors,
                                    onEvent = onEvent,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            DiffPaneHeader(state.modifiedTitle, "live edit", colors)

                            CodeEditor(
                                state = state.modified,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                colors = colors,
                                onEvent = onEvent,
                            )
                        }
                    }
                } else {
                    if (isSplit) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                DiffPaneHeader(
                                    title = state.originalTitle,
                                    subtitle = "before",
                                    colors = colors
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(colors.gutterDivider)
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                DiffPaneHeader(
                                    title = state.modifiedTitle,
                                    subtitle = "after",
                                    colors = colors
                                )
                            }
                        }
                        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
                    }

                    DiffCanvas(
                        state = state,
                        colors = colors,
                        styleTable = styleTable,
                        isSplit = isSplit,
                        onCopy = {
                            val selected = state.selectedText(isSplit)
                            if (selected.isNotEmpty()) clipboardScope.launch { clipboard.setText(selected) }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiffCanvas(
    state: DiffState,
    colors: EditorColors,
    styleTable: Array<SpanStyle?>,
    isSplit: Boolean,
    onCopy: () -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val focusRequester = remember { FocusRequester() }
    val settings = state.modified.settings
    val safeMultiplier = settings.lineHeightMultiplier.coerceIn(1.0f, 3.0f)
    val effectiveFontSp = (settings.fontSize.value * state.zoomFactor).sp

    val textStyle = remember(
        effectiveFontSp,
        settings.fontFamily,
        colors.text,
        settings.fontFeatureSettings,
        safeMultiplier
    ) {
        TextStyle(
            fontFamily = settings.fontFamily,
            fontSize = effectiveFontSp,
            lineHeight = (effectiveFontSp.value * safeMultiplier).sp,
            color = colors.text,
            fontFeatureSettings = settings.fontFeatureSettings,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }

    val metaStyle = remember(effectiveFontSp, settings.fontFamily, colors.diffHunkHeaderText) {
        TextStyle(
            fontFamily = settings.fontFamily,
            fontSize = (effectiveFontSp.value * 0.80f).sp,
            color = colors.diffHunkHeaderText,
        )
    }

    val fontFamilyResolver = LocalFontFamilyResolver.current
    val typeface = remember(fontFamilyResolver, settings.fontFamily) {
        (fontFamilyResolver.resolve(settings.fontFamily).value as? Typeface) ?: Typeface.MONOSPACE
    }

    val lineNumberPaint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            this.typeface = typeface
        }
    }

    val lineHeight = remember(textStyle, density) { with(density) { textStyle.lineHeight.toPx() } }
    val charWidth = remember(textStyle) { measurer.measure("0", textStyle).size.width.toFloat() }
    val fontPx = with(density) { textStyle.fontSize.toPx() }

    lineNumberPaint.textSize = fontPx * 0.84f
    val lineNumberFontMetrics = remember(lineNumberPaint, fontPx) { lineNumberPaint.fontMetrics }
    val metaLayouts = remember(metaStyle, colors.linkColor, colors.diffGutterAdded, colors.diffGutterRemoved) {
        HashMap<String, TextLayoutResult>()
    }

    val lineNumbers = remember { ArrayList<String>(256) }

    fun lineNumberText(index: Int): String {
        while (lineNumbers.size <= index) lineNumbers.add((lineNumbers.size + 1).toString())
        return lineNumbers[index]
    }

    fun metaLayout(key: String, text: String, color: Color): TextLayoutResult =
        metaLayouts.getOrPut(key) {
            if (metaLayouts.size > 128) metaLayouts.clear()
            measurer.measure(
                text = AnnotatedString(text),
                style = metaStyle.copy(color = color),
                softWrap = false,
                maxLines = 1,
                skipCache = true
            )
        }

    var viewportWidth by remember { mutableIntStateOf(0) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var draggingVerticalScrollbar by remember { mutableStateOf(false) }
    var draggingHorizontalScrollbar by remember { mutableStateOf(false) }
    var pinching by remember { mutableStateOf(false) }
    var activePinchScale by remember { mutableFloatStateOf(1f) }
    var pinchPivotX by remember { mutableFloatStateOf(0f) }
    var pinchPivotY by remember { mutableFloatStateOf(0f) }
    var pinchAnchorRow by remember { mutableFloatStateOf(0f) }
    var pinchAnchorColumn by remember { mutableFloatStateOf(0f) }
    var pinchAnchorRightPane by remember { mutableStateOf(false) }
    val pendingZoomAnchor = remember { DiffPendingZoomAnchor() }
    var revertHitRight by remember { mutableFloatStateOf(0f) }
    var revertHitLeft by remember { mutableFloatStateOf(0f) }
    var acceptHitLeft by remember { mutableFloatStateOf(0f) }
    var stickyHunkIndex by remember { mutableIntStateOf(-1) }

    val dividerWidth = with(density) { 1.dp.toPx() }
    val scrollbarWidth = with(density) { 4.dp.toPx() }
    val scrollbarActiveWidth = with(density) { 7.dp.toPx() }
    val scrollbarTrackWidth = with(density) { 8.dp.toPx() }
    val scrollbarHitWidth = with(density) { 26.dp.toPx() }
    val scrollbarMinThumb = with(density) { 32.dp.toPx() }
    val scrollbarRadius = with(density) { CornerRadius(3.dp.toPx(), 3.dp.toPx()) }
    val horizontalPadding = with(density) { 6.dp.toPx() }
    val markerWidth = with(density) { 12.dp.toPx() }
    val digits = remember(state.original.lineCount, state.modified.lineCount) {
        max(state.original.lineCount, state.modified.lineCount).toString().length.coerceAtLeast(2)
    }
    val lineNumberColumnPadding = with(density) { 8.dp.toPx() }
    val lineNumberColumnWidth = charWidth * digits + lineNumberColumnPadding
    val splitGutterPadding = with(density) { 4.dp.toPx() }
    val unifiedGutterWidth = lineNumberColumnWidth * 2f + markerWidth
    val splitGutterWidth = lineNumberColumnWidth + splitGutterPadding
    val lineNumberArgb = colors.gutterText.toArgb()
    val addedArgb = colors.diffGutterAdded.toArgb()
    val deletedArgb = colors.diffGutterRemoved.toArgb()
    val matchBackground = colors.searchMatchBg
    val activeMatchBackground = colors.searchMatchBg.copy(alpha = 0.92f)
    val selectionBackground = colors.selection

    SideEffect {
        state.lastLineHeight = lineHeight
        if (!pendingZoomAnchor.active) return@SideEffect
        pendingZoomAnchor.active = false

        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
        val vw = viewportWidth.toFloat()
        val vh = viewportHeight.toFloat()

        val maxY = max(0f, rows.size * lineHeight - vh + settings.extraBottomSpacePx(lineHeight, vh))
        state.scrollY = (pendingZoomAnchor.row * lineHeight - pendingZoomAnchor.pivotY).coerceIn(0f, maxY)

        if (!settings.wordWrap) {
            val textStartX = if (isSplit) {
                (if (pendingZoomAnchor.rightPane) vw * 0.5f else 0f) + splitGutterWidth + horizontalPadding
            } else {
                unifiedGutterWidth + horizontalPadding
            }

            state.scrollX =
                (pendingZoomAnchor.column * charWidth - (pendingZoomAnchor.pivotX - textStartX).coerceAtLeast(0f))
                    .coerceAtLeast(0f)
        }
    }

    fun paneTextWidth(totalWidth: Float): Float {
        return if (isSplit) (totalWidth * 0.5f - splitGutterWidth) else (totalWidth - unifiedGutterWidth)
    }

    fun rowHeightFor(row: VisualRow): Float {
        if (!state.wordWrap || row.isHunkHeader || row.kind == DiffRowKind.Collapsed) return lineHeight

        val oldHeight = if (isSplit || row.kind == DiffRowKind.Delete) {
            state.oldLayoutCache.get(row.oldLine)?.height ?: lineHeight
        } else {
            lineHeight
        }

        val newHeight = if (isSplit || row.kind != DiffRowKind.Delete) {
            state.newLayoutCache.get(row.newLine)?.height ?: lineHeight
        } else {
            lineHeight
        }
        return max(lineHeight, max(oldHeight, newHeight))
    }

    val drawScratchRow = remember { VisualRow() }
    val tapScratchRow = remember { VisualRow() }

    val verticalFling = ScrollableDefaults.flingBehavior()
    val horizontalFling = ScrollableDefaults.flingBehavior()
    val verticalScroll = rememberScrollableState { delta ->
        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
        val maxScrollY = max(
            0f,
            rows.size * lineHeight - viewportHeight + settings.extraBottomSpacePx(lineHeight, viewportHeight.toFloat())
        )
        val previous = state.scrollY
        state.scrollY = (previous + delta).coerceIn(0f, maxScrollY)
        state.scrollY - previous
    }
    val horizontalScroll = rememberScrollableState { delta ->
        if (state.wordWrap) return@rememberScrollableState 0f
        val maxScrollX = max(
            0f,
            state.maxContentWidth - paneTextWidth(viewportWidth.toFloat()) + settings.extraRightSpacePx(charWidth)
        )
        val previous = state.scrollX
        state.scrollX = (previous + delta).coerceIn(0f, maxScrollX)
        state.scrollX - previous
    }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .focusRequester(focusRequester)
            .focusable()
            .diffCanvasKeyCommands(state, lineHeight, isSplit, onCopy)
            .onSizeChanged {
                viewportWidth = it.width
                viewportHeight = it.height
                state.lastViewportHeight = it.height.toFloat()
                state.lastLineHeight = lineHeight

                val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                val maxScrollY = max(
                    0f,
                    rows.size * lineHeight - it.height + settings.extraBottomSpacePx(lineHeight, it.height.toFloat())
                )
                if (state.scrollY > maxScrollY) state.scrollY = maxScrollY
                val maxScrollX = if (state.wordWrap) 0f else max(
                    0f,
                    state.maxContentWidth - paneTextWidth(it.width.toFloat()) + settings.extraRightSpacePx(charWidth)
                )
                if (state.maxContentWidth > 0f && state.scrollX > maxScrollX) state.scrollX = maxScrollX
            }
            .thenIf(settings.pinchZoomEnabled) {
                pointerInput(
                    state,
                    lineHeight,
                    charWidth,
                    unifiedGutterWidth,
                    splitGutterWidth,
                    isSplit,
                    viewportWidth,
                    viewportHeight,
                    settings,
                    settings.fontSize,
                    settings.minFontSize,
                    settings.maxFontSize
                ) {
                    val baseSp = settings.fontSize.value.coerceAtLeast(1f)
                    val minZoom = (settings.minFontSize.value / baseSp).coerceAtLeast(0.5f)
                    val maxZoom = (settings.maxFontSize.value / baseSp).coerceAtLeast(1f)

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
                                    if (centroid != Offset.Unspecified) lastCentroid = centroid
                                    cumulativeZoom *= zoomDelta
                                    if (!started && abs(cumulativeZoom - 1f) > 0.02f) {
                                        started = true
                                        pinching = true
                                        pinchPivotX = lastCentroid.x
                                        pinchPivotY = lastCentroid.y
                                        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                                        val vw = viewportWidth.toFloat()
                                        val vh = viewportHeight.toFloat()
                                        val maxY = max(
                                            0f,
                                            rows.size * lineHeight - vh + settings.extraBottomSpacePx(lineHeight, vh)
                                        )
                                        val sy = state.scrollY.coerceIn(0f, maxY)
                                        pinchAnchorRow = (sy + lastCentroid.y) / lineHeight.coerceAtLeast(1f)
                                        val rightPane = isSplit && lastCentroid.x >= vw * 0.5f
                                        pinchAnchorRightPane = rightPane
                                        pinchAnchorColumn = if (state.wordWrap) {
                                            0f
                                        } else {
                                            val maxX = max(
                                                0f,
                                                state.maxContentWidth - paneTextWidth(vw) + settings.extraRightSpacePx(
                                                    charWidth
                                                ),
                                            )
                                            val sx = state.scrollX.coerceIn(0f, maxX)
                                            val textStartX = if (isSplit) {
                                                (if (rightPane) vw * 0.5f else 0f) + splitGutterWidth + horizontalPadding
                                            } else {
                                                unifiedGutterWidth + horizontalPadding
                                            }

                                            (sx + (lastCentroid.x - textStartX).coerceAtLeast(0f)) /
                                                    charWidth.coerceAtLeast(1f)
                                        }
                                    }

                                    if (started) {
                                        val currentZoom = state.zoomFactor.coerceAtLeast(0.1f)
                                        pinchPivotX = lastCentroid.x
                                        pinchPivotY = lastCentroid.y
                                        activePinchScale =
                                            cumulativeZoom.coerceIn(minZoom / currentZoom, maxZoom / currentZoom)
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (started) {
                                    event.changes.forEach { it.consume() }
                                    break
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            if (started) {
                                val currentZoom = state.zoomFactor
                                val rawZoom = (currentZoom * cumulativeZoom.coerceIn(
                                    minZoom / currentZoom,
                                    maxZoom / currentZoom
                                )).coerceIn(minZoom, maxZoom)

                                val quantizedSp = (round(baseSp * rawZoom * 2f) / 2f)
                                    .coerceIn(settings.minFontSize.value, settings.maxFontSize.value)

                                val targetZoom = (quantizedSp / baseSp).coerceIn(minZoom, maxZoom)
                                if (abs(targetZoom - currentZoom) > 0.005f) {
                                    pendingZoomAnchor.active = true
                                    pendingZoomAnchor.row = pinchAnchorRow
                                    pendingZoomAnchor.column = pinchAnchorColumn
                                    pendingZoomAnchor.pivotX = pinchPivotX
                                    pendingZoomAnchor.pivotY = pinchPivotY
                                    pendingZoomAnchor.rightPane = pinchAnchorRightPane
                                    state.setZoom(targetZoom)
                                }
                                activePinchScale = 1f
                                pinching = false
                            }
                        }
                    }
                }
            }
            .pointerInput(state, isSplit, lineHeight, scrollbarHitWidth, scrollbarMinThumb) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                    val viewportWidthF = viewportWidth.toFloat()
                    val viewportHeightF = viewportHeight.toFloat()
                    val lineHeightForGesture = lineHeight * activePinchScale
                    val contentHeight = rows.size * lineHeightForGesture + settings.extraBottomSpacePx(
                        lineHeight = lineHeightForGesture,
                        viewportHeight = viewportHeightF
                    )

                    if (down.position.x < viewportWidthF - scrollbarHitWidth || contentHeight <= viewportHeightF + 1f) return@awaitEachGesture
                    val maxY = max(0f, contentHeight - viewportHeightF)
                    val scrollYForGesture = state.scrollY.coerceIn(0f, maxY)
                    val [thumbTop, thumbSize] = computeThumbGeometry(
                        viewportPx = viewportHeightF,
                        contentPx = contentHeight,
                        scrollPx = scrollYForGesture,
                        minThumbPx = scrollbarMinThumb
                    ) ?: return@awaitEachGesture

                    val grabOffset = if (down.position.y in thumbTop..(thumbTop + thumbSize)) {
                        down.position.y - thumbTop
                    } else {
                        thumbSize * 0.5f
                    }
                    val trackRange = max(1f, viewportHeightF - thumbSize)

                    fun applyScrollY(pointerY: Float) {
                        state.scrollY = ((pointerY - grabOffset) / trackRange).coerceIn(0f, 1f) * maxY
                    }

                    draggingVerticalScrollbar = true
                    down.consume()
                    applyScrollY(down.position.y)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) {
                                applyScrollY(change.position.y)
                                change.consume()
                            }
                        }
                    } finally {
                        draggingVerticalScrollbar = false
                    }
                }
            }
            .pointerInput(
                state,
                isSplit,
                state.wordWrap,
                charWidth,
                unifiedGutterWidth,
                splitGutterWidth,
                scrollbarHitWidth,
                scrollbarMinThumb
            ) {
                if (state.wordWrap) return@pointerInput

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    val vw = viewportWidth.toFloat()
                    val vh = viewportHeight.toFloat()
                    val gestureScale = activePinchScale.coerceAtLeast(0.01f)
                    val paneWidth = paneTextWidth(vw) * gestureScale
                    val contentWidth =
                        state.maxContentWidth * gestureScale + settings.extraRightSpacePx(charWidth * gestureScale)
                    if (down.position.y < vh - scrollbarHitWidth || contentWidth <= paneWidth + 1f) return@awaitEachGesture

                    val maxScrollX = max(0f, contentWidth - paneWidth)
                    val sx = state.scrollX.coerceIn(0f, maxScrollX)
                    val [thumbLeft, thumbSize] = computeThumbGeometry(
                        viewportPx = vw - scrollbarTrackWidth,
                        contentPx = contentWidth,
                        scrollPx = sx,
                        minThumbPx = scrollbarMinThumb
                    ) ?: return@awaitEachGesture

                    val grabOffset = if (down.position.x in thumbLeft..(thumbLeft + thumbSize)) {
                        down.position.x - thumbLeft
                    } else {
                        thumbSize * 0.5f
                    }
                    val trackRange = max(1f, vw - scrollbarTrackWidth - thumbSize)

                    fun applyScrollX(pointerX: Float) {
                        state.scrollX = ((pointerX - grabOffset) / trackRange).coerceIn(0f, 1f) * maxScrollX
                    }

                    draggingHorizontalScrollbar = true
                    down.consume()
                    applyScrollX(down.position.x)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) {
                                applyScrollX(change.position.x)
                                change.consume()
                            }
                        }
                    } finally {
                        draggingHorizontalScrollbar = false
                    }
                }
            }
            .pointerInput(state, isSplit, lineHeight) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { position ->
                        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                        val rowIndex = ((position.y + state.scrollY) / lineHeight).toInt()
                            .coerceIn(0, rows.lastIndex.coerceAtLeast(0))
                        val side = if (isSplit) {
                            if (position.x < viewportWidth * 0.5f) DiffSide.Original else DiffSide.Modified
                        } else null

                        state.selectRowRange(rowIndex, rowIndex, side)
                    },
                    onDrag = { change, _ ->
                        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                        if (rows.isEmpty()) return@detectDragGesturesAfterLongPress

                        val pointerY = change.position.y
                        val rowIndex = ((pointerY + state.scrollY) / lineHeight).toInt().coerceIn(0, rows.lastIndex)
                        state.selectRowRange(state.selectedStartRow, rowIndex, state.selectionSide)

                        val viewportHeightF = viewportHeight.toFloat()
                        val maxScrollY = max(
                            0f,
                            rows.size * lineHeight - viewportHeightF + settings.extraBottomSpacePx(
                                lineHeight = lineHeight,
                                viewportHeight = viewportHeightF
                            )
                        )

                        if (pointerY < lineHeight * 1.5f) {
                            state.scrollY = (state.scrollY - lineHeight * 0.8f).coerceIn(0f, maxScrollY)
                        } else if (pointerY > viewportHeightF - lineHeight * 1.5f) {
                            state.scrollY = (state.scrollY + lineHeight * 0.8f).coerceIn(0f, maxScrollY)
                        }
                        change.consume()
                    },
                )
            }
            .diffCanvasScroll(
                verticalScroll = verticalScroll,
                horizontalScroll = horizontalScroll,
                verticalFling = verticalFling,
                horizontalFling = horizontalFling,
                pinching = pinching,
                draggingVerticalScrollbar = draggingVerticalScrollbar,
                draggingHorizontalScrollbar = draggingHorizontalScrollbar,
                wordWrap = state.wordWrap,
            )
            .pointerInput(state, isSplit, lineHeight) {
                detectTapGestures { position ->
                    focusRequester.requestFocus()

                    val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable
                    if (stickyHunkIndex >= 0 && position.y in 0f..lineHeight && state.editable) {
                        val hunk = state.result.hunks.getOrNull(stickyHunkIndex)
                        if (hunk != null) {
                            when {
                                position.x >= acceptHitLeft -> {
                                    state.acceptHunk(hunk); return@detectTapGestures
                                }

                                position.x in revertHitLeft..revertHitRight -> {
                                    state.revertHunk(hunk); return@detectTapGestures
                                }
                            }
                        }
                    }

                    val rowIndex = ((position.y + state.scrollY) / lineHeight).toInt()
                    if (!rows.readInto(rowIndex, tapScratchRow)) return@detectTapGestures

                    when {
                        tapScratchRow.kind == DiffRowKind.Collapsed && tapScratchRow.collapsedRangeIndex >= 0 -> {
                            state.toggleCollapsedRange(tapScratchRow.collapsedRangeIndex)
                        }

                        tapScratchRow.isHunkHeader && state.editable -> {
                            val hunk = state.result.hunks.getOrNull(tapScratchRow.hunkIndex) ?: return@detectTapGestures
                            when {
                                position.x >= acceptHitLeft -> state.acceptHunk(hunk)
                                position.x in revertHitLeft..revertHitRight -> state.revertHunk(hunk)
                            }
                        }

                        state.hasSelection -> state.clearSelection()
                    }
                }
            },
    ) {
        @Suppress("UNUSED_EXPRESSION")
        state.renderVersion

        val zoom = activePinchScale.coerceAtLeast(0.01f)
        val rows = if (isSplit) state.splitRowTable else state.unifiedRowTable

        drawRect(colors.background)

        if (rows.isEmpty()) return@Canvas

        val drawLineHeight = lineHeight * zoom
        val drawCharWidth = charWidth * zoom
        val drawPaddingX = horizontalPadding * zoom
        val drawNumColWidth = drawCharWidth * digits + lineNumberColumnPadding * zoom
        val drawUnifiedGutterWidth = drawNumColWidth * 2f + markerWidth * zoom
        val drawSplitGutterWidth = drawNumColWidth + splitGutterPadding * zoom
        val lineNumberRightInset = 4f * zoom
        val splitLineNumRightInset = 2f * zoom
        val paneWidth = if (isSplit) {
            size.width * 0.5f - drawSplitGutterWidth
        } else {
            size.width - drawUnifiedGutterWidth
        }

        val maxScrollY =
            max(0f, rows.size * drawLineHeight - size.height + settings.extraBottomSpacePx(drawLineHeight, size.height))
        val scrollY = if (zoom != 1f) {
            (pinchAnchorRow * drawLineHeight - pinchPivotY).coerceIn(0f, maxScrollY)
        } else {
            state.scrollY.coerceIn(0f, maxScrollY)
        }

        val wrapWidth = if (state.wordWrap) (size.width - unifiedGutterWidth - horizontalPadding * 2f).toInt()
            .coerceAtLeast(40) else 0
        val firstRow = (scrollY / drawLineHeight).toInt().coerceIn(0, rows.lastIndex)
        val lastRow = ((scrollY + size.height) / drawLineHeight).toInt().coerceIn(firstRow, rows.lastIndex)

        state.prefetchWindow(
            rows,
            firstRow - DIFF_OVERSCAN_ROWS,
            lastRow + DIFF_OVERSCAN_ROWS,
            measurer,
            textStyle,
            colors,
            styleTable,
            wrapWidthPx = wrapWidth,
        )
        val maxScrollX = if (state.wordWrap) 0f else max(
            0f,
            state.maxContentWidth * zoom - paneWidth + settings.extraRightSpacePx(drawCharWidth)
        )
        val scrollX = if (state.wordWrap) {
            0f
        } else if (zoom != 1f) {
            val drawTextStartX = if (isSplit) {
                (if (pinchAnchorRightPane) size.width * 0.5f else 0f) + drawSplitGutterWidth + drawPaddingX
            } else {
                drawUnifiedGutterWidth + drawPaddingX
            }
            (pinchAnchorColumn * drawCharWidth - (pinchPivotX - drawTextStartX).coerceAtLeast(0f))
                .coerceIn(0f, maxScrollX)
        } else {
            state.scrollX.coerceIn(0f, maxScrollX)
        }

        lineNumberPaint.textSize = fontPx * 0.84f * zoom
        val lineNumberFm = lineNumberPaint.fontMetrics

        val buttonPadding = 8.dp.toPx() * zoom
        val acceptLayout = if (state.editable) metaLayout("accept", "Accept", colors.diffGutterAdded) else null
        val revertLayout = if (state.editable) metaLayout("revert", "Revert", colors.diffGutterRemoved) else null

        if (acceptLayout != null && revertLayout != null) {
            acceptHitLeft = size.width - acceptLayout.size.width * zoom - buttonPadding * 2f
            revertHitRight = acceptHitLeft - buttonPadding * 0.5f
            revertHitLeft = revertHitRight - revertLayout.size.width * zoom - buttonPadding * 2f
        }

        val selectionRange = if (state.hasSelection) {
            min(state.selectedStartRow, state.selectedEndRow)..max(state.selectedStartRow, state.selectedEndRow)
        } else null
        val activeMatch: DiffMatch? = state.diffMatches.getOrNull(state.activeMatchIndex)
        val halfWidth = size.width * 0.5f

        var currentY = if (state.wordWrap) 0f else firstRow * drawLineHeight - scrollY
        val endIndex = if (state.wordWrap) rows.lastIndex else lastRow

        for (rowIndex in firstRow..endIndex) {
            if (!rows.readInto(rowIndex, drawScratchRow)) break
            val rowHeight = rowHeightFor(drawScratchRow) * zoom
            val rowTopY = currentY
            if (rowTopY > size.height) break

            currentY += rowHeight
            val baseline =
                rowTopY + (drawLineHeight - (lineNumberFontMetrics.bottom - lineNumberFontMetrics.top) * zoom) * 0.5f - lineNumberFontMetrics.top * zoom
            val isSelected = selectionRange != null && rowIndex in selectionRange

            if (drawScratchRow.kind == DiffRowKind.Collapsed) {
                drawRect(colors.diffHunkHeaderBg.copy(alpha = 0.72f), Offset(0f, rowTopY), Size(size.width, rowHeight))
                val label =
                    "... ${drawScratchRow.collapsedCount} unchanged line${if (drawScratchRow.collapsedCount == 1) "" else "s"} (tap to expand)"
                val collapsedLayout = metaLayout("col_${drawScratchRow.collapsedCount}", label, colors.linkColor)
                drawIntoCanvas { canvas ->
                    val nativeCanvas = canvas.nativeCanvas
                    nativeCanvas.withTranslation(
                        (size.width - collapsedLayout.size.width * zoom) * 0.5f,
                        rowTopY + (rowHeight - collapsedLayout.size.height * zoom) * 0.5f
                    ) {
                        if (zoom != 1f) scale(zoom, zoom)
                        collapsedLayout.multiParagraph.paint(canvas)
                    }
                }
                continue
            }

            if (drawScratchRow.isHunkHeader) {
                drawHunkHeaderRow(
                    state = state,
                    colors = colors,
                    hunkIndex = drawScratchRow.hunkIndex,
                    rowTopY = rowTopY,
                    rowHeight = rowHeight,
                    horizontalPadding = drawPaddingX,
                    buttonPadding = buttonPadding,
                    revertHitLeft = revertHitLeft,
                    acceptHitLeft = acceptHitLeft,
                    metaLayout = ::metaLayout,
                    revertLayout = revertLayout,
                    acceptLayout = acceptLayout,
                    zoom = zoom
                )
                continue
            }

            if (!isSplit) {
                val background = when (drawScratchRow.kind) {
                    DiffRowKind.Insert -> colors.diffAddedBg
                    DiffRowKind.Delete -> colors.diffRemovedBg
                    else -> null
                }

                if (background != null) drawRect(background, Offset(0f, rowTopY), Size(size.width, rowHeight))
                if (isSelected) drawRect(selectionBackground, Offset(0f, rowTopY), Size(size.width, rowHeight))

                drawRect(
                    color = colors.gutterBackground.copy(alpha = 0.7f),
                    topLeft = Offset(0f, rowTopY),
                    size = Size(drawUnifiedGutterWidth, rowHeight)
                )

                drawIntoCanvas { canvas ->
                    val nativeCanvas = canvas.nativeCanvas
                    lineNumberPaint.color = lineNumberArgb
                    if (drawScratchRow.oldLine >= 0) {
                        nativeCanvas.drawText(
                            lineNumberText(drawScratchRow.oldLine),
                            drawNumColWidth - lineNumberRightInset,
                            baseline,
                            lineNumberPaint
                        )
                    }
                    if (drawScratchRow.newLine >= 0) {
                        nativeCanvas.drawText(
                            lineNumberText(drawScratchRow.newLine),
                            drawNumColWidth * 2f - lineNumberRightInset,
                            baseline,
                            lineNumberPaint
                        )
                    }
                    when (drawScratchRow.kind) {
                        DiffRowKind.Insert -> {
                            lineNumberPaint.color = addedArgb
                            nativeCanvas.drawText(
                                "+",
                                drawUnifiedGutterWidth - lineNumberRightInset,
                                baseline,
                                lineNumberPaint
                            )
                        }

                        DiffRowKind.Delete -> {
                            lineNumberPaint.color = deletedArgb
                            nativeCanvas.drawText(
                                "−",
                                drawUnifiedGutterWidth - lineNumberRightInset,
                                baseline,
                                lineNumberPaint
                            )
                        }

                        else -> Unit
                    }
                }
                val isDelete = drawScratchRow.kind == DiffRowKind.Delete
                val layout = if (isDelete) {
                    state.oldLayoutCache.get(drawScratchRow.oldLine)?.layout
                } else {
                    state.newLayoutCache.get(drawScratchRow.newLine)?.layout
                }

                val matchSide = if (isDelete) DiffSide.Original else DiffSide.Modified
                val lineNumber = if (isDelete) drawScratchRow.oldLine else drawScratchRow.newLine
                val matches = (if (isDelete) state.findOldByLine else state.findNewByLine).get(lineNumber)

                if (layout != null) {
                    val textX = drawUnifiedGutterWidth + drawPaddingX - scrollX
                    val textY =
                        rowTopY + (if (state.wordWrap) 2f * zoom else (rowHeight - layout.size.height * zoom) * 0.5f)
                    clipRect(
                        left = drawUnifiedGutterWidth,
                        top = rowTopY,
                        right = size.width,
                        bottom = rowTopY + rowHeight
                    ) {
                        drawMatchHighlights(
                            matches = matches,
                            activeMatch = activeMatch,
                            side = matchSide,
                            line = lineNumber,
                            layout = layout,
                            textX = textX,
                            textY = textY,
                            matchBackground = matchBackground,
                            activeMatchBackground = activeMatchBackground,
                            zoom = zoom
                        )

                        drawIntoCanvas { canvas ->
                            val nativeCanvas = canvas.nativeCanvas
                            nativeCanvas.withTranslation(textX, textY) {
                                if (zoom != 1f) scale(zoom, zoom)
                                layout.multiParagraph.paint(canvas)
                            }
                        }
                    }
                }
            } else {
                val leftBackground = when (drawScratchRow.oldKind) {
                    DiffRowKind.Delete -> colors.diffRemovedBg
                    DiffRowKind.Empty -> colors.gutterBackground.copy(alpha = 0.55f)
                    else -> null
                }

                if (leftBackground != null) {
                    drawRect(
                        color = leftBackground,
                        topLeft = Offset(0f, rowTopY),
                        size = Size(halfWidth, rowHeight)
                    )
                }

                if (isSelected && state.selectionSide != DiffSide.Modified) {
                    drawRect(
                        color = selectionBackground,
                        topLeft = Offset(0f, rowTopY),
                        size = Size(halfWidth, rowHeight)
                    )
                }

                drawRect(
                    color = colors.gutterBackground.copy(alpha = 0.6f),
                    topLeft = Offset(0f, rowTopY),
                    size = Size(drawSplitGutterWidth, rowHeight)
                )

                if (drawScratchRow.oldLine >= 0) {
                    drawIntoCanvas { canvas ->
                        lineNumberPaint.color = lineNumberArgb
                        canvas.nativeCanvas.drawText(
                            lineNumberText(drawScratchRow.oldLine),
                            drawNumColWidth - splitLineNumRightInset,
                            baseline,
                            lineNumberPaint
                        )
                    }

                    state.oldLayoutCache.get(drawScratchRow.oldLine)?.layout?.let { layout ->
                        val textX = drawSplitGutterWidth + drawPaddingX - scrollX
                        val textY =
                            rowTopY + (if (state.wordWrap) 2f * zoom else (rowHeight - layout.size.height * zoom) * 0.5f)
                        clipRect(
                            left = drawSplitGutterWidth,
                            top = rowTopY,
                            right = halfWidth,
                            bottom = rowTopY + rowHeight
                        ) {
                            drawMatchHighlights(
                                matches = state.findOldByLine.get(drawScratchRow.oldLine),
                                activeMatch = activeMatch,
                                side = DiffSide.Original,
                                line = drawScratchRow.oldLine,
                                layout = layout,
                                textX = textX,
                                textY = textY,
                                matchBackground = matchBackground,
                                activeMatchBackground = activeMatchBackground,
                                zoom = zoom
                            )

                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                nativeCanvas.withTranslation(textX, textY) {
                                    if (zoom != 1f) {
                                        scale(zoom, zoom)
                                    }
                                    layout.multiParagraph.paint(canvas)
                                }
                            }
                        }
                    }
                }

                val rightBackground = when (drawScratchRow.newKind) {
                    DiffRowKind.Insert -> colors.diffAddedBg
                    DiffRowKind.Empty -> colors.gutterBackground.copy(alpha = 0.55f)
                    else -> null
                }

                if (rightBackground != null) {
                    drawRect(
                        color = rightBackground,
                        topLeft = Offset(halfWidth, rowTopY),
                        size = Size(halfWidth, rowHeight)
                    )
                }

                if (isSelected && state.selectionSide != DiffSide.Original) {
                    drawRect(
                        color = selectionBackground,
                        topLeft = Offset(halfWidth, rowTopY),
                        size = Size(halfWidth, rowHeight)
                    )
                }

                drawRect(
                    color = colors.gutterBackground.copy(alpha = 0.6f),
                    topLeft = Offset(halfWidth, rowTopY),
                    size = Size(drawSplitGutterWidth, rowHeight)
                )

                if (drawScratchRow.newLine >= 0) {
                    drawIntoCanvas { canvas ->
                        lineNumberPaint.color = lineNumberArgb
                        canvas.nativeCanvas.drawText(
                            lineNumberText(drawScratchRow.newLine),
                            halfWidth + drawNumColWidth - splitLineNumRightInset,
                            baseline,
                            lineNumberPaint
                        )
                    }

                    state.newLayoutCache.get(drawScratchRow.newLine)?.layout?.let { layout ->
                        val textX = halfWidth + drawSplitGutterWidth + drawPaddingX - scrollX
                        val textY =
                            rowTopY + (if (state.wordWrap) 2f * zoom else (rowHeight - layout.size.height * zoom) * 0.5f)
                        clipRect(
                            left = halfWidth + drawSplitGutterWidth,
                            top = rowTopY,
                            right = size.width,
                            bottom = rowTopY + rowHeight
                        ) {
                            drawMatchHighlights(
                                matches = state.findNewByLine.get(drawScratchRow.newLine),
                                activeMatch = activeMatch,
                                side = DiffSide.Modified,
                                line = drawScratchRow.newLine,
                                layout = layout,
                                textX = textX,
                                textY = textY,
                                matchBackground = matchBackground,
                                activeMatchBackground = activeMatchBackground,
                                zoom = zoom
                            )

                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                nativeCanvas.withTranslation(textX, textY) {
                                    if (zoom != 1f) scale(zoom, zoom)
                                    layout.multiParagraph.paint(canvas)
                                }
                            }
                        }
                    }
                }

                drawLine(
                    color = colors.gutterDivider,
                    start = Offset(halfWidth, rowTopY),
                    end = Offset(halfWidth, rowTopY + rowHeight),
                    strokeWidth = dividerWidth
                )
            }
        }

        rows.readInto(firstRow, drawScratchRow)

        val showSticky = !drawScratchRow.isHunkHeader && drawScratchRow.hunkIndex >= 0
        stickyHunkIndex = if (showSticky) drawScratchRow.hunkIndex else -1

        if (showSticky) {
            drawHunkHeaderRow(
                state = state,
                colors = colors,
                hunkIndex = drawScratchRow.hunkIndex,
                rowTopY = 0f,
                rowHeight = drawLineHeight,
                horizontalPadding = drawPaddingX,
                buttonPadding = buttonPadding,
                revertHitLeft = revertHitLeft,
                acceptHitLeft = acceptHitLeft,
                metaLayout = ::metaLayout,
                revertLayout = revertLayout,
                acceptLayout = acceptLayout,
                zoom = zoom
            )

            drawLine(
                color = colors.gutterDivider,
                start = Offset(0f, drawLineHeight),
                end = Offset(size.width, drawLineHeight),
                strokeWidth = dividerWidth
            )
        }

        val contentHeight = rows.size * drawLineHeight + settings.extraBottomSpacePx(drawLineHeight, size.height)

        if (contentHeight > size.height + 1f) {
            val trackLeft = size.width - scrollbarTrackWidth

            drawRect(
                color = colors.scrollbarTrack,
                topLeft = Offset(trackLeft, 0f),
                size = Size(scrollbarTrackWidth, size.height)
            )

            val totalRows = rows.size.coerceAtLeast(1).toFloat()
            val ticks = if (isSplit) state.splitTicks else state.unifiedTicks
            var tickIndex = 0

            while (tickIndex + 2 < ticks.size) {
                val startRow = ticks[tickIndex]
                val endRow = ticks[tickIndex + 1]
                val kindCode = ticks[tickIndex + 2]
                val tickColor = if (kindCode == 1) colors.diffGutterAdded else colors.diffGutterRemoved
                val tickY = (startRow / totalRows) * size.height
                val tickHeight = max(2f, ((endRow - startRow) / totalRows) * size.height)

                drawRect(
                    color = tickColor,
                    topLeft = Offset(trackLeft + 1f, tickY),
                    size = Size(scrollbarTrackWidth - 2f, tickHeight)
                )

                tickIndex += 3
            }

            computeThumbGeometry(size.height, contentHeight, scrollY, scrollbarMinThumb)?.let { [top, height] ->
                val thumbWidth = if (draggingVerticalScrollbar) scrollbarActiveWidth else scrollbarWidth

                drawRoundRect(
                    color = if (draggingVerticalScrollbar) colors.scrollbarThumbActive else colors.scrollbarThumb,
                    topLeft = Offset(size.width - thumbWidth - 2f, top),
                    size = Size(thumbWidth, height),
                    cornerRadius = scrollbarRadius,
                )
            }
        }

        if (!state.wordWrap) {
            val contentWidth = state.maxContentWidth * zoom + settings.extraRightSpacePx(drawCharWidth)

            if (contentWidth > paneWidth + 1f) {
                val trackWidth = size.width - scrollbarTrackWidth

                computeThumbGeometry(
                    viewportPx = trackWidth,
                    contentPx = contentWidth,
                    scrollPx = scrollX,
                    minThumbPx = scrollbarMinThumb
                )?.let { [left, width] ->
                    val thumbHeight = if (draggingHorizontalScrollbar) scrollbarActiveWidth else scrollbarWidth

                    drawRoundRect(
                        color = if (draggingHorizontalScrollbar) colors.scrollbarThumbActive else colors.scrollbarThumb,
                        topLeft = Offset(left, size.height - thumbHeight - 2f),
                        size = Size(width, thumbHeight),
                        cornerRadius = scrollbarRadius,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawHunkHeaderRow(
    state: DiffState,
    colors: EditorColors,
    hunkIndex: Int,
    rowTopY: Float,
    rowHeight: Float,
    horizontalPadding: Float,
    buttonPadding: Float,
    revertHitLeft: Float,
    acceptHitLeft: Float,
    metaLayout: (String, String, Color) -> TextLayoutResult,
    revertLayout: TextLayoutResult?,
    acceptLayout: TextLayoutResult?,
    zoom: Float = 1f,
) {
    val hunk = state.result.hunks.getOrNull(hunkIndex)
    val isActive = hunkIndex == state.activeHunkIndex

    drawRect(
        color = if (isActive) colors.popupSelectedBg.copy(alpha = 0.72f) else colors.diffHunkHeaderBg,
        topLeft = Offset(0f, rowTopY),
        size = Size(size.width, rowHeight),
    )
    if (hunk == null) return

    val headerText = "@@ -${hunk.oldStart + 1},${hunk.oldCount} +${hunk.newStart + 1},${hunk.newCount} @@"
    val headerLayout = metaLayout("h_$headerText", headerText, colors.diffHunkHeaderText)

    drawIntoCanvas { canvas ->
        val nativeCanvas = canvas.nativeCanvas
        nativeCanvas.withTranslation(
            horizontalPadding + 4f * zoom,
            rowTopY + (rowHeight - headerLayout.size.height * zoom) * 0.5f
        ) {
            if (zoom != 1f) scale(zoom, zoom)
            headerLayout.multiParagraph.paint(canvas)
        }
    }

    if (acceptLayout != null && revertLayout != null) {
        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas
            nativeCanvas.save()
            nativeCanvas.translate(
                revertHitLeft + buttonPadding,
                rowTopY + (rowHeight - revertLayout.size.height * zoom) * 0.5f
            )
            if (zoom != 1f) nativeCanvas.scale(zoom, zoom)
            revertLayout.multiParagraph.paint(canvas)
            nativeCanvas.restore()

            nativeCanvas.withTranslation(
                acceptHitLeft + buttonPadding,
                rowTopY + (rowHeight - acceptLayout.size.height * zoom) * 0.5f
            ) {
                if (zoom != 1f) scale(zoom, zoom)
                acceptLayout.multiParagraph.paint(canvas)
            }
        }
    }
}

private fun DrawScope.drawMatchHighlights(
    matches: List<DiffMatch>?,
    activeMatch: DiffMatch?,
    side: DiffSide,
    line: Int,
    layout: TextLayoutResult,
    textX: Float,
    textY: Float,
    matchBackground: Color,
    activeMatchBackground: Color,
    zoom: Float = 1f,
) {
    if (matches.isNullOrEmpty()) return
    val maxIndex = layout.layoutInput.text.length

    for (match in matches) {
        if (match.side != side || match.line != line) continue

        val start = match.startColumn.coerceIn(0, maxIndex)
        val end = match.endColumn.coerceIn(start, maxIndex)
        if (start >= end) continue

        val isActive = match == activeMatch
        val background = if (isActive) activeMatchBackground else matchBackground

        val startBox = layout.getBoundingBox(start)
        val endBox = layout.getBoundingBox(end - 1)

        if (startBox.top == endBox.top) {
            drawRect(
                color = background,
                topLeft = Offset(textX + startBox.left * zoom, textY + startBox.top * zoom),
                size = Size((endBox.right - startBox.left) * zoom, (startBox.bottom - startBox.top) * zoom)
            )
        } else {
            drawRect(
                color = background,
                topLeft = Offset(textX + startBox.left * zoom, textY + startBox.top * zoom),
                size = Size((layout.size.width - startBox.left) * zoom, (startBox.bottom - startBox.top) * zoom)
            )
            drawRect(
                color = background,
                topLeft = Offset(textX, textY + endBox.top * zoom),
                size = Size(endBox.right * zoom, (endBox.bottom - endBox.top) * zoom)
            )
        }
    }
}
