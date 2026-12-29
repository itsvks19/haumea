package com.itsvks.haumea.editor.diff

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.icons.ArrowDownward
import com.itsvks.haumea.editor.icons.ArrowUpward
import com.itsvks.haumea.editor.icons.CloseSmall
import com.itsvks.haumea.editor.icons.Redo
import com.itsvks.haumea.editor.icons.Undo
import com.itsvks.haumea.editor.icons.ViewColumn2
import com.itsvks.haumea.editor.icons.ViewStream
import com.itsvks.haumea.style.EditorColors
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun DiffToolbar(
    state: DiffState,
    colors: EditorColors,
    lineHeight: Float,
    isSplit: Boolean,
) {
    val diffResult = state.result
    val hunkCount = diffResult.hunks.size
    val hunkLabel = if (hunkCount == 0) "Identical" else "${state.activeHunkIndex + 1}/$hunkCount"
    val fontFamily = state.modified.settings.fontFamily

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
                    .background(colors.background.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .border(1.dp, colors.gutterDivider, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "+${diffResult.additions}",
                    color = colors.diffGutterAdded,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                )
                Text(
                    text = "−${diffResult.deletions}",
                    color = colors.diffGutterRemoved,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fontFamily,
                )
            }

            ToolbarDivider(colors)

            Text(
                text = hunkLabel,
                color = if (diffResult.isIdentical) colors.gutterText else colors.text,
                fontSize = 11.sp,
                fontFamily = fontFamily,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            DiffIconButton(
                icon = ArrowUpward,
                contentDescription = "Previous change",
                colors = colors,
                enabled = hunkCount > 0,
            ) {
                state.previousHunk(lineHeight, isSplit)
            }

            DiffIconButton(
                icon = ArrowDownward,
                contentDescription = "Next change",
                colors = colors,
                enabled = hunkCount > 0,
            ) {
                state.nextHunk(lineHeight, isSplit)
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

            ToolbarDivider(colors)

            DiffModeSegmentedButton(
                isSplit = isSplit,
                colors = colors,
                onModeChange = { state.mode = it },
            )

            ToolbarDivider(colors)

            DiffToolButton(
                label = "Find",
                colors = colors,
                active = state.showFindBar,
            ) {
                if (state.showFindBar) state.clearDiffFind() else state.openDiffFind()
            }

            DiffToolButton(
                label = "Wrap",
                colors = colors,
                active = state.wordWrap,
            ) {
                state.wordWrap = !state.wordWrap
            }

            DiffToolButton(
                label = "Ignore WS",
                colors = colors,
                active = state.ignoreWhitespace,
            ) {
                state.ignoreWhitespace = !state.ignoreWhitespace
            }

            DiffToolButton(
                label = if (state.collapseUnchanged) "Folded" else "Full",
                colors = colors,
                active = state.collapseUnchanged,
            ) {
                state.collapseUnchanged = !state.collapseUnchanged
            }

            if (state.editable) {
                ToolbarDivider(colors)

                DiffToolButton(
                    label = if (state.editingModified) "Diff View" else "Edit",
                    colors = colors,
                    active = state.editingModified,
                ) {
                    val enteringEdit = !state.editingModified
                    state.editingModified = enteringEdit
                    if (enteringEdit) {
                        if (state.showFindBar && state.findQuery.isNotEmpty()) {
                            state.modified.find(state.findQuery)
                        }
                    } else {
                        state.refreshDiff(sync = false)
                        if (state.showFindBar) {
                            val editorQuery = state.modified.searchState.query
                            if (editorQuery.isNotEmpty()) {
                                state.findInDiff(editorQuery, state.findMatchCase, isSplit)
                            }
                        }
                    }
                }

                if (hunkCount > 0) {
                    DiffToolButton(
                        label = "Revert All",
                        colors = colors,
                        isDestructive = true,
                    ) {
                        state.revertAllHunks()
                    }
                }
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
internal fun DiffFindBar(
    state: DiffState,
    colors: EditorColors,
    lineHeight: Float,
    isSplit: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val matchCount = state.diffMatches.size
    val matchLabel = when {
        state.findQuery.isEmpty() -> ""
        matchCount == 0 -> "0/0"
        else -> "${state.activeMatchIndex + 1}/$matchCount"
    }
    val fontFamily = state.modified.settings.fontFamily

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val searchState = rememberTextFieldState(state.findQuery)
            LaunchedEffect(Unit) {
                snapshotFlow { searchState.text }.collectLatest {
                    state.findInDiff(it.toString(), state.findMatchCase, isSplit)
                }
            }

            BasicTextField(
                state = searchState,
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(colors.cursor),
                textStyle = TextStyle(
                    color = colors.text,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFamily = fontFamily,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { state.nextMatch(lineHeight, isSplit) },
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .background(colors.background, RoundedCornerShape(6.dp))
                    .border(1.dp, colors.gutterDivider, RoundedCornerShape(6.dp))
                    .focusRequester(focusRequester),
                decorator = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.findQuery.isEmpty()) {
                            Text(
                                text = "Find in diff...",
                                color = colors.gutterText,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFamily = fontFamily,
                            )
                        }
                        innerTextField()
                    }
                },
            )

            if (matchLabel.isNotEmpty()) {
                Text(
                    text = matchLabel,
                    color = if (matchCount == 0) colors.diffGutterRemoved else colors.gutterText,
                    fontSize = 11.sp,
                    fontFamily = fontFamily,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            DiffToolButton("Aa", colors, active = state.findMatchCase) {
                state.findInDiff(state.findQuery, !state.findMatchCase, isSplit)
            }

            DiffIconButton(
                icon = ArrowUpward,
                contentDescription = "Previous match",
                colors = colors,
                enabled = matchCount > 0,
            ) {
                state.previousMatch(lineHeight, isSplit)
            }

            DiffIconButton(
                icon = ArrowDownward,
                contentDescription = "Next match",
                colors = colors,
                enabled = matchCount > 0,
            ) {
                state.nextMatch(lineHeight, isSplit)
            }

            DiffIconButton(
                icon = CloseSmall,
                contentDescription = "Close find bar",
                colors = colors,
            ) {
                state.clearDiffFind()
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
internal fun DiffSelectionBar(
    state: DiffState,
    colors: EditorColors,
    isSplit: Boolean,
    onCopy: () -> Unit,
) {
    val count = state.selectedRowCount()
    val sideLabel = when (state.selectionSide) {
        DiffSide.Original -> "before"
        DiffSide.Modified -> "after"
        null -> "lines"
    }
    val hasChanges = state.selectionHasChanges(isSplit)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.diffHunkHeaderBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "$count selected ($sideLabel)",
                color = colors.text,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )

            DiffToolButton("Copy", colors, onClick = onCopy)

            if (state.editable && hasChanges) {
                DiffToolButton("Revert Selected", colors, isDestructive = true) {
                    state.revertSelectedLines(isSplit)
                }
                DiffToolButton("Accept Selected", colors, active = true) {
                    state.acceptSelectedLines(isSplit)
                }
            }

            DiffToolButton("Clear", colors) { state.clearSelection() }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
internal fun DiffPaneHeader(
    title: String,
    subtitle: String,
    colors: EditorColors,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.diffHunkHeaderBg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Text(
            text = subtitle,
            color = colors.diffHunkHeaderText,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ToolbarDivider(colors: EditorColors) {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(18.dp)
            .background(colors.gutterDivider),
    )
}

@Composable
internal fun DiffIconButton(
    icon: ImageVector,
    contentDescription: String,
    colors: EditorColors,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val backgroundColor = if (active) colors.popupSelectedBg else Color.Transparent
    val iconTint = when {
        !enabled -> colors.gutterText.copy(alpha = 0.35f)
        active -> colors.linkColor
        else -> colors.text
    }

    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun DiffToolButton(
    label: String,
    colors: EditorColors,
    active: Boolean = false,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val backgroundColor = when {
        isDestructive && active -> colors.diffGutterRemoved.copy(alpha = 0.16f)
        active -> colors.popupSelectedBg
        else -> colors.background.copy(alpha = 0.45f)
    }
    val borderColor = when {
        !enabled -> colors.gutterDivider.copy(alpha = 0.35f)
        isDestructive && active -> colors.diffGutterRemoved.copy(alpha = 0.5f)
        isDestructive -> colors.diffGutterRemoved.copy(alpha = 0.3f)
        active -> colors.linkColor.copy(alpha = 0.35f)
        else -> colors.gutterDivider.copy(alpha = 0.5f)
    }
    val contentColor = when {
        !enabled -> colors.gutterText.copy(alpha = 0.4f)
        isDestructive -> colors.diffGutterRemoved
        active -> colors.linkColor
        else -> colors.text
    }

    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(6.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DiffModeSegmentedButton(
    isSplit: Boolean,
    colors: EditorColors,
    onModeChange: (DiffMode) -> Unit,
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
                .background(if (!isSplit) colors.popupSelectedBg else Color.Transparent)
                .clickable { onModeChange(DiffMode.Unified) }
                .semantics { contentDescription = "Unified diff view" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ViewStream,
                contentDescription = null,
                tint = if (!isSplit) colors.linkColor else colors.gutterText,
                modifier = Modifier.size(15.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isSplit) colors.popupSelectedBg else Color.Transparent)
                .clickable { onModeChange(DiffMode.SideBySide) }
                .semantics { contentDescription = "Side-by-side diff view" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ViewColumn2,
                contentDescription = null,
                tint = if (isSplit) colors.linkColor else colors.gutterText,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
