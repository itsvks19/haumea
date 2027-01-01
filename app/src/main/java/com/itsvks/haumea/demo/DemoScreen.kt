package com.itsvks.haumea.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.demo.ui.theme.JetBrainsMonoFontFamily
import com.itsvks.haumea.editor.CodeEditor
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.ExperimentalHaumeaApi
import com.itsvks.haumea.editor.FindReplaceBar
import com.itsvks.haumea.editor.InternalHaumeaApi
import com.itsvks.haumea.editor.diff.DiffEditor
import com.itsvks.haumea.editor.diff.DiffState
import com.itsvks.haumea.editor.diff.DirectDiffStateAccess
import com.itsvks.haumea.editor.merge.MergeEditor
import com.itsvks.haumea.editor.merge.MergeState
import com.itsvks.haumea.editor.settings.InlineDiagnosticsOptions
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.event.ChangeHunkReverted
import com.itsvks.haumea.event.VimCommand
import com.itsvks.haumea.event.ChangeHunkStaged
import com.itsvks.haumea.event.CodeActionSelect
import com.itsvks.haumea.event.CodeLensClick
import com.itsvks.haumea.event.DiagnosticClick
import com.itsvks.haumea.event.DocumentColorClick
import com.itsvks.haumea.event.DoubleTap
import com.itsvks.haumea.event.FoldToggled
import com.itsvks.haumea.event.GutterClick
import com.itsvks.haumea.event.GutterIconClick
import com.itsvks.haumea.event.GutterIconLongClick
import com.itsvks.haumea.event.GutterLongClick
import com.itsvks.haumea.event.HoverExit
import com.itsvks.haumea.event.HoverRequest
import com.itsvks.haumea.event.InlayHintClick
import com.itsvks.haumea.event.InlineCompletionAccepted
import com.itsvks.haumea.event.InlineCompletionDismissed
import com.itsvks.haumea.event.LanguageChanged
import com.itsvks.haumea.event.LinkClick
import com.itsvks.haumea.event.LinkCopy
import com.itsvks.haumea.event.OpenChangeDiff
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.StickyLineClick
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.language.CodeLens
import com.itsvks.haumea.language.DocumentColor
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.completion.CompletionItemKind
import com.itsvks.haumea.language.completion.InsertTextFormat
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.language.highlight.DocumentHighlight
import com.itsvks.haumea.language.highlight.DocumentHighlightKind
import com.itsvks.haumea.language.hover.HoverInfo
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.language.hover.MarkupContent
import com.itsvks.haumea.language.hover.MarkupKind
import com.itsvks.haumea.language.inlay.InlayHint
import com.itsvks.haumea.language.inlay.InlayHintKind
import com.itsvks.haumea.language.signature.SignatureHelp
import com.itsvks.haumea.language.signature.SignatureInfo
import com.itsvks.haumea.language.signature.SignatureParameter
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterMarker
import com.itsvks.haumea.style.gutter.GutterSlot
import com.itsvks.haumea.style.gutter.asGutterIcon
import com.itsvks.haumea.syntax.SyntaxColors
import com.itsvks.haumea.text.LineEnding
import com.itsvks.haumea.text.TextRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(DirectDiffStateAccess::class, ExperimentalHaumeaApi::class)
@Composable
fun DemoScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var status by remember { mutableStateOf<String?>(null) }

    val [tomlLanguage, tomlSource] = remember(context) { registerCustomTomlLanguage(context) }

    val sampleRust by produceState("") {
        withContext(Dispatchers.IO) {
            value = DemoSamples.rust(context)
        }
    }
    val sampleToml by produceState("") {
        withContext(Dispatchers.IO) {
            value = DemoSamples.toml(context)
        }
    }
    val sampleKotlin by produceState("") {
        withContext(Dispatchers.IO) {
            value = DemoSamples.kotlin(context)
        }
    }
    val sampleHtml by produceState("") {
        withContext(Dispatchers.IO) {
            value = DemoSamples.html(context)
        }
    }
    val sampleInjections by produceState("") {
        withContext(Dispatchers.IO) {
            value = DemoSamples.injections(context)
        }
    }

    var showFindBar by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showDiffView by remember { mutableStateOf(false) }
    var useLargeDiff by remember { mutableStateOf(false) }
    var useVcsDiff by remember { mutableStateOf(false) }
    var largeDiffState by remember { mutableStateOf<DiffState?>(null) }
    var vcsDiffState by remember { mutableStateOf<DiffState?>(null) }
    var showMergeView by remember { mutableStateOf(false) }
    var mergeState by remember { mutableStateOf<MergeState?>(null) }

    fun createSampleTab(key: String): Pair<String, Pair<String, EditorState>> {
        return when (key) {
            "toml" -> "toml" to ("Cargo.toml" to EditorState(
                initialText = sampleToml,
                language = tomlLanguage,
            ))

            "kotlin" -> "kotlin" to ("Demo.kt" to EditorState(
                initialText = sampleKotlin,
                language = Language.Kotlin,
            ))

            "html" -> "html" to ("index.html" to EditorState(
                initialText = sampleHtml,
                language = Language.PlainText,
            ).apply {
                attachHtmlLinkedEditing()
            })

            "injections" -> "injections" to ("injections.js" to EditorState(
                initialText = sampleInjections,
                language = Language.JavaScript,
            ))

            else -> "rust" to ("syntax.rs" to EditorState(
                initialText = sampleRust,
                language = Language.Rust,
            ).apply {
                applyRustDemoDecorations()
            })
        }
    }

    val workspace = rememberDemoWorkspace(
        sampleRust = sampleRust,
        sampleToml = sampleToml,
        sampleHtml = sampleHtml,
        sampleKotlin = sampleKotlin,
        sampleInjections = sampleInjections,
        tomlLanguage = tomlLanguage
    )
    val diffState = rememberDiffState(workspace, sampleRust)

    DisposableEffect(workspace) {
        onDispose {
            diffState.close()
            largeDiffState?.close()
            vcsDiffState?.close()
            mergeState?.close()
            workspace.closeAll()
        }
    }

    LaunchedEffect(workspace.settings, largeDiffState, vcsDiffState, mergeState) {
        diffState.updateSettings(workspace.settings)
        largeDiffState?.updateSettings(workspace.settings)
        vcsDiffState?.updateSettings(workspace.settings)
        mergeState?.updateSettings(workspace.settings)
    }

    val activeDiffState = when {
        useVcsDiff && vcsDiffState != null -> vcsDiffState!!
        useLargeDiff && largeDiffState != null -> largeDiffState!!
        else -> diffState
    }

    val activeTab = workspace.activeTab ?: return
    val state = activeTab.state
    val colorScheme = MaterialTheme.colorScheme
    val selectionColors = LocalTextSelectionColors.current
    val editorColors = (if (workspace.isDarkTheme) EditorColors.dark() else EditorColors.light())
        .copy(
            background = colorScheme.background,
            gutterBackground = colorScheme.background,
            text = colorScheme.onBackground,
            gutterText = colorScheme.onPrimaryContainer,
            selection = selectionColors.backgroundColor,
            selectionHandle = selectionColors.handleColor,
            popupBg = colorScheme.surfaceColorAtElevation(1.dp)
        )

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            EditorTopBar(
                workspace = workspace,
                tab = activeTab,
                colors = editorColors,
                showFindBar = showFindBar,
                showDiffView = showDiffView && !showMergeView,
                isLargeDiff = useLargeDiff,
                showMergeView = showMergeView,
                diffState = activeDiffState,
                onToggleFind = {
                    showFindBar = !showFindBar
                    if (showFindBar && state.hasSelection) {
                        state.find(state.selectedText())
                    } else if (!showFindBar) {
                        state.clearSearch()
                    }
                },
                onToggleDiff = {
                    showMergeView = false
                    if (showDiffView && (useLargeDiff || useVcsDiff)) {
                        useLargeDiff = false
                        useVcsDiff = false
                        status = "Small diff (syntax.rs)"
                    } else {
                        useLargeDiff = false
                        useVcsDiff = false
                        showDiffView = !showDiffView
                        status = if (showDiffView) "Diff editor (Unified / Split / Edit)" else "Editor view"
                    }
                },
                onOpenLargeDiff = {
                    val t0 = System.nanoTime()
                    val ds = largeDiffState ?: run {
                        (val original, val modified) = LargeDiffSample.generate(blockCount = 250)
                        DiffState(
                            originalText = original,
                            modifiedText = modified,
                            language = Language.Rust,
                            settings = workspace.settings,
                            originalTitle = "engine_large.rs (HEAD)",
                            modifiedTitle = "engine_large.rs (Working)",
                        ).also { largeDiffState = it }
                    }
                    val ms = (System.nanoTime() - t0) / 1_000_000.0
                    showMergeView = false
                    useVcsDiff = false
                    useLargeDiff = true
                    showDiffView = true
                    status = String.format(
                        Locale.US,
                        "Large diff: %d/%d lines, %d hunks (+%d −%d) in %.1f ms",
                        ds.original.lineCount,
                        ds.modified.lineCount,
                        ds.result.hunks.size,
                        ds.result.additions,
                        ds.result.deletions,
                        ms,
                    )
                },
                onOpenMergeView = {
                    val ms = mergeState ?: MergeState(
                        baseText = DemoSamples.mergeBase(context),
                        oursText = DemoSamples.mergeOurs(context),
                        theirsText = DemoSamples.mergeTheirs(context),
                        language = Language.Rust,
                        settings = workspace.settings,
                        oursTitle = "Ours (HEAD)",
                        baseTitle = "Base (merge-base)",
                        theirsTitle = "Theirs (feature/compression)",
                        resultTitle = "config.rs",
                    ).also { mergeState = it }

                    showDiffView = false
                    showMergeView = true
                    status =
                        "3-way merge: ${ms.unresolvedCount} conflict(s), ${ms.mergeResult.autoMergedBoth} convergent"
                },
                onOpenSampleTab = { key ->
                    showMergeView = false
                    showDiffView = false
                    val [id, titleAndState] = createSampleTab(key)
                    val [title, newState] = titleAndState
                    workspace.addTab(id, title, newState, select = true)
                    status = if (key == "toml") tomlSource else "Opened $title"
                },
                onStatus = { status = it }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .fillMaxSize(),
        ) {
            if (showMergeView && mergeState != null) {
                MergeEditor(
                    state = mergeState!!,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    colors = editorColors,
                    onComplete = { mergedText ->
                        val newState = EditorState(
                            initialText = mergedText,
                            language = Language.Rust,
                            settings = workspace.settings,
                        )
                        workspace.addTab(
                            "merged_${System.currentTimeMillis()}",
                            "config.rs (merged)",
                            newState,
                            select = true
                        )
                        showMergeView = false
                        status = "Merge applied to new tab config.rs (merged)"
                    },
                )
            } else if (showDiffView) {
                DiffEditor(
                    state = activeDiffState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    colors = editorColors,
                )
            } else {
                EditorTabBar(
                    workspace = workspace,
                    colors = editorColors,
                    onNewTab = {
                        val created = workspace.newUntitledTab()
                        status = "Opened ${created.title}"
                    },
                    onCloseTab = { tab ->
                        val name = tab.title
                        if (workspace.closeTab(tab.id)) status = "Closed $name"
                    },
                )
                EditorBreadcrumbBar(
                    state = state,
                    colors = editorColors,
                    onOpenOutline = { showOutline = true },
                    onJump = { (val name, val selectionLine) -> status = "Jumped to $name @ L${selectionLine + 1}" },
                )
                if (showOutline) {
                    DocumentOutlineDialog(
                        state = state,
                        colors = editorColors,
                        onDismiss = { showOutline = false },
                        onSelect = { (val name, val selectionLine) ->
                            status = "Outline -> $name @ L${selectionLine + 1}"
                        },
                    )
                }
                if (showFindBar) {
                    FindReplaceBar(
                        state = state,
                        colors = editorColors,
                        onClose = {
                            showFindBar = false
                            state.clearSearch()
                        },
                        onStatus = { status = it },
                    )
                }

                CodeEditor(
                    state = state,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    colors = editorColors,
                    onFontSizeChange = { nextSize ->
                        workspace.updateSettings { it.copy(fontSize = nextSize) }
                    },
                    onEvent = { event ->
                        when (event) {
                            is LinkClick -> {
                                status = "Opened: ${event.link.target}"
                                try {
                                    uriHandler.openUri(event.link.target)
                                } catch (_: Exception) {
                                }
                            }

                            is LinkCopy -> status = "Copied: ${event.link.target}"
                            is GutterClick -> {
                                if (event.slot == GutterSlot.LineNumber) {
                                    state.toggleGutterMarker(
                                        GutterMarker(line = event.line, icon = GutterIcon.Breakpoint(), tag = "bp")
                                    )
                                    status = "Breakpoint toggled @ L${event.line + 1}"
                                }
                            }

                            is GutterLongClick -> {
                                status =
                                    "Gutter long-press @ L${event.line + 1} (${event.slot}${event.marker?.tag?.let { ", $it" } ?: ""})"
                            }

                            is GutterIconClick -> {
                                status =
                                    "Icon click @ L${event.line + 1}: ${event.marker.tag ?: event.marker.tooltip ?: event.marker.icon::class.simpleName}"
                            }

                            is GutterIconLongClick -> {
                                status =
                                    "Icon long-press @ L${event.line + 1}: ${event.marker.tag ?: event.marker.icon::class.simpleName}"
                            }

                            is InlayHintClick -> status = "Inlay: ${event.hint.label}"
                            is DocumentColorClick -> {
                                val c = event.documentColor.color
                                val a = (c.alpha * 255).toInt()
                                val r = (c.red * 255).toInt()
                                val g = (c.green * 255).toInt()
                                val b = (c.blue * 255).toInt()
                                val hex = if (a < 255) {
                                    String.format("#%02X%02X%02X%02X", a, r, g, b)
                                } else {
                                    String.format("#%02X%02X%02X", r, g, b)
                                }
                                status = "Color $hex @ L${event.documentColor.range.startLine + 1}"
                            }

                            is DiagnosticClick -> {
                                val actions = refreshDemoCodeActions(state, showPopup = true)
                                status = if (actions.isNotEmpty()) {
                                    "${event.diagnostic.severity}: ${event.diagnostic.message} (${actions.size} actions)"
                                } else {
                                    "${event.diagnostic.severity}: ${event.diagnostic.message}"
                                }
                            }

                            is CodeActionSelect -> {
                                status = applyDemoCodeAction(state, event.action)
                            }

                            is CodeLensClick -> status = "CodeLens: ${event.codeLens.title}"
                            is StickyLineClick -> status = "Sticky jump -> L${event.line + 1}"
                            is FoldToggled -> status =
                                "${if (event.folded) "Folded" else "Unfolded"} L${event.line + 1}"

                            is DoubleTap -> status =
                                "Double-tap @ L${event.position.line + 1}:${event.position.column + 1}"

                            is LanguageChanged -> status = "Language: ${event.language.id}"
                            is InlineCompletionAccepted -> status = "Accepted ghost completion"
                            is InlineCompletionDismissed -> status = "Dismissed ghost completion"
                            is ChangeHunkReverted -> status =
                                "Reverted ${event.hunk.kind.name}: ${event.hunk.displayRange}"

                            is ChangeHunkStaged -> status = "Staged ${event.hunk.kind.name}: ${event.hunk.displayRange}"
                            is OpenChangeDiff -> {
                                vcsDiffState?.close()
                                val baseText = activeTab.vcsBaselineText ?: ""
                                val nextDiff = DiffState(
                                    originalText = baseText,
                                    modifiedText = state.text,
                                    language = state.language,
                                    settings = workspace.settings,
                                    originalTitle = "${activeTab.title} (HEAD)",
                                    modifiedTitle = "${activeTab.title} (Working)",
                                )
                                vcsDiffState = nextDiff
                                showMergeView = false
                                useLargeDiff = false
                                useVcsDiff = true
                                showDiffView = true
                                status = "Diffing ${activeTab.title}: ${event.hunk.displayRange}"
                            }

                            is HoverRequest -> {
                                val range = state.wordRangeAt(event.offset)
                                val symbol = range?.let { state.textInRange(it) }?.takeIf { it.isNotBlank() }
                                if (symbol != null) {
                                    state.showHover(
                                        HoverInfo(
                                            markup = MarkupContent(
                                                kind = MarkupKind.Markdown,
                                                value = "Symbol: `$symbol`\nLine ${event.position.line + 1}, col ${event.position.column + 1}\n\nPlug any Markdown renderer into `EditorPopupSlots.hoverContent`.",
                                            ),
                                            range = range,
                                            data = event.source,
                                        )
                                    )
                                    status = "Hover ($symbol) via ${event.source}"
                                } else if (event.source == HoverSource.Pointer) {
                                    if (state.hoverInfo?.data == HoverSource.Pointer) state.showHover(null)
                                }
                            }

                            is HoverExit -> {
                                if (state.hoverInfo?.data == HoverSource.Pointer) state.showHover(null)
                            }

                            is SelectionChanged -> {
                                if (!state.codeActionsPopupVisible) {
                                    refreshDemoCodeActions(state, showPopup = false)
                                }
                                if (state.signatureHelp != null) {
                                    updateDemoSignatureHelp(state, state.textBeforeCursorOnLine())
                                }
                            }

                            is TextChanged -> {
                                val before = state.textBeforeCursorOnLine()
                                val ch = event.inserted
                                when {
                                    ch == ")" -> state.showSignatureHelp(null)
                                    ch.startsWith("(") || ch == "," -> updateDemoSignatureHelp(state, before)
                                    state.signatureHelp != null -> updateDemoSignatureHelp(state, before)
                                }
                                if (ch == ".") {
                                    state.showCompletions(DEMO_MEMBER_COMPLETIONS)
                                } else if (ch.isNotEmpty() && ch.all { it.isLetterOrDigit() || it == '_' }) {
                                    val prefix = state.prefixBeforeCursor()
                                    if (state.completions.isEmpty() && prefix.length >= 2) {
                                        val filtered = DEMO_SYMBOL_COMPLETIONS.filter {
                                            it.label.contains(prefix, ignoreCase = true)
                                        }
                                        if (filtered.isNotEmpty()) state.showCompletions(filtered)
                                    }
                                }
                            }

                            is VimCommand -> {
                                status = "Vim :${event.command}"
                            }

                            else -> Unit
                        }
                    }
                )
            }

            EditorStatusBar(
                tab = activeTab,
                workspace = workspace,
                colors = editorColors,
                statusMessage = status,
                onClearStatus = { status = null },
                onStatus = { status = it },
            )
        }
    }
}


private val DEMO_MEMBER_COMPLETIONS = listOf(
    CompletionItem("priority", CompletionItemKind.Method, "const fn(self) -> u8"),
    CompletionItem("from_capture_name", CompletionItemKind.Function, "fn(&str) -> StyleId"),
    CompletionItem("as_str", CompletionItemKind.Method, "fn(&self) -> &str"),
    CompletionItem("len", CompletionItemKind.Method, "fn(&self) -> usize"),
    CompletionItem("is_empty", CompletionItemKind.Method, "fn(&self) -> bool"),
    CompletionItem("clone", CompletionItemKind.Method, "fn(&self) -> Self"),
)

private val DEMO_SYMBOL_COMPLETIONS = listOf(
    CompletionItem(
        label = "fn_snippet",
        kind = CompletionItemKind.Snippet,
        detail = "fn template",
        insertText = $$"fn ${1:name}(${2:arg}: ${3:i32}) -> ${3:i32} {\n    $0\n}",
        insertTextFormat = InsertTextFormat.Snippet,
    ),
    CompletionItem("StyleId", CompletionItemKind.Enum, "enum"),
    CompletionItem("from_capture_name", CompletionItemKind.Function, "fn(&str) -> StyleId"),
    CompletionItem("priority", CompletionItemKind.Method, "const fn(self) -> u8"),
    CompletionItem("CompiledLanguage", CompletionItemKind.Struct, "struct"),
    CompletionItem("HashMap", CompletionItemKind.Struct, "std::collections"),
    CompletionItem("HashSet", CompletionItemKind.Struct, "std::collections"),
    CompletionItem("String", CompletionItemKind.Struct, "alloc::string"),
    CompletionItem("Vec", CompletionItemKind.Struct, "alloc::vec"),
    CompletionItem("println", CompletionItemKind.Function, "macro!"),
    CompletionItem("replace", CompletionItemKind.Method, "fn(&mut self, ...)"),
)

private val DEMO_SIGNATURES = mapOf(
    "from_capture_name" to SignatureInfo(
        label = "fn from_capture_name(name: &str) -> StyleId",
        parameters = listOf(
            SignatureParameter("name: &str", "Tree-sitter capture name without leading '@'"),
        ),
        documentation = "Maps a capture name to a compact StyleId.",
    ),
    "replace" to SignatureInfo(
        label = "fn replace(start: usize, end: usize, text: &str)",
        parameters = listOf(
            SignatureParameter("start: usize", "Inclusive UTF-16 start offset"),
            SignatureParameter("end: usize", "Exclusive UTF-16 end offset"),
            SignatureParameter("text: &str", "Replacement string"),
        ),
    ),
)

private fun updateDemoSignatureHelp(state: EditorState, beforeCursor: String) {
    var parenDepth = 0
    var bracketDepth = 0
    var braceDepth = 0
    var commaCount = 0
    var openIdx = -1

    var i = beforeCursor.lastIndex
    while (i >= 0) {
        val ch = beforeCursor[i]

        if (ch == '"' || ch == '\'') {
            i--
            while (i >= 0) {
                if (beforeCursor[i] == ch) {
                    var backslashes = 0
                    var k = i - 1
                    while (k >= 0 && beforeCursor[k] == '\\') {
                        backslashes++
                        k--
                    }
                    if (backslashes % 2 == 0) break
                }
                i--
            }
            i--
            continue
        }

        when (ch) {
            ')' -> parenDepth++
            '(' -> {
                if (parenDepth == 0 && bracketDepth == 0 && braceDepth == 0) {
                    openIdx = i
                    break
                }
                if (parenDepth > 0) parenDepth--
            }

            ']' -> bracketDepth++
            '[' -> if (bracketDepth > 0) bracketDepth--
            '}' -> braceDepth++
            '{' -> if (braceDepth > 0) braceDepth--
            ',' -> if (parenDepth == 0 && bracketDepth == 0 && braceDepth == 0) commaCount++
        }
        i--
    }

    if (openIdx <= 0) {
        state.showSignatureHelp(null)
        return
    }

    val beforeParen = beforeCursor.substring(0, openIdx).trimEnd()
    val fnStart = beforeParen.indexOfLast { !(it.isLetterOrDigit() || it == '_') } + 1
    val fnName = beforeParen.substring(fnStart)
    if (fnName.isEmpty()) {
        state.showSignatureHelp(null)
        return
    }

    val sig = DEMO_SIGNATURES[fnName] ?: SignatureInfo(
        label = "fn $fnName(arg0: T, arg1: U, arg2: V)",
        parameters = listOf(
            SignatureParameter("arg0: T", "First argument of $fnName"),
            SignatureParameter("arg1: U", "Second argument of $fnName"),
            SignatureParameter("arg2: V", "Third argument of $fnName"),
        ),
    )
    state.showSignatureHelp(
        SignatureHelp(
            signatures = listOf(sig),
            activeSignature = 0,
            activeParameter = commaCount.coerceAtMost((sig.parameters.size - 1).coerceAtLeast(0)),
        )
    )
}

@Composable
fun EditorTabBar(
    workspace: EditorWorkspace,
    colors: EditorColors,
    onNewTab: () -> Unit,
    onCloseTab: (EditorTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in workspace.tabs) {
                val active = tab.id == workspace.activeTabId
                Column(
                    modifier = Modifier
                        .height(34.dp)
                        .background(if (active) colors.background else Color.Transparent)
                        .clickable { workspace.selectTab(tab.id) },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (active) colors.linkColor else Color.Transparent),
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = tab.title,
                            color = if (active) colors.text else colors.gutterText,
                            fontSize = 11.5.sp,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                        if (tab.isDirty) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.linkColor),
                            )
                        }
                        if (workspace.tabs.size > 1) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onCloseTab(tab) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close ${tab.title}",
                                    tint = if (active) colors.text.copy(alpha = 0.7f) else colors.gutterText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(22.dp)
                        .background(colors.gutterDivider.copy(alpha = 0.7f)),
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(24.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .clickable(onClick = onNewTab),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New tab",
                    tint = colors.gutterText,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@OptIn(InternalHaumeaApi::class)
@Composable
fun EditorStatusBar(
    tab: EditorTab,
    workspace: EditorWorkspace,
    colors: EditorColors,
    statusMessage: String?,
    onClearStatus: () -> Unit,
    onStatus: (String) -> Unit,
) {
    val state = tab.state
    @Suppress("UNUSED_EXPRESSION")
    state.version

    (val indentSize, val useTabs) = workspace.settings
    (val line, val column) = state.cursorPosition()

    val selCount = if (state.hasSelection) state.selEnd - state.selStart else 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val vim = workspace.settings.vim
            if (vim.enabled) {
                val vs = state.vimState
                val modeColor = when (vs.mode) {
                    VimMode.Insert -> Color(0xFF4CAF50)
                    VimMode.Visual, VimMode.VisualLine -> Color(0xFFAB47BC)
                    VimMode.Replace -> Color(0xFFEF5350)
                    VimMode.Command, VimMode.SearchForward, VimMode.SearchBackward -> colors.diagnosticWarning
                    VimMode.Normal -> colors.linkColor
                }
                StatusChip(
                    text = vs.mode.displayName,
                    color = modeColor,
                    pillBg = modeColor.copy(alpha = 0.16f),
                ) {
                    workspace.updateSettings {
                        it.copy(vim = it.vim.copy(enabled = false))
                    }
                    onStatus("Vim mode off")
                }
                if (vs.recordingMacro != null) {
                    StatusChip(
                        text = "REC @${vs.recordingMacro}",
                        color = colors.diagnosticError,
                        pillBg = colors.diagnosticError.copy(alpha = 0.14f),
                    ) {}
                }
                if (vs.pendingKeys.isNotEmpty()) {
                    Text(
                        text = vs.pendingKeys,
                        color = colors.text,
                        fontSize = 10.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                val vimMsg = vs.lastError ?: vs.statusMessage
                if (vimMsg != null) {
                    Text(
                        text = vimMsg,
                        color = if (vs.lastError != null) colors.diagnosticError else colors.gutterText,
                        fontSize = 10.5.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp),
                    )
                }
            }

            val cursorLabel = buildString {
                append("Ln ${line + 1}, Col ${column + 1}")
                if (selCount > 0) append(" ($selCount sel)")
                if (state.hasMultipleCursors) append(" · ${state.cursorCount} cursors")
            }
            StatusChip(cursorLabel, colors.text) {
                state.goToPosition(line = 1, column = 1, oneBased = true)
                onStatus("Jumped to L1:C1")
            }

            if (statusMessage != null) {
                Text(
                    text = statusMessage,
                    color = colors.linkColor,
                    fontSize = 10.5.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onClearStatus)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            if (state.isLinkedEditingActive) {
                StatusChip(
                    text = "Linked",
                    color = colors.linkColor,
                    pillBg = colors.popupSelectedBg,
                ) {
                    state.clearLinkedEditing()
                    onStatus("Linked editing cleared")
                }
            }

            if (state.vcsHunks.isNotEmpty()) {
                StatusChip(
                    text = "${state.vcsHunks.size}",
                    color = colors.linkColor,
                    pillBg = colors.popupSelectedBg,
                ) {
                    val hunk = state.nextVcsChange()
                    if (hunk != null) onStatus("VCS ${hunk.kind.name}: ${hunk.displayRange}")
                }
            }

            if (state.readOnly) {
                StatusChip(
                    text = "RO",
                    color = colors.diagnosticWarning,
                    pillBg = colors.diagnosticWarning.copy(alpha = 0.14f),
                ) {
                    state.setReadOnly(false)
                    onStatus("Writable")
                }
            }

            StatusChip(state.lineEnding.name, colors.gutterText) {
                val next = if (state.lineEnding == LineEnding.LF) LineEnding.CRLF else LineEnding.LF
                state.setLineEnding(next, convertContent = true)
                onStatus("Converted to ${next.name}")
            }

            val indentLabel = if (useTabs) "Tabs: $indentSize" else "Spaces: $indentSize"

            StatusChip(indentLabel, colors.gutterText) {
                workspace.updateSettings { it.copy(useTabs = !it.useTabs) }
                onStatus(if (!useTabs) "Using Tabs" else "Using Spaces")
            }

            Text(
                text = state.language.id,
                color = colors.gutterText,
                fontSize = 10.sp,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(colors.background.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    color: Color,
    pillBg: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = color,
        fontSize = 10.5.sp,
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
private fun rememberDiffState(workspace: EditorWorkspace, sampleRust: String) = remember(sampleRust) {
    val modifiedRust = sampleRust
        .replace(
            "Namespace = 14,\n}",
            "Namespace = 14,\n    Label = 15,\n    Macro = 16,\n}",
        )
        .replace(
            "/// Precedence when two captures cover the exact same range.",
            "/// Priority when two Tree-sitter captures overlap on the exact same range.",
        )
        .replace(
            "Self::Plain => 0,",
            "Self::Plain => 0,\n            Self::Label => 1,\n            Self::Macro => 9,",
        )
        .replace(
            "Self::Namespace => 5,",
            "Self::Namespace => 6,",
        )

    DiffState(
        originalText = sampleRust,
        modifiedText = modifiedRust,
        language = Language.Rust,
        settings = workspace.settings,
        originalTitle = "syntax.rs (HEAD)",
        modifiedTitle = "syntax.rs (Working)",
    )
}

@Composable
private fun rememberDemoWorkspace(
    sampleRust: String,
    sampleToml: String,
    sampleHtml: String,
    sampleKotlin: String,
    sampleInjections: String,
    tomlLanguage: Language,
): EditorWorkspace {
    val workspace = remember {
        EditorWorkspace().apply {
            updateSettings {
                it.copy(
                    inlineDiagnostics = InlineDiagnosticsOptions(
                        enabled = true,
                        minSeverity = DiagnosticSeverity.Hint,
                        prefix = "",
                        showSource = true,
                        showCode = true,
                        highlightLineBackground = true,
                        showMultiplePerLine = true,
                    ),
                )
            }

            addTab(
                id = "rust",
                title = "syntax.rs",
                state = EditorState(
                    initialText = sampleRust,
                    language = Language.Rust,
                ).apply { applyRustDemoDecorations() },
                select = true,
            )
            addTab(
                id = "toml",
                title = "Cargo.toml",
                state = EditorState(
                    initialText = sampleToml,
                    language = tomlLanguage,
                ),
                select = false,
            )
            addTab(
                id = "kotlin",
                title = "Demo.kt",
                state = EditorState(
                    initialText = sampleKotlin,
                    language = Language.Kotlin,
                ),
                select = false,
            )
            addTab(
                id = "html",
                title = "index.html",
                state = EditorState(
                    initialText = sampleHtml,
                    language = Language.PlainText,
                ).apply { attachHtmlLinkedEditing() },
                select = false,
            )
            addTab(
                id = "injections",
                title = "injections.js",
                state = EditorState(
                    initialText = sampleInjections,
                    language = Language.JavaScript,
                ),
                select = false,
            )
        }
    }

    LaunchedEffect(sampleRust) {
        workspace.reloadTabContent("rust", sampleRust) { applyRustDemoDecorations() }
    }
    LaunchedEffect(sampleToml, tomlLanguage) {
        workspace.reloadTabContent("toml", sampleToml, language = tomlLanguage)
    }
    LaunchedEffect(sampleKotlin) {
        workspace.reloadTabContent("kotlin", sampleKotlin)
    }
    LaunchedEffect(sampleHtml) {
        workspace.reloadTabContent("html", sampleHtml) { attachHtmlLinkedEditing() }
    }
    LaunchedEffect(sampleInjections) {
        workspace.reloadTabContent("injections", sampleInjections)
    }

    return workspace
}

private fun EditorState.applyRustDemoDecorations() {
    setInlayHints(
        listOf(
            InlayHint(
                line = 61,
                column = 16,
                label = ": &str",
                kind = InlayHintKind.Type,
                paddingLeft = false
            ),
            InlayHint(
                line = 58,
                column = 28,
                label = "pat: ",
                kind = InlayHintKind.Parameter,
                paddingRight = false
            ),
        )
    )
    setDiagnostics(
        listOf(
            Diagnostic(
                range = TextRange(startLine = 5, startColumn = 4, endLine = 5, endColumn = 14),
                severity = DiagnosticSeverity.Error,
                message = "Cannot resolve crate `libloading`",
                code = "E0432",
                source = "rustc",
            ),
            Diagnostic(
                range = TextRange(startLine = 12, startColumn = 4, endLine = 12, endColumn = 41),
                severity = DiagnosticSeverity.Information,
                message = "Tree-sitter highlighting specification",
                source = "lsp",
            ),
            Diagnostic(
                range = TextRange(startLine = 17, startColumn = 4, endLine = 17, endColumn = 9),
                severity = DiagnosticSeverity.Hint,
                message = "Default style ID when uncaptured",
                source = "lsp",
            ),
            Diagnostic(
                range = TextRange(startLine = 37, startColumn = 13, endLine = 37, endColumn = 21),
                severity = DiagnosticSeverity.Warning,
                message = "Consider documenting priority ordering",
                code = "clippy::doc",
                source = "rust-analyzer",
            ),
            Diagnostic(
                range = TextRange(startLine = 37, startColumn = 4, endLine = 37, endColumn = 12),
                severity = DiagnosticSeverity.Hint,
                message = "Evaluated at compile time",
                source = "rust-analyzer",
            ),
        )
    )
    setGutterMarkers(
        listOf(
            GutterMarker(
                line = 4,
                icon = Icons.Outlined.BrightnessHigh.asGutterIcon(),
                tag = "vector",
                tooltip = "ImageVector badge"
            ),
            GutterMarker(
                line = 10,
                icon = GutterIcon.Image(DemoGutterIcons.badgeBitmap),
                tag = "image",
                tooltip = "ImageBitmap badge"
            ),
            GutterMarker(line = 13, icon = GutterIcon.Added(), tag = "git"),
            GutterMarker(line = 16, icon = GutterIcon.Play(), tag = "run", tooltip = "Inspect enum"),
            GutterMarker(
                line = 34,
                icon = Icons.Default.Star.asGutterIcon(tint = Color(0xFFFFCA28)),
                tag = "vector",
                tooltip = "ImageVector star"
            ),
            GutterMarker(line = 37, icon = GutterIcon.Breakpoint(), tag = "bp", tooltip = "Breakpoint"),
            GutterMarker(line = 37, icon = GutterIcon.Modified(), tag = "git"),
            GutterMarker(line = 57, icon = GutterIcon.Warning(), tag = "diag"),
        )
    )
    setDocumentHighlights(
        listOf(
            DocumentHighlight(
                range = TextRange(startLine = 16, startColumn = 9, endLine = 16, endColumn = 16),
                kind = DocumentHighlightKind.Write
            ),
            DocumentHighlight(
                range = TextRange(startLine = 34, startColumn = 5, endLine = 34, endColumn = 12),
                kind = DocumentHighlightKind.Read
            ),
        )
    )
    setCodeLenses(
        listOf(
            CodeLens(line = 16, title = "3 references", command = "refs"),
            CodeLens(line = 34, title = "2 impls", command = "impls"),
        )
    )

    (
        val keyword,
        val string,
        val comment,
        val number,
        val constant,
        val type,
        val function,
        val property,
    ) = SyntaxColors.dark()

    setDocumentColors(
        listOf(
            DocumentColor(TextRange(18, 4, 18, 11), keyword),
            DocumentColor(TextRange(19, 4, 19, 10), string),
            DocumentColor(TextRange(20, 4, 20, 11), comment),
            DocumentColor(TextRange(21, 4, 21, 10), number),
            DocumentColor(TextRange(22, 4, 22, 12), constant),
            DocumentColor(TextRange(23, 4, 23, 8), type),
            DocumentColor(TextRange(24, 4, 24, 12), function),
            DocumentColor(TextRange(25, 4, 25, 12), property.copy(alpha = 0.6f)),
        )
    )
}

