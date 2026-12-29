package com.itsvks.haumea.editor.internal.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.icons.ArrowDownward
import com.itsvks.haumea.editor.icons.ArrowUpward
import com.itsvks.haumea.editor.icons.CloseSmall
import com.itsvks.haumea.editor.icons.OpenInNew
import com.itsvks.haumea.editor.overlay.EditorPopups
import com.itsvks.haumea.editor.overlay.LinkMenuState
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.editor.vcs.VcsPopoverState
import com.itsvks.haumea.event.CodeActionSelect
import com.itsvks.haumea.event.Copy
import com.itsvks.haumea.event.Cut
import com.itsvks.haumea.event.LinkClick
import com.itsvks.haumea.event.LinkCopy
import com.itsvks.haumea.event.OpenChangeDiff
import com.itsvks.haumea.event.Paste
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.completion.CompletionItemKind
import com.itsvks.haumea.language.completion.buildHighlightedCompletionLabel
import com.itsvks.haumea.language.hover.HoverInfo
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.language.signature.SignatureHelp
import com.itsvks.haumea.language.signature.buildHighlightedSignature
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.util.getText
import com.itsvks.haumea.util.setText
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val OFF_SCREEN = IntOffset(-100_000, -100_000)

@Composable
internal fun PopupOverlays(
    state: EditorState,
    colors: EditorColors,
    fontFamily: FontFamily,
    popups: EditorPopups = EditorPopups(),
    showDocsInTextMenu: Boolean = true,
) {
    val completions = state.completions
    val hover = state.hoverInfo
    val signature = state.signatureHelp
    val actions = if (state.codeActionsPopupVisible) state.codeActions else emptyList()
    val linkMenu = state.activeLinkMenu
    val showTextMenu = state.textMenuVisible
    val vcsPopover = state.activeVcsPopover

    if (completions.isEmpty() &&
        hover == null &&
        signature == null &&
        actions.isEmpty() &&
        linkMenu == null &&
        !showTextMenu &&
        vcsPopover == null
    ) {
        return
    }

    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current

    val lineHeight = state.lineHeightPx.coerceAtLeast(24f)
    val marginPx = with(density) { 10.dp.roundToPx() }
    val handleClearancePx = with(density) { 26.dp.roundToPx() }
    val maxPopupWidth = (state.viewportWidth - marginPx * 2).coerceAtLeast(200)
    val minFallbackWidth = with(density) { 200.dp.roundToPx() }
    val gutterGapPx = with(density) { 4.dp.roundToPx() }
    val defaultBelowGap = with(density) { 4.dp.roundToPx() }
    val defaultAboveGap = with(density) { 6.dp.roundToPx() }
    val defaultEstimatedHeight = with(density) { 160.dp.roundToPx() }

    fun liveCodeLeftMargin(): Int {
        val gutterShift = if (state.settings.pinLineNumbers || state.settings.wordWrap) 0f else -state.scrollX
        val gutterRight = (state.gutterWidthPx + gutterShift).coerceAtLeast(0f).roundToInt()
        val candidate = (gutterRight + gutterGapPx).coerceAtLeast(marginPx)
        // stay right of the gutter when enough width remains, otherwise allow overlap on tiny viewports
        return if (state.viewportWidth - candidate - marginPx >= minFallbackWidth) candidate else marginPx
    }

    fun popupOffset(
        baseAnchor: Offset?,
        below: Boolean,
        estimatedWidth: Int,
        estimatedHeight: Int = defaultEstimatedHeight,
        belowGap: Int = defaultBelowGap,
        aboveGap: Int = defaultAboveGap,
        minLeft: Int = marginPx,
    ): IntOffset {
        if (baseAnchor == null) return OFF_SCREEN

        if (state.viewportHeight > 0 && (baseAnchor.y + lineHeight < 0f || baseAnchor.y > state.viewportHeight)) {
            return OFF_SCREEN
        }

        val availableWidth = (state.viewportWidth - minLeft - marginPx).coerceAtLeast(200)
        val clampedWidth = estimatedWidth.coerceAtMost(availableWidth)
        val x = baseAnchor.x.roundToInt().coerceIn(
            minLeft,
            (state.viewportWidth - clampedWidth - marginPx).coerceAtLeast(minLeft),
        )
        val spaceBelow = (state.viewportHeight - marginPx - (baseAnchor.y + lineHeight + belowGap))
            .roundToInt()
            .coerceAtLeast(0)
        val spaceAbove = (baseAnchor.y - aboveGap - marginPx)
            .roundToInt()
            .coerceAtLeast(0)
        val placeBelow = if (below) {
            estimatedHeight <= spaceBelow || spaceBelow >= spaceAbove
        } else {
            estimatedHeight > spaceAbove && spaceBelow > spaceAbove
        }
        val y = if (placeBelow) {
            val top = (baseAnchor.y + lineHeight + belowGap).roundToInt()
            top.coerceAtMost((state.viewportHeight - marginPx - estimatedHeight).coerceAtLeast(top))
        } else {
            (baseAnchor.y - estimatedHeight - aboveGap).roundToInt().coerceAtLeast(marginPx)
        }
        return IntOffset(x, y)
    }

    fun liveCaretAnchor(): Offset = state.screenPositionForDocumentOffset(state.cursor) ?: state.caretPopupAnchor

    if (vcsPopover != null) {
        VcsDiffPopover(
            popover = vcsPopover,
            state = state,
            colors = colors,
            fontFamily = fontFamily,
            maxPopupWidth = maxPopupWidth,
            customContent = popups.vcsDiffContent,
            copyText = { text -> scope.launch { clipboard.setText(text) } },
            resolveOffset = { measuredHeight, popWidth ->
                val liveY = state.screenPositionFor(vcsPopover.anchorLine, 0)?.y ?: return@VcsDiffPopover OFF_SCREEN
                val minLeft = liveCodeLeftMargin()
                popupOffset(
                    baseAnchor = Offset(minLeft.toFloat(), liveY),
                    below = true,
                    estimatedWidth = popWidth,
                    estimatedHeight = measuredHeight,
                    minLeft = minLeft,
                )
            },
        )
    }

    if (linkMenu != null) {
        LinkActionMenu(
            menu = linkMenu,
            state = state,
            colors = colors,
            fontFamily = fontFamily,
            maxPopupWidth = maxPopupWidth,
            customContent = popups.linkMenuContent,
            onOpenUri = { target ->
                try {
                    uriHandler.openUri(target)
                } catch (_: Exception) {
                }
            },
            onCopyText = { text -> scope.launch { clipboard.setText(text) } },
            resolveOffset = { measuredHeight, menuWidth ->
                val liveAnchor = state.screenPositionFor(linkMenu.anchorLine, linkMenu.anchorCol) ?: linkMenu.anchor
                popupOffset(liveAnchor, below = true, estimatedWidth = menuWidth, estimatedHeight = measuredHeight)
            },
        )
        return
    }

    if (showTextMenu) {
        FloatingTextMenu(
            state = state,
            colors = colors,
            showDocs = showDocsInTextMenu,
            customContent = popups.textMenuContent,
            onCopy = { text -> scope.launch { clipboard.setText(text) } },
            onPaste = {
                scope.launch {
                    val pasted = clipboard.getText()
                    if (pasted != null && !state.readOnly) {
                        state.insert(pasted)
                        state.emitEvent { Paste(pasted) }
                    } else if (state.hasSelection) {
                        state.anchor = state.cursor
                        state.imeSync?.invoke()
                    }
                    state.dismissTextMenu()
                }
            },
            resolveOffset = { barWidth, barHeight ->
                val startPos = state.screenPositionForDocumentOffset(state.selStart)
                val endPos = if (state.hasSelection) state.screenPositionForDocumentOffset(state.selEnd) else startPos

                val anchorPos = when {
                    startPos == null && endPos == null -> null
                    startPos == null -> endPos
                    endPos == null -> startPos

                    startPos.y + lineHeight < 0f && endPos.y > state.viewportHeight -> {
                        Offset(state.viewportWidth * 0.5f - barWidth * 0.5f, marginPx.toFloat())
                    }

                    startPos.y + lineHeight < 0f && endPos.y >= 0f -> endPos

                    abs(startPos.y - endPos.y) < 1f -> {
                        Offset((startPos.x + endPos.x) * 0.5f - barWidth * 0.5f, startPos.y)
                    }

                    else -> Offset(startPos.x, startPos.y)
                }

                popupOffset(
                    baseAnchor = anchorPos,
                    below = false,
                    estimatedWidth = barWidth,
                    estimatedHeight = barHeight,
                    belowGap = handleClearancePx,
                    aboveGap = with(density) { 8.dp.roundToPx() },
                )
            },
        )
        return
    }

    if (signature != null && signature.signatures.isNotEmpty()) {
        SignatureHelpPopup(
            signature = signature,
            colors = colors,
            fontFamily = fontFamily,
            customContent = popups.signatureHelpContent,
            onDismiss = { state.showSignatureHelp(null) },
            resolveOffset = { width, height ->
                val anchor = liveCaretAnchor()
                val centered = Offset((state.viewportWidth - width) * 0.5f, anchor.y)
                popupOffset(centered, below = false, estimatedWidth = width, estimatedHeight = height)
            },
        )
    }

    if (completions.isNotEmpty()) {
        val gutterStaticLeft = (state.gutterWidthPx.coerceAtLeast(0f).roundToInt() + gutterGapPx)
            .takeIf { state.settings.pinLineNumbers || state.settings.wordWrap }
            ?.coerceAtLeast(marginPx)
            ?.takeIf { state.viewportWidth - it - marginPx >= minFallbackWidth }
            ?: marginPx

        val maxCompWidth = with(density) {
            (state.viewportWidth - gutterStaticLeft - marginPx).coerceAtLeast(200).toDp()
        }.coerceAtMost(380.dp)

        val caretAnchor = liveCaretAnchor()
        val spaceBelowPx = (state.viewportHeight - marginPx - (caretAnchor.y + lineHeight + defaultBelowGap))
            .roundToInt()
            .coerceAtLeast(0)
        val spaceAbovePx = (caretAnchor.y - defaultAboveGap - marginPx)
            .roundToInt()
            .coerceAtLeast(0)
        val maxCompHeight = with(density) { maxOf(spaceBelowPx, spaceAbovePx).toDp() }.coerceIn(80.dp, 220.dp)

        CompletionPopup(
            items = completions,
            activeIndex = state.activeCompletionIndex,
            prefix = state.completionPrefix,
            colors = colors,
            fontFamily = fontFamily,
            maxWidth = maxCompWidth,
            maxHeight = maxCompHeight,
            customContent = popups.completionContent,
            customItemContent = popups.completionItemContent,
            onSelect = { item -> state.acceptCompletion(item) },
            resolveOffset = { width, height ->
                popupOffset(
                    baseAnchor = liveCaretAnchor(),
                    below = true,
                    estimatedWidth = width,
                    estimatedHeight = height,
                    belowGap = defaultBelowGap,
                    aboveGap = defaultAboveGap,
                    minLeft = liveCodeLeftMargin(),
                )
            },
        )
    } else if (actions.isNotEmpty()) {
        CodeActionsPopup(
            actions = actions,
            colors = colors,
            customItemContent = popups.codeActionItemContent,
            onSelect = { action ->
                state.emitEvent { CodeActionSelect(action) }
                state.showCodeActions(emptyList())
            },
            resolveOffset = { width, height ->
                popupOffset(
                    baseAnchor = liveCaretAnchor(),
                    below = true,
                    estimatedWidth = width,
                    estimatedHeight = height,
                    minLeft = liveCodeLeftMargin(),
                )
            },
        )
    } else if (hover != null) {
        HoverPopup(
            hover = hover,
            colors = colors,
            fontFamily = fontFamily,
            customContent = popups.hoverContent,
            onDismiss = { state.showHover(null) },
            resolveOffset = { width, height ->
                val anchor = hover.range?.let { (val startLine, val startColumn) ->
                    state.screenPositionFor(
                        line = startLine,
                        documentColumn = startColumn
                    )
                } ?: liveCaretAnchor()

                val centered = Offset((state.viewportWidth - width) * 0.5f, anchor.y)
                popupOffset(centered, below = false, estimatedWidth = width, estimatedHeight = height)
            },
        )
    }
}

@Composable
private fun PopupSurface(
    colors: EditorColors,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = colors.gutterBackground,
        border = BorderStroke(1.dp, colors.gutterDivider),
        shadowElevation = elevation,
        content = content,
    )
}

@Composable
private fun PopupDivider(color: Color) {
    HorizontalDivider(color = color, thickness = 1.dp)
}

@Composable
private fun VcsDiffPopover(
    popover: VcsPopoverState,
    state: EditorState,
    colors: EditorColors,
    fontFamily: FontFamily,
    maxPopupWidth: Int,
    customContent: (@Composable (
        popover: VcsPopoverState,
        revert: () -> Unit,
        copyOriginal: () -> Unit,
        stage: (() -> Unit)?,
        openDiff: () -> Unit,
        dismiss: () -> Unit,
    ) -> Unit)?,
    copyText: (String) -> Unit,
    resolveOffset: (measuredHeight: Int, popWidth: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    val hunk = popover.hunk
    val popWidth = with(density) { 296.dp.roundToPx() }.coerceAtMost(maxPopupWidth)
    var measuredHeight by remember { mutableIntStateOf(with(density) { 140.dp.roundToPx() }) }
    val supportsStage = state.vcsDiffProvider?.supportsStaging == true

    val onRevert: () -> Unit = { state.revertVcsHunk(hunk) }
    val onCopy: () -> Unit = {
        if (hunk.originalText.isNotEmpty()) copyText(hunk.originalText)
        state.dismissVcsPopover()
    }
    val onStage: (() -> Unit)? = if (supportsStage) {
        { state.stageVcsHunk(hunk) }
    } else null

    val onOpenDiff: () -> Unit = {
        state.dismissVcsPopover()
        state.emitEvent { OpenChangeDiff(hunk) }
    }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .onSizeChanged { measuredHeight = it.height }
            .offset { resolveOffset(measuredHeight, popWidth) }
            .width(with(density) { popWidth.toDp() }),
    ) {
        if (customContent != null) {
            customContent(popover, onRevert, onCopy, onStage, onOpenDiff) { state.dismissVcsPopover() }
        } else {
            val badgeColor = when (hunk.kind) {
                ChangeKind.Added -> colors.diffGutterAdded
                ChangeKind.Modified -> colors.diffGutterModified
                ChangeKind.Deleted -> colors.diffGutterRemoved
            }
            val hasMultiple = state.vcsHunks.size > 1
            val hunkIndex = state.vcsHunks.indexOfFirst { it == hunk }
            val rangeLabel = if (hasMultiple && hunkIndex >= 0) {
                "${hunkIndex + 1}/${state.vcsHunks.size} · ${hunk.displayRange}"
            } else {
                hunk.displayRange
            }

            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(badgeColor),
                    )

                    Text(
                        text = hunk.kind.name,
                        color = badgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )

                    Text(
                        text = rangeLabel,
                        color = colors.gutterText,
                        fontSize = 10.5.sp,
                        fontFamily = fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )

                    CompactHeaderIconButton(
                        icon = ArrowUpward,
                        contentDescription = "Previous change",
                        tint = if (hasMultiple) colors.text else colors.gutterText.copy(alpha = 0.35f),
                        enabled = hasMultiple,
                    ) {
                        state.moveCursorTo(state.buffer.lineStart(popover.anchorLine))
                        state.previousVcsChange()?.let { state.showVcsPopover(it, it.startLine) }
                    }

                    CompactHeaderIconButton(
                        icon = ArrowDownward,
                        contentDescription = "Next change",
                        tint = if (hasMultiple) colors.text else colors.gutterText.copy(alpha = 0.35f),
                        enabled = hasMultiple,
                    ) {
                        state.moveCursorTo(state.buffer.lineStart(popover.anchorLine))
                        state.nextVcsChange()?.let { state.showVcsPopover(it, it.startLine) }
                    }

                    CompactHeaderIconButton(
                        icon = CloseSmall,
                        contentDescription = "Close diff preview",
                        tint = colors.gutterText,
                        enabled = true,
                    ) {
                        state.dismissVcsPopover()
                    }
                }

                PopupDivider(colors.gutterDivider)

                if (hunk.originalText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .background(colors.diffRemovedBg)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = hunk.originalText,
                            color = colors.text,
                            fontFamily = fontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                } else if (hunk.kind == ChangeKind.Added && hunk.lineCount > 0) {
                    val addedText = remember(hunk, state.version) {
                        val lastLine = (state.lineCount - 1).coerceAtLeast(0)
                        val startLine = hunk.startLine.coerceIn(0, lastLine)
                        val endLine = (hunk.startLine + hunk.lineCount).coerceIn(startLine, state.lineCount)
                        state.buffer.lines(startLine, endLine).joinToString("\n")
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .background(colors.diffGutterAdded.copy(alpha = 0.12f))
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = addedText,
                            color = colors.text,
                            fontFamily = fontFamily,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                } else {
                    Text(
                        text = "${hunk.lineCount} added ${if (hunk.lineCount == 1) "line" else "lines"}",
                        color = colors.gutterText,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background.copy(alpha = 0.5f))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }

                PopupDivider(colors.gutterDivider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (!state.readOnly) {
                        VcsPopoverActionChip("Revert", colors.diffGutterRemoved, onRevert)
                    }
                    if (hunk.originalText.isNotEmpty()) {
                        VcsPopoverActionChip("Copy", colors.text, onCopy)
                    }
                    if (onStage != null) {
                        VcsPopoverActionChip("Stage", colors.diffGutterAdded, onStage)
                    }

                    val expandedInline = state.isVcsHunkExpandedInline(hunk)
                    VcsPopoverActionChip(
                        label = if (expandedInline) "Collapse" else "Inline",
                        accent = colors.text,
                    ) {
                        state.toggleVcsHunkInline(hunk)
                        state.dismissVcsPopover()
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.hasEventListeners) {
                        VcsPopoverActionChip("Diff", colors.linkColor, onOpenDiff)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(5.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun VcsPopoverActionChip(
    label: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun LinkActionMenu(
    menu: LinkMenuState,
    state: EditorState,
    colors: EditorColors,
    fontFamily: FontFamily,
    maxPopupWidth: Int,
    customContent: (@Composable (menu: LinkMenuState, dismiss: () -> Unit) -> Unit)?,
    onOpenUri: (String) -> Unit,
    onCopyText: (String) -> Unit,
    resolveOffset: (measuredHeight: Int, menuWidth: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    val link = menu.link
    val menuWidth = with(density) { 260.dp.roundToPx() }.coerceAtMost(maxPopupWidth)
    var measuredHeight by remember { mutableIntStateOf(with(density) { 64.dp.roundToPx() }) }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged { measuredHeight = it.height }
            .offset { resolveOffset(measuredHeight, menuWidth) }
            .widthIn(min = 190.dp, max = with(density) { menuWidth.toDp() }),
    ) {
        if (customContent != null) {
            customContent(menu) { state.dismissLinkMenu() }
        } else {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.background.copy(alpha = 0.35f))
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = link.target,
                        color = colors.gutterText,
                        fontFamily = fontFamily,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                    CompactHeaderIconButton(
                        icon = CloseSmall,
                        contentDescription = "Dismiss link menu",
                        tint = colors.gutterText,
                        enabled = true,
                    ) {
                        state.dismissLinkMenu()
                    }
                }

                PopupDivider(colors.gutterDivider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                state.dismissLinkMenu()
                                if (state.hasEventListeners) {
                                    state.emit(LinkClick(link))
                                } else {
                                    onOpenUri(link.target)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Open",
                            color = colors.linkColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Icon(
                            imageVector = OpenInNew,
                            contentDescription = null,
                            tint = colors.linkColor,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Copy", colors.text) {
                        onCopyText(link.target)
                        state.dismissLinkMenu()
                        state.emitEvent { LinkCopy(link) }
                    }
                    TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Select", colors.text) {
                        val lastLine = (state.lineCount - 1).coerceAtLeast(0)
                        val startLine = link.range.startLine.coerceIn(0, lastLine)
                        val endLine = link.range.endLine.coerceIn(startLine, lastLine)
                        val startOffset = state.buffer.lineStart(startLine) + link.range.startColumn
                        val endOffset = state.buffer.lineStart(endLine) + link.range.endColumn
                        state.selectRange(startOffset, endOffset)
                        state.dismissLinkMenu()
                        state.showTextMenu()
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingTextMenu(
    state: EditorState,
    colors: EditorColors,
    showDocs: Boolean,
    customContent: (@Composable (dismiss: () -> Unit) -> Unit)?,
    onCopy: (String) -> Unit,
    onPaste: () -> Unit,
    resolveOffset: (barWidth: Int, barHeight: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    val hasSelection = state.hasSelection
    val allSelected = hasSelection && state.selStart == 0 && state.selEnd == state.length
    var barWidth by remember { mutableIntStateOf(with(density) { 240.dp.roundToPx() }) }
    var barHeight by remember { mutableIntStateOf(with(density) { 36.dp.roundToPx() }) }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged {
                barWidth = it.width
                barHeight = it.height
            }
            .offset { resolveOffset(barWidth, barHeight) },
    ) {
        if (customContent != null) {
            customContent { state.dismissTextMenu() }
        } else {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var needsDivider = false

                if (hasSelection && !state.readOnly) {
                    TextMenuAction("Cut", colors.text) {
                        val cut = state.selectedText()
                        onCopy(cut)
                        state.insert("")
                        state.emitEvent { Cut(cut) }
                        state.dismissTextMenu()
                    }
                    needsDivider = true
                }
                if (hasSelection) {
                    if (needsDivider) TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Copy", colors.text) {
                        val copied = state.selectedText()
                        onCopy(copied)
                        if (state.hasSelection) {
                            state.anchor = state.cursor
                            state.imeSync?.invoke()
                        }
                        state.emitEvent { Copy(copied) }
                        state.dismissTextMenu()
                    }
                    needsDivider = true
                }
                if (!state.readOnly) {
                    if (needsDivider) TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Paste", colors.text, onPaste)
                    needsDivider = true
                }
                if (!allSelected && state.length > 0) {
                    if (needsDivider) TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Select all", colors.text) {
                        state.selectAll()
                        state.showTextMenu()
                    }
                    needsDivider = true
                }
                if (showDocs && state.hasEventListeners) {
                    if (needsDivider) TextMenuDivider(colors.gutterDivider)
                    TextMenuAction("Docs", colors.linkColor) {
                        val targetOffset = if (state.hasSelection) state.selStart else state.cursor
                        state.dismissTextMenu()
                        state.requestHoverAtOffset(targetOffset, HoverSource.TextMenu)
                    }
                }
            }
        }
    }
}

@Composable
private fun TextMenuAction(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = color,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    )
}

@Composable
private fun TextMenuDivider(color: Color) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(16.dp)
            .background(color),
    )
}

@Composable
private fun SignatureHelpPopup(
    signature: SignatureHelp,
    colors: EditorColors,
    fontFamily: FontFamily,
    customContent: (@Composable (help: SignatureHelp, dismiss: () -> Unit) -> Unit)?,
    onDismiss: () -> Unit,
    resolveOffset: (width: Int, height: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    val active = signature.signatures.getOrElse(signature.activeSignature) { signature.signatures.first() }
    var width by remember(signature) { mutableIntStateOf(with(density) { 260.dp.roundToPx() }) }
    var height by remember(signature) { mutableIntStateOf(with(density) { 56.dp.roundToPx() }) }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged {
                width = it.width
                height = it.height
            }
            .offset { resolveOffset(width, height) }
            .widthIn(min = 160.dp, max = 340.dp)
            .clickable(onClick = onDismiss),
    ) {
        if (customContent != null) {
            customContent(signature, onDismiss)
        } else {
            val param = active.parameters.getOrNull(signature.activeParameter)
            val paramDoc = param?.documentation
            val sigDoc = active.documentation
            val hasDocs = !paramDoc.isNullOrBlank() || !sigDoc.isNullOrBlank()

            Column {
                val highlightedLabel = remember(active, signature.activeParameter, colors.linkColor) {
                    buildHighlightedSignature(active, signature.activeParameter, colors.linkColor)
                }

                Text(
                    text = highlightedLabel,
                    color = colors.text,
                    fontFamily = fontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                )

                if (hasDocs) {
                    HorizontalDivider(
                        color = colors.gutterDivider.copy(alpha = 0.7f),
                        thickness = 1.dp,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background.copy(alpha = 0.35f))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (!paramDoc.isNullOrBlank()) {
                            val paramLabel = param.label.takeIf { it.isNotBlank() }
                            Text(
                                text = buildAnnotatedString {
                                    if (paramLabel != null) {
                                        withStyle(
                                            SpanStyle(
                                                color = colors.linkColor,
                                                fontFamily = fontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        ) {
                                            append("$paramLabel ")
                                        }
                                    }
                                    withStyle(SpanStyle(color = colors.text.copy(alpha = 0.9f))) {
                                        append(paramDoc)
                                    }
                                },
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (!sigDoc.isNullOrBlank() && sigDoc != paramDoc) {
                            Text(
                                text = sigDoc,
                                color = colors.gutterText,
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletionPopup(
    items: List<CompletionItem>,
    activeIndex: Int,
    prefix: String,
    colors: EditorColors,
    fontFamily: FontFamily,
    maxWidth: Dp,
    maxHeight: Dp,
    customContent: (@Composable (items: List<CompletionItem>, activeIndex: Int, onSelect: (CompletionItem) -> Unit) -> Unit)?,
    customItemContent: (@Composable (item: CompletionItem, selected: Boolean) -> Unit)?,
    onSelect: (CompletionItem) -> Unit,
    resolveOffset: (width: Int, height: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    var width by remember { mutableIntStateOf(with(density) { 260.dp.roundToPx() }) }
    var height by remember { mutableIntStateOf(with(density) { 180.dp.roundToPx() }) }

    LaunchedEffect(activeIndex, items.size) {
        if (items.isEmpty() || activeIndex !in items.indices) return@LaunchedEffect
        val layoutInfo = listState.layoutInfo
        val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }

        if (visibleItem == null) {
            listState.scrollToItem(activeIndex)
        } else {
            val viewportStart = layoutInfo.viewportStartOffset
            val viewportEnd = layoutInfo.viewportEndOffset
            val itemStart = visibleItem.offset
            val itemEnd = visibleItem.offset + visibleItem.size
            if (itemStart < viewportStart || itemEnd > viewportEnd) {
                listState.scrollToItem(activeIndex)
            }
        }
    }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged {
                width = it.width
                height = it.height
            }
            .offset { resolveOffset(width, height) }
            .widthIn(min = 220.dp.coerceAtMost(maxWidth), max = maxWidth)
            .heightIn(max = maxHeight),
    ) {
        if (customContent != null) {
            customContent(items, activeIndex, onSelect)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .background(colors.background.copy(alpha = 0.45f))
                    .clip(RoundedCornerShape(8.dp))
                    .padding(vertical = 3.dp),
            ) {
                itemsIndexed(items) { index, item ->
                    val selected = index == activeIndex
                    if (customItemContent != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(item) },
                        ) {
                            customItemContent(item, selected)
                        }
                    } else {
                        val hasDetail = !item.detail.isNullOrBlank()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (selected) colors.popupSelectedBg else Color.Transparent)
                                .clickable { onSelect(item) }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CompletionKindBadge(item.kind, colors)

                            Spacer(Modifier.width(7.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val labelText = remember(item.label, prefix, colors.linkColor) {
                                        buildHighlightedCompletionLabel(item.label, prefix, colors.linkColor)
                                    }
                                    Text(
                                        text = labelText,
                                        color = colors.text,
                                        fontFamily = fontFamily,
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = completionKindLabel(item.kind),
                                        color = colors.gutterText.copy(alpha = 0.75f),
                                        fontFamily = fontFamily,
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        maxLines = 1,
                                    )
                                }

                                if (hasDetail) {
                                    Text(
                                        text = item.detail.orEmpty(),
                                        color = colors.gutterText,
                                        fontFamily = fontFamily,
                                        fontSize = 9.5.sp,
                                        lineHeight = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun completionKindLabel(kind: CompletionItemKind): String = when (kind) {
    CompletionItemKind.Function -> "fn"
    CompletionItemKind.Method -> "method"
    CompletionItemKind.Class -> "class"
    CompletionItemKind.Struct -> "struct"
    CompletionItemKind.Interface -> "iface"
    CompletionItemKind.Variable -> "var"
    CompletionItemKind.Field -> "field"
    CompletionItemKind.Property -> "prop"
    CompletionItemKind.Keyword -> "kw"
    CompletionItemKind.Constant -> "const"
    CompletionItemKind.Enum -> "enum"
    CompletionItemKind.Snippet -> "snip"
    CompletionItemKind.Module -> "mod"
    CompletionItemKind.Constructor -> "ctor"
    CompletionItemKind.TypeParameter -> "type"
    CompletionItemKind.Text -> "text"
}

@Composable
private fun CompletionKindBadge(kind: CompletionItemKind, colors: EditorColors) {
    val kindColors = colors.completionKinds

    val [glyph, tint] = when (kind) {
        CompletionItemKind.Function, CompletionItemKind.Method -> "f" to kindColors.function
        CompletionItemKind.Class, CompletionItemKind.Struct -> "C" to kindColors.type
        CompletionItemKind.Interface -> "I" to kindColors.`interface`
        CompletionItemKind.Variable, CompletionItemKind.Field, CompletionItemKind.Property -> "v" to kindColors.variable
        CompletionItemKind.Keyword -> "k" to kindColors.keyword
        CompletionItemKind.Constant, CompletionItemKind.Enum -> "c" to kindColors.constant
        CompletionItemKind.Snippet -> "s" to kindColors.snippet
        CompletionItemKind.Module -> "m" to kindColors.module
        CompletionItemKind.Constructor -> "n" to kindColors.type
        CompletionItemKind.TypeParameter -> "T" to kindColors.type
        CompletionItemKind.Text -> "t" to kindColors.text
    }

    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(
                lineHeight = 10.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
        )
    }
}

@Composable
private fun CodeActionsPopup(
    actions: List<CodeAction>,
    colors: EditorColors,
    customItemContent: (@Composable (action: CodeAction) -> Unit)?,
    onSelect: (CodeAction) -> Unit,
    resolveOffset: (width: Int, height: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    var width by remember { mutableIntStateOf(with(density) { 240.dp.roundToPx() }) }
    var height by remember { mutableIntStateOf(with(density) { 140.dp.roundToPx() }) }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged {
                width = it.width
                height = it.height
            }
            .offset { resolveOffset(width, height) }
            .widthIn(min = 180.dp, max = 320.dp)
            .heightIn(max = 200.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .background(colors.background.copy(alpha = 0.45f))
                .clip(RoundedCornerShape(8.dp))
                .padding(vertical = 3.dp),
        ) {
            items(actions) { action ->
                if (customItemContent != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(action) },
                    ) {
                        customItemContent(action)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .clickable { onSelect(action) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (action.isPreferred) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(colors.linkColor),
                            )
                        }
                        Text(
                            text = action.title,
                            color = colors.text,
                            fontSize = 12.sp,
                            fontWeight = if (action.isPreferred) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HoverPopup(
    hover: HoverInfo,
    colors: EditorColors,
    fontFamily: FontFamily,
    customContent: (@Composable (info: HoverInfo, dismiss: () -> Unit) -> Unit)?,
    onDismiss: () -> Unit,
    resolveOffset: (width: Int, height: Int) -> IntOffset,
) {
    val density = LocalDensity.current
    var width by remember(hover) { mutableIntStateOf(with(density) { 260.dp.roundToPx() }) }
    var height by remember(hover) { mutableIntStateOf(with(density) { 100.dp.roundToPx() }) }

    PopupSurface(
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .onSizeChanged {
                width = it.width
                height = it.height
            }
            .offset { resolveOffset(width, height) }
            .widthIn(min = 140.dp, max = 340.dp)
            .heightIn(max = 220.dp),
    ) {
        if (customContent != null) {
            customContent(hover, onDismiss)
        } else {
            Text(
                text = hover.contents,
                color = colors.text,
                fontFamily = fontFamily,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
    }
}
