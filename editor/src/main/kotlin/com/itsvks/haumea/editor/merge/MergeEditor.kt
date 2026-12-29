package com.itsvks.haumea.editor.merge

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.CodeEditor
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.ExperimentalHaumeaApi
import com.itsvks.haumea.editor.diff.DiffIconButton
import com.itsvks.haumea.editor.diff.DiffToolButton
import com.itsvks.haumea.editor.diff.ToolbarDivider
import com.itsvks.haumea.editor.icons.ArrowDownward
import com.itsvks.haumea.editor.icons.ArrowUpward
import com.itsvks.haumea.editor.icons.Article
import com.itsvks.haumea.editor.icons.Redo
import com.itsvks.haumea.editor.icons.Undo
import com.itsvks.haumea.editor.icons.ViewColumn
import com.itsvks.haumea.editor.internal.maxScrollYPx
import com.itsvks.haumea.event.Event
import com.itsvks.haumea.style.EditorColors
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Displays a 3-way Git merge editor with read-only ours, base, and theirs panes above an editable
 * merged result editor.
 *
 * @param state Holds the merge inputs, conflict resolutions, layout mode, and actions.
 * @param modifier Modifier applied to the outer container.
 * @param colors Color palette used for syntax highlighting, conflict tinting, and toolbars.
 * @param showToolbar Whether to show the top toolbar with navigation and resolution actions.
 * @param onComplete Optional callback invoked with the final merged text when completed.
 * @param onEvent Optional callback invoked for editor events from the result editor.
 */
@ExperimentalHaumeaApi
@Composable
fun MergeEditor(
    state: MergeState,
    modifier: Modifier = Modifier,
    colors: EditorColors = EditorColors.dark(),
    showToolbar: Boolean = true,
    onComplete: ((String) -> Unit)? = null,
    onEvent: ((Event) -> Unit)? = null,
) {
    (val fontSize, val lineHeightMultiplier) = state.resultEditor.settings

    val density = LocalDensity.current
    val lineHeight = with(density) {
        (fontSize.value * lineHeightMultiplier.coerceIn(1.0f, 3.0f)).sp.toPx()
    }
    var selectedSourceTab by remember { mutableIntStateOf(0) } // 0 = Ours, 1 = Base, 2 = Theirs

    LaunchedEffect(state, colors) {
        state.applyThemeTints(colors)
    }

    Column(
        modifier = modifier
            .background(colors.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                val hasModifier = event.isCtrlPressed || event.isMetaPressed

                when {
                    event.key == Key.F7 && event.isShiftPressed -> {
                        state.previousConflict()
                        true
                    }

                    event.key == Key.F7 -> {
                        state.nextConflict()
                        true
                    }

                    hasModifier && event.key == Key.Z && event.isShiftPressed -> {
                        state.redo()
                    }

                    hasModifier && event.key == Key.Y -> {
                        state.redo()
                    }

                    else -> false
                }
            },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isThreePane = when (state.layoutMode) {
                MergeLayoutMode.Auto -> maxWidth >= 600.dp
                MergeLayoutMode.ThreePane -> true
                MergeLayoutMode.ResultOnly -> false
            }

            Column(modifier = Modifier.fillMaxSize()) {

                if (showToolbar) {
                    MergeToolbar(
                        state = state,
                        colors = colors,
                        isThreePane = isThreePane,
                        onComplete = onComplete,
                    )
                }

                if (state.pendingOverwriteAction != null) {
                    OverwriteWarningBar(state = state, colors = colors)
                }

                if (state.mergeResult.hasConflicts) {
                    ActiveConflictBar(state = state, colors = colors)
                }

                if (isThreePane) {
                    // Keep Ours, Base, and Theirs scrolled in lockstep
                    LaunchedEffect(state.ours, state.base, state.theirs) {
                        var syncing = false

                        fun syncFrom(source: EditorState, targets: List<EditorState>) {
                            launch {
                                snapshotFlow { source.scrollY to source.scrollX }
                                    .collectLatest { [scrollY, scrollX] ->
                                        if (syncing) return@collectLatest

                                        syncing = true
                                        try {
                                            for (target in targets) {
                                                val maxScrollY = target.maxScrollYPx(
                                                    lineHeight = lineHeight,
                                                    viewportHeightPx = target.viewportHeight.toFloat()
                                                )
                                                target.scrollY = scrollY.coerceIn(0f, maxScrollY)
                                                target.scrollX = scrollX.coerceAtLeast(0f)
                                            }
                                        } finally {
                                            syncing = false
                                        }
                                    }
                            }
                        }
                        syncFrom(state.ours, listOf(state.base, state.theirs))
                        syncFrom(state.base, listOf(state.ours, state.theirs))
                        syncFrom(state.theirs, listOf(state.ours, state.base))
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(0.48f)
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                MergePaneHeader(state.oursTitle, colors.diffGutterAdded, colors)

                                CodeEditor(
                                    state = state.ours,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    colors = colors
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
                                MergePaneHeader(state.baseTitle, colors.diffHunkHeaderText, colors)

                                CodeEditor(
                                    state = state.base,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    colors = colors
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
                                MergePaneHeader(state.theirsTitle, colors.linkColor, colors)

                                CodeEditor(
                                    state = state.theirs,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    colors = colors
                                )
                            }
                        }

                        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)

                        Column(
                            modifier = Modifier
                                .weight(0.52f)
                                .fillMaxWidth()
                        ) {
                            MergePaneHeader(
                                title = "${state.resultTitle} (editable)",
                                accent = if (state.isFullyResolved) colors.diffGutterAdded else colors.diffGutterRemoved,
                                colors = colors,
                            )

                            CodeEditor(
                                state = state.resultEditor,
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
                            .fillMaxSize()
                    ) {
                        if (state.layoutMode != MergeLayoutMode.ResultOnly) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.diffHunkHeaderBg)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SourceTabChip(
                                    state.oursTitle,
                                    selectedSourceTab == 0,
                                    colors.diffGutterAdded,
                                    colors
                                ) {
                                    selectedSourceTab = 0
                                }

                                SourceTabChip(
                                    state.baseTitle,
                                    selectedSourceTab == 1,
                                    colors.diffHunkHeaderText,
                                    colors
                                ) {
                                    selectedSourceTab = 1
                                }

                                SourceTabChip(
                                    state.theirsTitle,
                                    selectedSourceTab == 2,
                                    colors.linkColor,
                                    colors
                                ) {
                                    selectedSourceTab = 2
                                }
                            }

                            val previewState = when (selectedSourceTab) {
                                1 -> state.base
                                2 -> state.theirs
                                else -> state.ours
                            }

                            CodeEditor(
                                state = previewState,
                                modifier = Modifier
                                    .weight(0.40f)
                                    .fillMaxWidth(),
                                colors = colors,
                            )

                            HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
                        }

                        MergePaneHeader(
                            title = "${state.resultTitle} (editable)",
                            accent = if (state.isFullyResolved) colors.diffGutterAdded else colors.diffGutterRemoved,
                            colors = colors,
                        )

                        CodeEditor(
                            state = state.resultEditor,
                            modifier = Modifier
                                .weight(if (state.layoutMode == MergeLayoutMode.ResultOnly) 1f else 0.60f)
                                .fillMaxWidth(),
                            colors = colors,
                            onEvent = onEvent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MergeToolbar(
    state: MergeState,
    colors: EditorColors,
    isThreePane: Boolean,
    onComplete: ((String) -> Unit)?,
) {
    val total = state.mergeResult.conflicts.size
    val unresolved = state.unresolvedCount

    val statusText = when {
        total == 0 -> "Clean merge"
        unresolved == 0 -> "All $total resolved"
        else -> "$unresolved/$total conflicts"
    }

    val statusColor = if (unresolved == 0) colors.diffGutterAdded else colors.diffGutterRemoved
    val fontFamily = state.resultEditor.settings.fontFamily

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(28.dp)
                    .background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                    .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(statusColor),
                )

                Text(
                    text = statusText,
                    color = statusColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                    maxLines = 1,
                )
            }

            ToolbarDivider(colors)

            DiffIconButton(
                icon = ArrowUpward,
                contentDescription = "Previous conflict",
                colors = colors,
                enabled = total > 0,
            ) {
                state.previousConflict()
            }

            DiffIconButton(
                icon = ArrowDownward,
                contentDescription = "Next conflict",
                colors = colors,
                enabled = total > 0,
            ) {
                state.nextConflict()
            }

            ToolbarDivider(colors)

            DiffIconButton(
                icon = Undo,
                contentDescription = "Undo",
                colors = colors,
                enabled = state.canUndo,
            ) {
                state.undo()
            }

            DiffIconButton(
                icon = Redo,
                contentDescription = "Redo",
                colors = colors,
                enabled = state.canRedo,
            ) {
                state.redo()
            }

            if (total > 0) {
                ToolbarDivider(colors)

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DiffToolButton("All Ours", colors) { state.requestAcceptAllOurs() }
                    DiffToolButton("All Theirs", colors) { state.requestAcceptAllTheirs() }
                }
            }

            ToolbarDivider(colors)

            MergeLayoutSegmentedButton(
                isThreePane = isThreePane,
                colors = colors,
                onModeChange = { state.layoutMode = it },
            )

            ToolbarDivider(colors)

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DiffToolButton("diff3", colors, active = state.diff3Markers) {
                    state.requestToggleDiff3Markers()
                }
                DiffToolButton("Ignore WS", colors, active = state.ignoreWhitespace) {
                    state.requestToggleIgnoreWhitespace()
                }
            }

            if (state.hasManualEdits) {
                ToolbarDivider(colors)

                Text(
                    text = "Custom",
                    color = colors.linkColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (onComplete != null) {
                ToolbarDivider(colors)

                DiffToolButton(
                    label = "Apply Merge",
                    colors = colors,
                    active = state.isFullyResolved,
                    enabled = state.isFullyResolved,
                ) {
                    onComplete(state.buildFinalMergedText())
                }
            }
        }

        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
private fun MergeLayoutSegmentedButton(
    isThreePane: Boolean,
    colors: EditorColors,
    onModeChange: (MergeLayoutMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.background.copy(alpha = 0.45f))
            .border(1.dp, colors.gutterDivider.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isThreePane) colors.popupSelectedBg else Color.Transparent)
                .clickable { onModeChange(MergeLayoutMode.ThreePane) }
                .semantics { contentDescription = "3-pane merge view" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ViewColumn,
                contentDescription = null,
                tint = if (isThreePane) colors.linkColor else colors.gutterText,
                modifier = Modifier.size(15.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (!isThreePane) colors.popupSelectedBg else Color.Transparent)
                .clickable { onModeChange(MergeLayoutMode.ResultOnly) }
                .semantics { contentDescription = "Result only view" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Article,
                contentDescription = null,
                tint = if (!isThreePane) colors.linkColor else colors.gutterText,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun OverwriteWarningBar(
    state: MergeState,
    colors: EditorColors,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.diagnosticWarning.copy(alpha = 0.12f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(colors.diagnosticWarning),
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(3.5.dp))
                        .background(colors.diagnosticWarning),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Overwrite manual edits?",
                        color = colors.text,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Replaces custom changes in ${state.resultTitle}.",
                        color = colors.gutterText,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.background.copy(alpha = 0.55f))
                        .border(1.dp, colors.gutterDivider, RoundedCornerShape(6.dp))
                        .clickable { state.cancelPendingAction() }
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Cancel",
                        color = colors.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                DiffToolButton(
                    label = "Replace",
                    colors = colors,
                    isDestructive = true,
                    active = true,
                ) {
                    state.confirmPendingAction()
                }
            }
        }

        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
private fun ActiveConflictBar(
    state: MergeState,
    colors: EditorColors,
) {
    val total = state.mergeResult.conflicts.size
    val conflictIndex = state.activeConflictIndex.coerceIn(0, (total - 1).coerceAtLeast(0))
    val currentResolution = state.resolutions[conflictIndex] ?: ConflictResolution.Unresolved

    val [statusLabel, statusColor] = when (currentResolution) {
        ConflictResolution.Unresolved -> "Unresolved" to colors.diffGutterRemoved
        ConflictResolution.AcceptOurs -> "Using Ours" to colors.diffGutterAdded
        ConflictResolution.AcceptTheirs -> "Using Theirs" to colors.linkColor
        ConflictResolution.AcceptBothOursFirst -> "Both (O+T)" to colors.linkColor
        ConflictResolution.AcceptBothTheirsFirst -> "Both (T+O)" to colors.linkColor
        ConflictResolution.AcceptBase -> "Using Base" to colors.diffHunkHeaderText
        ConflictResolution.Custom -> "Custom edit" to colors.diagnosticWarning
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.diffHunkHeaderBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(statusColor),
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(26.dp)
                        .background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                        .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "${conflictIndex + 1}/$total",
                        color = colors.text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = state.resultEditor.settings.fontFamily,
                    )
                    Text(
                        text = "· $statusLabel",
                        color = statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }

                ToolbarDivider(colors)

                Text(
                    text = "Keep:",
                    color = colors.gutterText,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(end = 2.dp),
                )

                DiffToolButton(
                    label = "Ours",
                    colors = colors,
                    active = currentResolution == ConflictResolution.AcceptOurs,
                ) {
                    state.requestResolution(conflictIndex, ConflictResolution.AcceptOurs)
                }

                DiffToolButton(
                    label = "Theirs",
                    colors = colors,
                    active = currentResolution == ConflictResolution.AcceptTheirs,
                ) {
                    state.requestResolution(conflictIndex, ConflictResolution.AcceptTheirs)
                }

                DiffToolButton(
                    label = "Both (O->T)",
                    colors = colors,
                    active = currentResolution == ConflictResolution.AcceptBothOursFirst,
                ) {
                    state.requestResolution(conflictIndex, ConflictResolution.AcceptBothOursFirst)
                }

                DiffToolButton(
                    label = "Both (T->O)",
                    colors = colors,
                    active = currentResolution == ConflictResolution.AcceptBothTheirsFirst,
                ) {
                    state.requestResolution(conflictIndex, ConflictResolution.AcceptBothTheirsFirst)
                }

                DiffToolButton(
                    label = "Base",
                    colors = colors,
                    active = currentResolution == ConflictResolution.AcceptBase,
                ) {
                    state.requestResolution(conflictIndex, ConflictResolution.AcceptBase)
                }
            }
        }

        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
private fun MergePaneHeader(
    title: String,
    accent: Color,
    colors: EditorColors,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.diffHunkHeaderBg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(accent),
        )

        Text(
            text = title,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SourceTabChip(
    label: String,
    selected: Boolean,
    accent: Color,
    colors: EditorColors,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (selected) colors.popupSelectedBg else colors.background.copy(alpha = 0.45f),
            )
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.45f) else colors.gutterDivider.copy(alpha = 0.5f),
                shape = RoundedCornerShape(6.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(if (selected) accent else accent.copy(alpha = 0.45f)),
        )

        Text(
            text = label,
            color = if (selected) accent else colors.gutterText,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
