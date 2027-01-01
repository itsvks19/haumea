package com.itsvks.haumea.demo

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.itsvks.haumea.demo.ui.theme.JetBrainsMonoFontFamily
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.diff.DiffState
import com.itsvks.haumea.editor.diff.DirectDiffStateAccess
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.completion.CompletionItemKind
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.RenderWhitespace
import com.itsvks.haumea.style.cursor.CursorBlinking
import com.itsvks.haumea.style.cursor.CursorMovementMode
import com.itsvks.haumea.style.cursor.CursorStyle
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterMarker
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private enum class MenuPage(val depth: Int) {
    Main(0),
    File(1),
    Edit(1),
    View(1),
    Code(1),
}

private enum class OptionDialog {
    InlineDiagPosition,
    Whitespace,
    CursorStyle,
    CursorBlink,
    CursorMoveMode,
    VimInsertCursor,
    FontSize,
}

@Composable
fun EditorTopBar(
    workspace: EditorWorkspace,
    tab: EditorTab,
    colors: EditorColors,
    showFindBar: Boolean,
    showDiffView: Boolean,
    isLargeDiff: Boolean = false,
    showMergeView: Boolean = false,
    diffState: DiffState? = null,
    onToggleFind: () -> Unit,
    onToggleDiff: () -> Unit,
    onOpenLargeDiff: () -> Unit,
    onOpenMergeView: () -> Unit,
    onOpenSampleTab: (String) -> Unit,
    onStatus: (String) -> Unit,
) {
    @OptIn(DirectDiffStateAccess::class)
    val state = if (showDiffView && diffState != null) diffState.modified else tab.state

    val canUndo = if (showDiffView && diffState != null) diffState.canUndo else state.canUndo && !state.readOnly
    val canRedo = if (showDiffView && diffState != null) diffState.canRedo else state.canRedo && !state.readOnly

    val doUndo: () -> Unit = { if (showDiffView && diffState != null) diffState.undo() else state.undo() }
    val doRedo: () -> Unit = { if (showDiffView && diffState != null) diffState.redo() else state.redo() }

    var menuExpanded by remember { mutableStateOf(false) }
    var currentPage by remember { mutableStateOf(MenuPage.Main) }
    var optionDialog by remember { mutableStateOf<OptionDialog?>(null) }

    val closeMenu = { menuExpanded = false }

    LaunchedEffect(menuExpanded) {
        if (!menuExpanded) {
            delay(180.milliseconds)
            currentPage = MenuPage.Main
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Haumea",
                    color = colors.text,
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = tab.title,
                    color = colors.gutterText,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            TopBarIconButton(
                icon = Icons.AutoMirrored.Filled.CompareArrows,
                contentDescription = "Toggle Diff View",
                colors = colors,
                active = showDiffView && !showMergeView,
                onClick = onToggleDiff,
            )
            TopBarIconButton(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                colors = colors,
                enabled = canUndo,
                onClick = doUndo,
            )
            TopBarIconButton(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                colors = colors,
                enabled = canRedo,
                onClick = doRedo,
            )
            TopBarIconButton(
                icon = Icons.Default.Search,
                contentDescription = "Find & Replace",
                colors = colors,
                active = showFindBar,
                onClick = onToggleFind,
            )

            Box {
                TopBarIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    colors = colors,
                    active = menuExpanded,
                    onClick = {
                        currentPage = MenuPage.Main
                        menuExpanded = true
                    },
                )

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = closeMenu,
                    containerColor = colors.gutterBackground,
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, colors.gutterDivider),
                    modifier = Modifier.widthIn(min = 236.dp, max = 276.dp),
                ) {
                    AnimatedContent(
                        targetState = currentPage,
                        transitionSpec = {
                            val forward = targetState.depth >= initialState.depth
                            val slideOffset: (Int) -> Int = { fullWidth ->
                                if (forward) fullWidth / 3 else -fullWidth / 3
                            }
                            val exitOffset: (Int) -> Int = { fullWidth ->
                                if (forward) -fullWidth / 3 else fullWidth / 3
                            }

                            (slideInHorizontally(tween(180), initialOffsetX = slideOffset) +
                                    fadeIn(tween(150)))
                                .togetherWith(
                                    slideOutHorizontally(tween(160), targetOffsetX = exitOffset) +
                                            fadeOut(tween(100)),
                                )
                                .using(
                                    SizeTransform(
                                        clip = true,
                                        sizeAnimationSpec = { _, _ -> tween(200) },
                                    ),
                                )
                        },
                        label = "EditorMenuTransition",
                    ) { page ->
                        Column(modifier = Modifier.padding(vertical = 2.dp)) {
                            when (page) {
                                MenuPage.Main -> MainMenuItems(
                                    colors = colors,
                                    onOpenSubmenu = { currentPage = it },
                                )

                                MenuPage.File -> FileMenuItems(
                                    workspace = workspace,
                                    tab = tab,
                                    colors = colors,
                                    showDiffView = showDiffView,
                                    isLargeDiff = isLargeDiff,
                                    showMergeView = showMergeView,
                                    onBack = { currentPage = MenuPage.Main },
                                    onDismiss = closeMenu,
                                    onToggleDiff = onToggleDiff,
                                    onOpenLargeDiff = onOpenLargeDiff,
                                    onOpenMergeView = onOpenMergeView,
                                    onOpenSampleTab = onOpenSampleTab,
                                    onStatus = onStatus,
                                )

                                MenuPage.Edit -> EditMenuItems(
                                    state = state,
                                    colors = colors,
                                    canUndo = canUndo,
                                    canRedo = canRedo,
                                    showFindBar = showFindBar,
                                    onBack = { currentPage = MenuPage.Main },
                                    onDismiss = closeMenu,
                                    onUndo = doUndo,
                                    onRedo = doRedo,
                                    onToggleFind = onToggleFind,
                                    onStatus = onStatus,
                                )

                                MenuPage.View -> ViewMenuItems(
                                    workspace = workspace,
                                    colors = colors,
                                    onBack = { currentPage = MenuPage.Main },
                                    onOpenDialog = { dialog ->
                                        closeMenu()
                                        optionDialog = dialog
                                    },
                                )

                                MenuPage.Code -> CodeMenuItems(
                                    state = state,
                                    tab = tab,
                                    colors = colors,
                                    onBack = { currentPage = MenuPage.Main },
                                    onDismiss = closeMenu,
                                    onStatus = onStatus,
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }

    OptionSelectionDialog(
        dialog = optionDialog,
        workspace = workspace,
        colors = colors,
        onDismiss = { optionDialog = null },
    )
}

@Composable
private fun TopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    colors: EditorColors,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val bgColor = if (active) colors.popupSelectedBg else Color.Transparent
    val tint = when {
        !enabled -> colors.gutterText.copy(alpha = 0.35f)
        active -> colors.linkColor
        else -> colors.text.copy(alpha = 0.85f)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun IdeMenuItem(
    label: String,
    colors: EditorColors,
    enabled: Boolean = true,
    checked: Boolean? = null,
    badge: String? = null,
    showChevron: Boolean = false,
    onClick: () -> Unit,
) {
    val textColor = if (enabled) colors.text else colors.gutterText.copy(alpha = 0.4f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (checked != null) {
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = checked,
                    transitionSpec = {
                        (scaleIn(tween(140), initialScale = 0.6f) + fadeIn(tween(110)))
                            .togetherWith(scaleOut(tween(110), targetScale = 0.6f) + fadeOut(tween(90)))
                    },
                    label = "MenuCheckAnimation",
                ) { isChecked ->
                    if (isChecked) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = colors.linkColor,
                            modifier = Modifier.size(15.dp),
                        )
                    } else {
                        Spacer(modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Text(
            text = label,
            color = textColor,
            fontSize = 11.5.sp,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (badge != null) {
            Text(
                text = badge,
                color = colors.gutterText,
                fontSize = 10.sp,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .background(colors.background.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }

        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.gutterText,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun MenuDivider(colors: EditorColors) {
    HorizontalDivider(
        color = colors.gutterDivider.copy(alpha = 0.7f),
        thickness = 1.dp,
        modifier = Modifier.padding(vertical = 3.dp),
    )
}

@Composable
private fun SubmenuHeader(
    title: String,
    colors: EditorColors,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onBack)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "Back",
            tint = colors.linkColor,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            color = colors.text,
            fontSize = 12.sp,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
        )
    }
    MenuDivider(colors)
}

@Composable
private fun MainMenuItems(
    colors: EditorColors,
    onOpenSubmenu: (MenuPage) -> Unit,
) {
    val items = listOf(
        "File" to MenuPage.File,
        "Edit" to MenuPage.Edit,
        "View" to MenuPage.View,
        "Code" to MenuPage.Code,
    )
    items.forEach { (label, page) ->
        IdeMenuItem(
            label = label,
            colors = colors,
            showChevron = true,
            onClick = { onOpenSubmenu(page) },
        )
    }
}

@Composable
private fun FileMenuItems(
    workspace: EditorWorkspace,
    tab: EditorTab,
    colors: EditorColors,
    showDiffView: Boolean,
    isLargeDiff: Boolean,
    showMergeView: Boolean,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onToggleDiff: () -> Unit,
    onOpenLargeDiff: () -> Unit,
    onOpenMergeView: () -> Unit,
    onOpenSampleTab: (String) -> Unit,
    onStatus: (String) -> Unit,
) {
    SubmenuHeader(title = "File", colors = colors, onBack = onBack)

    IdeMenuItem("New Scratch Tab", colors) {
        onDismiss()
        val newTab = workspace.newUntitledTab()
        onStatus("Opened ${newTab.title}")
    }
    IdeMenuItem("Mark Saved", colors, enabled = tab.isDirty) {
        onDismiss()
        tab.markSaved()
        onStatus("Saved ${tab.title}")
    }
    MenuDivider(colors)
    IdeMenuItem("Open syntax.rs", colors, badge = "rs") {
        onDismiss()
        onOpenSampleTab("rust")
    }
    IdeMenuItem("Open Cargo.toml", colors, badge = "toml") {
        onDismiss()
        onOpenSampleTab("toml")
    }
    IdeMenuItem("Open Demo.kt", colors, badge = "kt") {
        onDismiss()
        onOpenSampleTab("kotlin")
    }
    IdeMenuItem("Open index.html", colors, badge = "link") {
        onDismiss()
        onOpenSampleTab("html")
    }
    IdeMenuItem("Open injections.js", colors, badge = "js") {
        onDismiss()
        onOpenSampleTab("injections")
    }
    MenuDivider(colors)
    IdeMenuItem(
        label = "Diff View",
        colors = colors,
        checked = showDiffView && !isLargeDiff && !showMergeView,
    ) {
        onDismiss()
        onToggleDiff()
    }
    IdeMenuItem(
        label = "Large Diff (~5k lines)",
        colors = colors,
        checked = showDiffView && isLargeDiff && !showMergeView,
    ) {
        onDismiss()
        onOpenLargeDiff()
    }
    IdeMenuItem(
        label = "3-Way Merge Demo",
        colors = colors,
        checked = showMergeView,
    ) {
        onDismiss()
        onOpenMergeView()
    }
    MenuDivider(colors)
    IdeMenuItem(
        label = "Close Current Tab",
        colors = colors,
        enabled = workspace.tabs.size > 1,
    ) {
        onDismiss()
        val name = tab.title
        if (workspace.closeTab(tab.id)) onStatus("Closed $name")
    }
}

@Composable
private fun EditMenuItems(
    state: EditorState,
    colors: EditorColors,
    canUndo: Boolean,
    canRedo: Boolean,
    showFindBar: Boolean,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleFind: () -> Unit,
    onStatus: (String) -> Unit,
) {
    SubmenuHeader(title = "Edit", colors = colors, onBack = onBack)

    IdeMenuItem("Undo", colors, enabled = canUndo) {
        onDismiss()
        onUndo()
    }
    IdeMenuItem("Redo", colors, enabled = canRedo) {
        onDismiss()
        onRedo()
    }
    IdeMenuItem("Find & Replace", colors, checked = showFindBar) {
        onDismiss()
        onToggleFind()
    }
    MenuDivider(colors)
    IdeMenuItem("Duplicate Line", colors, enabled = !state.readOnly) {
        onDismiss()
        state.duplicateLine()
    }
    IdeMenuItem("Delete Line", colors, enabled = !state.readOnly) {
        onDismiss()
        state.deleteLine()
    }
    IdeMenuItem("Move Line Up", colors, enabled = !state.readOnly) {
        onDismiss()
        state.moveLineUp()
    }
    IdeMenuItem("Move Line Down", colors, enabled = !state.readOnly) {
        onDismiss()
        state.moveLineDown()
    }
    IdeMenuItem("Toggle Line Comment", colors, enabled = !state.readOnly) {
        onDismiss()
        if (!state.toggleLineComment()) onStatus("No comment syntax for ${state.language.id}")
    }
    MenuDivider(colors)
    IdeMenuItem("Add Next Occurrence", colors) {
        onDismiss()
        val added = state.addNextOccurrence()
        onStatus(if (added) "${state.cursorCount} cursors active" else "No more occurrences")
    }
    IdeMenuItem("Add Cursor Below", colors) {
        onDismiss()
        val added = state.addCursorBelow()
        onStatus(if (added) "${state.cursorCount} cursors (type to edit all)" else "No line below")
    }
    IdeMenuItem("Select All Occurrences", colors) {
        onDismiss()
        val total = state.selectAllOccurrences()
        onStatus(if (total > 0) "$total occurrences selected" else "No word at cursor")
    }
    IdeMenuItem("Column Select Mode", colors, checked = state.columnSelectionMode) {
        val next = !state.columnSelectionMode
        state.setColumnSelectionMode(next)
        onStatus(if (next) "Drag to select a column box" else "Column select off")
    }
    if (state.hasMultipleCursors) {
        IdeMenuItem("Single Cursor", colors, badge = "${state.cursorCount}") {
            onDismiss()
            state.clearExtraCursors()
            onStatus("Single cursor")
        }
    }
}

@Composable
private fun ViewMenuItems(
    workspace: EditorWorkspace,
    colors: EditorColors,
    onBack: () -> Unit,
    onOpenDialog: (OptionDialog) -> Unit,
) {
    val settings = workspace.settings
    val diag = settings.inlineDiagnostics
    val cursor = settings.cursorOptions

    SubmenuHeader(title = "View", colors = colors, onBack = onBack)

    IdeMenuItem("Word Wrap", colors, checked = settings.wordWrap) {
        workspace.updateSettings { it.copy(wordWrap = !it.wordWrap) }
    }
    IdeMenuItem("Soft-Wrap Indent", colors, checked = settings.softWrapIndent) {
        workspace.updateSettings { it.copy(softWrapIndent = !it.softWrapIndent) }
    }
    IdeMenuItem("Pin Line Numbers", colors, checked = settings.pinLineNumbers) {
        workspace.updateSettings { it.copy(pinLineNumbers = !it.pinLineNumbers) }
    }
    IdeMenuItem("Sticky Lines", colors, checked = settings.stickyLines) {
        workspace.updateSettings { it.copy(stickyLines = !it.stickyLines) }
    }
    IdeMenuItem("Line Numbers", colors, checked = settings.showLineNumbers) {
        workspace.updateSettings { it.copy(showLineNumbers = !it.showLineNumbers) }
    }
    IdeMenuItem("Indent Guides", colors, checked = settings.showIndentGuides) {
        workspace.updateSettings { it.copy(showIndentGuides = !it.showIndentGuides) }
    }
    IdeMenuItem("Rainbow Brackets", colors, checked = settings.rainbowBrackets) {
        workspace.updateSettings { it.copy(rainbowBrackets = !it.rainbowBrackets) }
    }
    IdeMenuItem("Right Margin (80)", colors, checked = settings.rightMarginColumn > 0) {
        workspace.updateSettings {
            it.copy(rightMarginColumn = if (it.rightMarginColumn > 0) 0 else 80)
        }
    }
    IdeMenuItem("End of Line Glyphs", colors, checked = settings.showEndOfLine) {
        workspace.updateSettings { it.copy(showEndOfLine = !it.showEndOfLine) }
    }
    IdeMenuItem("Minimap", colors, checked = settings.minimap.enabled) {
        workspace.updateSettings {
            it.copy(minimap = it.minimap.copy(enabled = !it.minimap.enabled))
        }
    }
    IdeMenuItem("Scroll Beyond Last Line", colors, checked = settings.scrollBeyondLastLine) {
        workspace.updateSettings { it.copy(scrollBeyondLastLine = !it.scrollBeyondLastLine) }
    }
    MenuDivider(colors)
    IdeMenuItem("Inline Diagnostics", colors, checked = diag.enabled) {
        workspace.updateSettings {
            it.copy(inlineDiagnostics = it.inlineDiagnostics.copy(enabled = !it.inlineDiagnostics.enabled))
        }
    }
    IdeMenuItem("Diag Position", colors, badge = diag.position.name, showChevron = true) {
        onOpenDialog(OptionDialog.InlineDiagPosition)
    }
    IdeMenuItem("Diag: Current Line Only", colors, checked = diag.onlyCurrentLine) {
        workspace.updateSettings {
            it.copy(inlineDiagnostics = it.inlineDiagnostics.copy(onlyCurrentLine = !it.inlineDiagnostics.onlyCurrentLine))
        }
    }
    IdeMenuItem("Diag: Line Tint", colors, checked = diag.highlightLineBackground) {
        workspace.updateSettings {
            it.copy(
                inlineDiagnostics = it.inlineDiagnostics.copy(
                    highlightLineBackground = !it.inlineDiagnostics.highlightLineBackground,
                ),
            )
        }
    }
    IdeMenuItem("Diag: Show Multiple", colors, checked = diag.showMultiplePerLine) {
        workspace.updateSettings {
            it.copy(
                inlineDiagnostics = it.inlineDiagnostics.copy(
                    showMultiplePerLine = !it.inlineDiagnostics.showMultiplePerLine,
                ),
            )
        }
    }
    MenuDivider(colors)
    IdeMenuItem("Whitespace", colors, badge = settings.renderWhitespace.name, showChevron = true) {
        onOpenDialog(OptionDialog.Whitespace)
    }
    IdeMenuItem("Cursor Style", colors, badge = cursor.style.name, showChevron = true) {
        onOpenDialog(OptionDialog.CursorStyle)
    }
    IdeMenuItem("Cursor Blink", colors, badge = cursor.blinking.name, showChevron = true) {
        onOpenDialog(OptionDialog.CursorBlink)
    }
    IdeMenuItem("Smooth Cursor", colors, checked = cursor.smoothMovement) {
        workspace.updateSettings {
            it.copy(cursorOptions = it.cursorOptions.copy(smoothMovement = !it.cursorOptions.smoothMovement))
        }
    }
    IdeMenuItem("Cursor Move", colors, badge = cursor.movementMode.name, showChevron = true) {
        onOpenDialog(OptionDialog.CursorMoveMode)
    }
    MenuDivider(colors)
    IdeMenuItem("Vim Mode", colors, checked = settings.vim.enabled) {
        workspace.updateSettings {
            it.copy(vim = it.vim.copy(enabled = !it.vim.enabled))
        }
    }
    IdeMenuItem("Relative Line Numbers", colors, checked = settings.vim.relativeLineNumbers) {
        workspace.updateSettings {
            it.copy(vim = it.vim.copy(relativeLineNumbers = !it.vim.relativeLineNumbers))
        }
    }
    IdeMenuItem(
        "Vim Insert Cursor",
        colors,
        badge = settings.vim.cursorShapes.insert?.name ?: "Inherit",
        showChevron = true,
    ) {
        onOpenDialog(OptionDialog.VimInsertCursor)
    }
    MenuDivider(colors)
    IdeMenuItem("Dark Theme", colors, checked = workspace.isDarkTheme) {
        workspace.isDarkTheme = !workspace.isDarkTheme
    }
    IdeMenuItem("Font Size", colors, badge = "${settings.fontSize.value.toInt()}sp", showChevron = true) {
        onOpenDialog(OptionDialog.FontSize)
    }
}

@Composable
private fun CodeMenuItems(
    state: EditorState,
    tab: EditorTab,
    colors: EditorColors,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onStatus: (String) -> Unit,
) {
    val vcsCount = state.vcsHunks.size

    SubmenuHeader(title = "Code", colors = colors, onBack = onBack)

    IdeMenuItem("Fold Imports", colors) {
        onDismiss()
        state.foldImports()
    }
    IdeMenuItem("Fold All", colors) {
        onDismiss()
        state.foldAll()
    }
    IdeMenuItem("Unfold All", colors) {
        onDismiss()
        state.unfoldAll()
    }
    MenuDivider(colors)
    IdeMenuItem("Expand Selection", colors) {
        onDismiss()
        if (!state.expandSelection()) onStatus("Nothing to expand")
    }
    IdeMenuItem("Shrink Selection", colors) {
        onDismiss()
        if (!state.shrinkSelection()) onStatus("Selection stack empty")
    }
    MenuDivider(colors)
    IdeMenuItem("Show Completions", colors, checked = state.completions.isNotEmpty()) {
        if (state.completions.isNotEmpty()) {
            state.dismissPopups()
        } else {
            state.showCompletions(
                listOf(
                    CompletionItem("StyleId", CompletionItemKind.Enum, "enum"),
                    CompletionItem("from_capture_name", CompletionItemKind.Function, "fn(&str) -> StyleId"),
                    CompletionItem("priority", CompletionItemKind.Method, "const fn(self) -> u8"),
                    CompletionItem("CompiledLanguage", CompletionItemKind.Struct, "struct"),
                ),
            )
        }
    }
    IdeMenuItem("Ghost Text", colors, checked = state.inlineCompletion != null) {
        if (state.inlineCompletion != null) {
            state.dismissInlineCompletion()
        } else {
            state.showInlineCompletionAtCursor(
                " // inline suggestion\n    let preview = true;\n    println!(\"{}\", preview);",
            )
            onStatus("Ghost text active (Tab / Accept)")
        }
    }
    if (state.inlineCompletion != null) {
        IdeMenuItem("Accept Ghost Text", colors) {
            onDismiss()
            state.acceptInlineCompletion()
        }
    }
    IdeMenuItem(
        label = if (state.isSnippetActive) "Next Snippet Stop" else "Insert Snippet",
        colors = colors,
        enabled = !state.readOnly || state.isSnippetActive,
    ) {
        onDismiss()
        if (state.isSnippetActive) {
            state.nextSnippetStop()
        } else {
            state.insertSnippet("fn \${1:name}(\${2:arg}: \${3:i32}) -> \${3:i32} {\n    \$0\n}")
            onStatus("Snippet active (Tab / Shift+Tab)")
        }
    }
    MenuDivider(colors)
    IdeMenuItem(
        label = "Next VCS Change",
        colors = colors,
        badge = if (vcsCount > 0) "$vcsCount" else null,
        enabled = vcsCount > 0,
    ) {
        onDismiss()
        val hunk = state.nextVcsChange()
        if (hunk != null) onStatus("VCS ${hunk.kind.name}: ${hunk.displayRange}")
    }
    IdeMenuItem("Prev VCS Change", colors, enabled = vcsCount > 0) {
        onDismiss()
        val hunk = state.previousVcsChange()
        if (hunk != null) onStatus("VCS ${hunk.kind.name}: ${hunk.displayRange}")
    }
    IdeMenuItem("Reset VCS Baseline", colors, enabled = vcsCount > 0) {
        onDismiss()
        tab.commitVcsBaseline()
        onStatus("Committed baseline for ${tab.title}")
    }
    IdeMenuItem(
        label = if (state.isLinkedEditingActive) "Exit Linked Editing" else "Link Matching Tag",
        colors = colors,
        checked = state.isLinkedEditingActive,
    ) {
        if (state.isLinkedEditingActive) {
            state.clearLinkedEditing()
            onStatus("Linked editing cleared")
        } else {
            val linked = findMatchingTagRanges(state.text, state.cursor)
            if (linked != null) {
                state.setLinkedEditingRanges(linked)
                onStatus("Linked editing active (edit tag or press Esc)")
            } else {
                onStatus("Place caret on a paired HTML/XML tag name")
            }
        }
    }
    IdeMenuItem("Show Code Actions", colors, enabled = !state.readOnly) {
        onDismiss()
        val actions = refreshDemoCodeActions(state, showPopup = true)
        onStatus(
            if (actions.isNotEmpty()) "${actions.size} code action(s) available"
            else "No code actions on this line",
        )
    }
    IdeMenuItem("Toggle Vector Icon @ Caret", colors) {
        onDismiss()
        val line = state.cursorPosition().line
        state.toggleGutterMarker(
            GutterMarker(
                line = line,
                icon = GutterIcon.Vector(DemoGutterIcons.starVector, tint = Color(0xFFFFCA28)),
                tag = "vector",
                tooltip = "ImageVector star",
            ),
        )
        onStatus("Toggled ImageVector icon @ L${line + 1}")
    }
    MenuDivider(colors)
    IdeMenuItem("Read-Only", colors, checked = state.readOnly) {
        state.setReadOnly(!state.readOnly)
    }
}

@Composable
private fun OptionSelectionDialog(
    dialog: OptionDialog?,
    workspace: EditorWorkspace,
    colors: EditorColors,
    onDismiss: () -> Unit,
) {
    val settings = workspace.settings

    when (dialog) {
        null -> Unit

        OptionDialog.InlineDiagPosition -> RadioOptionDialog(
            title = "Inline Diagnostics Position",
            options = InlineDiagnosticsPosition.entries,
            selected = settings.inlineDiagnostics.position,
            colors = colors,
            onSelect = { pos ->
                workspace.updateSettings {
                    it.copy(inlineDiagnostics = it.inlineDiagnostics.copy(position = pos))
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        OptionDialog.Whitespace -> RadioOptionDialog(
            title = "Render Whitespace",
            options = RenderWhitespace.entries,
            selected = settings.renderWhitespace,
            colors = colors,
            onSelect = { mode ->
                workspace.updateSettings { it.copy(renderWhitespace = mode) }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        OptionDialog.CursorStyle -> RadioOptionDialog(
            title = "Cursor Style",
            options = CursorStyle.entries,
            selected = settings.cursorOptions.style,
            colors = colors,
            onSelect = { style ->
                workspace.updateSettings {
                    it.copy(cursorOptions = it.cursorOptions.copy(style = style))
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        OptionDialog.CursorBlink -> RadioOptionDialog(
            title = "Cursor Blinking",
            options = CursorBlinking.entries,
            selected = settings.cursorOptions.blinking,
            colors = colors,
            onSelect = { blink ->
                workspace.updateSettings {
                    it.copy(cursorOptions = it.cursorOptions.copy(blinking = blink))
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        OptionDialog.CursorMoveMode -> RadioOptionDialog(
            title = "Cursor Movement",
            options = CursorMovementMode.entries,
            selected = settings.cursorOptions.movementMode,
            colors = colors,
            onSelect = { mode ->
                workspace.updateSettings {
                    it.copy(cursorOptions = it.cursorOptions.copy(movementMode = mode))
                }
                onDismiss()
            },
            onDismiss = onDismiss,
        )

        OptionDialog.VimInsertCursor -> {
            val options = listOf("Inherit", "Line", "Block", "Underline")
            val current = settings.vim.cursorShapes.insert?.name ?: "Inherit"
            Dialog(onDismissRequest = onDismiss) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.gutterBackground,
                    border = BorderStroke(1.dp, colors.gutterDivider),
                    shadowElevation = 0.dp,
                ) {
                    Column {
                        Text(
                            text = "Vim Insert Cursor",
                            color = colors.text,
                            fontSize = 13.5.sp,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
                        Column(
                            modifier = Modifier
                                .selectableGroup()
                                .background(colors.background.copy(alpha = 0.45f))
                                .padding(vertical = 6.dp),
                        ) {
                            options.forEach { label ->
                                val isSelected = label == current
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 1.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isSelected) colors.popupSelectedBg else Color.Transparent)
                                        .selectable(
                                            selected = isSelected,
                                            role = Role.RadioButton,
                                            onClick = {
                                                val mapped = when (label) {
                                                    "Line" -> CursorStyle.Line
                                                    "Block" -> CursorStyle.Block
                                                    "Underline" -> CursorStyle.Underline
                                                    else -> null
                                                }
                                                workspace.updateSettings {
                                                    it.copy(
                                                        vim = it.vim.copy(
                                                            cursorShapes = it.vim.cursorShapes.copy(insert = mapped),
                                                        ),
                                                    )
                                                }
                                                onDismiss()
                                            },
                                        )
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) colors.linkColor else colors.text,
                                        fontSize = 12.sp,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = colors.linkColor,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        OptionDialog.FontSize -> FontSizeSliderDialog(
            currentSize = settings.fontSize.value,
            minSize = settings.minFontSize.value,
            maxSize = settings.maxFontSize.value,
            colors = colors,
            onSizeChange = { size ->
                workspace.updateSettings { it.copy(fontSize = size.sp) }
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun FontSizeSliderDialog(
    currentSize: Float,
    minSize: Float,
    maxSize: Float,
    colors: EditorColors,
    onSizeChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sliderState = rememberSliderState(
        value = currentSize.coerceIn(minSize, maxSize),
        trackRange = minSize..maxSize,
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.gutterBackground,
            border = BorderStroke(1.dp, colors.gutterDivider),
            shadowElevation = 0.dp,
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Font Size",
                        color = colors.text,
                        fontSize = 13.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${sliderState.value.toInt()}sp",
                        color = colors.linkColor,
                        fontSize = 12.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(colors.popupSelectedBg, RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }

                Spacer(Modifier.height(10.dp))

                Slider(
                    state = sliderState,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.linkColor,
                        activeTrackColor = colors.linkColor,
                        inactiveTrackColor = colors.gutterDivider,
                    ),
                    onValueChange = { newValue ->
                        val snapped = newValue.toInt().toFloat()
                        sliderState.value = snapped
                        onSizeChange(snapped)
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${minSize.toInt()}sp",
                        color = colors.gutterText,
                        fontSize = 10.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                    Text(
                        text = "${maxSize.toInt()}sp",
                        color = colors.gutterText,
                        fontSize = 10.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "Done",
                            color = colors.linkColor,
                            fontSize = 12.sp,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> RadioOptionDialog(
    title: String,
    options: List<T>,
    selected: T,
    colors: EditorColors,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.gutterBackground,
            border = BorderStroke(1.dp, colors.gutterDivider),
            shadowElevation = 0.dp,
        ) {
            Column {
                Text(
                    text = title,
                    color = colors.text,
                    fontSize = 13.5.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
                HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
                Column(
                    modifier = Modifier
                        .selectableGroup()
                        .background(colors.background.copy(alpha = 0.45f))
                        .padding(vertical = 6.dp),
                ) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 1.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) colors.popupSelectedBg else Color.Transparent)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option) },
                                )
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = option.name,
                                color = if (isSelected) colors.linkColor else colors.text,
                                fontSize = 12.sp,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = colors.linkColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
