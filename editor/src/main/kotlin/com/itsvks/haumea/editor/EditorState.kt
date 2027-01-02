package com.itsvks.haumea.editor

import android.util.SparseArray
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import com.itsvks.haumea.editor.history.EditorHistoryStore
import com.itsvks.haumea.editor.input.EditorKeyInterceptor
import com.itsvks.haumea.editor.vim.EditorStateVimHost
import com.itsvks.haumea.editor.vim.VimEngine
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.editor.vim.VimUiState
import com.itsvks.haumea.editor.internal.SESSION_DEFAULT_MAX_UNDO_BYTES
import com.itsvks.haumea.editor.internal.SESSION_DEFAULT_MAX_UNDO_ENTRIES
import com.itsvks.haumea.editor.internal.acceptCompletionImpl
import com.itsvks.haumea.editor.internal.acceptInlineCompletionImpl
import com.itsvks.haumea.editor.internal.acceptInlineCompletionWordImpl
import com.itsvks.haumea.editor.internal.addCursorImpl
import com.itsvks.haumea.editor.internal.addCursorVertically
import com.itsvks.haumea.editor.internal.addExtensionImpl
import com.itsvks.haumea.editor.internal.addNextOccurrenceImpl
import com.itsvks.haumea.editor.internal.applyDetectedIndentationImpl
import com.itsvks.haumea.editor.internal.appendTextImpl
import com.itsvks.haumea.editor.internal.applyTextEditsImpl
import com.itsvks.haumea.editor.internal.captureSessionSnapshotImpl
import com.itsvks.haumea.editor.internal.clampScrollImpl
import com.itsvks.haumea.editor.internal.clearCodeLensesImpl
import com.itsvks.haumea.editor.internal.clearDiagnosticsImpl
import com.itsvks.haumea.editor.internal.clearDocumentColorsImpl
import com.itsvks.haumea.editor.internal.clearDocumentHighlightsImpl
import com.itsvks.haumea.editor.internal.clearDocumentLinksImpl
import com.itsvks.haumea.editor.internal.clearExtraCursorsImpl
import com.itsvks.haumea.editor.internal.clearFoldRangesImpl
import com.itsvks.haumea.editor.internal.clearGutterMarkersImpl
import com.itsvks.haumea.editor.internal.clearInlayHintsImpl
import com.itsvks.haumea.editor.internal.clearLineAnnotationsImpl
import com.itsvks.haumea.editor.internal.clearLineBackgroundsImpl
import com.itsvks.haumea.editor.internal.clearLinkedEditingIfOutsideImpl
import com.itsvks.haumea.editor.internal.clearLinkedEditingImpl
import com.itsvks.haumea.editor.internal.clearSearchImpl
import com.itsvks.haumea.editor.internal.clearSemanticTokensImpl
import com.itsvks.haumea.editor.internal.clearUndo
import com.itsvks.haumea.editor.internal.clearVcsDiffImpl
import com.itsvks.haumea.editor.internal.collapseAllVcsHunksInlineImpl
import com.itsvks.haumea.editor.internal.collapseVcsHunkInlineImpl
import com.itsvks.haumea.editor.internal.collectStickyLinesImpl
import com.itsvks.haumea.editor.internal.deleteBackwardImpl
import com.itsvks.haumea.editor.internal.deleteForwardImpl
import com.itsvks.haumea.editor.internal.deleteLineImpl
import com.itsvks.haumea.editor.internal.detectIndentationImpl
import com.itsvks.haumea.editor.internal.dismissCompletionsImpl
import com.itsvks.haumea.editor.internal.dismissInlineCompletionImpl
import com.itsvks.haumea.editor.internal.dismissPopupsImpl
import com.itsvks.haumea.editor.internal.dismissVcsPopoverImpl
import com.itsvks.haumea.editor.internal.documentSymbolsImpl
import com.itsvks.haumea.editor.internal.duplicateLineImpl
import com.itsvks.haumea.editor.internal.exitSnippetImpl
import com.itsvks.haumea.editor.internal.expandSelectionImpl
import com.itsvks.haumea.editor.internal.expandVcsHunkInlineImpl
import com.itsvks.haumea.editor.internal.extendColumnSelectionVerticallyImpl
import com.itsvks.haumea.editor.internal.findImpl
import com.itsvks.haumea.editor.internal.findNextImpl
import com.itsvks.haumea.editor.internal.findPreviousImpl
import com.itsvks.haumea.editor.internal.findWithScope
import com.itsvks.haumea.editor.internal.foldAllImpl
import com.itsvks.haumea.editor.internal.foldImportsImpl
import com.itsvks.haumea.editor.internal.foldLineImpl
import com.itsvks.haumea.editor.internal.goToPositionImpl
import com.itsvks.haumea.editor.internal.highestSeverityOnLineImpl
import com.itsvks.haumea.editor.internal.imeCommitImpl
import com.itsvks.haumea.editor.internal.imeDeleteSurroundingImpl
import com.itsvks.haumea.editor.internal.indentSelectionImpl
import com.itsvks.haumea.editor.internal.insertImpl
import com.itsvks.haumea.editor.internal.insertSnippetImpl
import com.itsvks.haumea.editor.internal.invalidateLayoutsImpl
import com.itsvks.haumea.editor.internal.isAtBottomImpl
import com.itsvks.haumea.editor.internal.isLineHiddenImpl
import com.itsvks.haumea.editor.internal.joinLinesImpl
import com.itsvks.haumea.editor.internal.jumpToAdjacentDiagnostic
import com.itsvks.haumea.editor.internal.jumpToSymbolImpl
import com.itsvks.haumea.editor.internal.lineTextImpl
import com.itsvks.haumea.editor.internal.linesImpl
import com.itsvks.haumea.editor.internal.linkedEditingRangesImpl
import com.itsvks.haumea.editor.internal.linkedRangesOnLineImpl
import com.itsvks.haumea.editor.internal.loadFromFileImpl
import com.itsvks.haumea.editor.internal.loadFromStreamImpl
import com.itsvks.haumea.editor.internal.maxScrollYPx
import com.itsvks.haumea.editor.internal.moveCursorToImpl
import com.itsvks.haumea.editor.internal.moveCursorToPositionImpl
import com.itsvks.haumea.editor.internal.moveHorizontalImpl
import com.itsvks.haumea.editor.internal.moveLineDownImpl
import com.itsvks.haumea.editor.internal.moveLineUpImpl
import com.itsvks.haumea.editor.internal.movePageImpl
import com.itsvks.haumea.editor.internal.moveToLineEdgeImpl
import com.itsvks.haumea.editor.internal.moveVerticalImpl
import com.itsvks.haumea.editor.internal.moveWordHorizontalImpl
import com.itsvks.haumea.editor.internal.newlineImpl
import com.itsvks.haumea.editor.internal.nextSnippetStopImpl
import com.itsvks.haumea.editor.internal.nextVcsChangeImpl
import com.itsvks.haumea.editor.internal.prefetchImpl
import com.itsvks.haumea.editor.internal.prefixBeforeCursorImpl
import com.itsvks.haumea.editor.internal.previousSnippetStopImpl
import com.itsvks.haumea.editor.internal.previousVcsChangeImpl
import com.itsvks.haumea.editor.internal.clearAutoFolds
import com.itsvks.haumea.editor.internal.foldRangeAtImpl
import com.itsvks.haumea.editor.internal.cancelActiveParse
import com.itsvks.haumea.editor.internal.rebuildHiddenRanges
import com.itsvks.haumea.editor.internal.rebuildRegionFoldIndex
import com.itsvks.haumea.editor.internal.refreshAutoFolds
import com.itsvks.haumea.editor.internal.refreshSelectionInfoImpl
import com.itsvks.haumea.editor.internal.refreshVcsDiffImpl
import com.itsvks.haumea.editor.internal.relayoutForMetricsImpl
import com.itsvks.haumea.editor.internal.reloadSyntaxImpl
import com.itsvks.haumea.editor.internal.removeExtensionByIdImpl
import com.itsvks.haumea.editor.internal.removeExtensionImpl
import com.itsvks.haumea.editor.internal.removeGutterMarkersImpl
import com.itsvks.haumea.editor.internal.replaceAllImpl
import com.itsvks.haumea.editor.internal.replaceCurrentImpl
import com.itsvks.haumea.editor.internal.replaceImpl
import com.itsvks.haumea.editor.internal.requestHoverAtOffsetImpl
import com.itsvks.haumea.editor.internal.resetVisualIndex
import com.itsvks.haumea.editor.internal.resetWrapVisualHeights
import com.itsvks.haumea.editor.internal.restoreSessionSnapshotImpl
import com.itsvks.haumea.editor.internal.revealLineImpl
import com.itsvks.haumea.editor.internal.revertVcsHunkImpl
import com.itsvks.haumea.editor.internal.saveToFileImpl
import com.itsvks.haumea.editor.internal.scheduleAsyncParse
import com.itsvks.haumea.editor.internal.screenPositionForDocumentOffsetImpl
import com.itsvks.haumea.editor.internal.screenPositionForImpl
import com.itsvks.haumea.editor.internal.scrollToBottomImpl
import com.itsvks.haumea.editor.internal.scrollToLineImpl
import com.itsvks.haumea.editor.internal.setScrollPositionImpl
import com.itsvks.haumea.editor.internal.selectAllOccurrencesImpl
import com.itsvks.haumea.editor.internal.selectColumnBoxImpl
import com.itsvks.haumea.editor.internal.selectLineAtImpl
import com.itsvks.haumea.editor.internal.selectWordAtImpl
import com.itsvks.haumea.editor.internal.selectedTextImpl
import com.itsvks.haumea.editor.internal.setCodeLensesImpl
import com.itsvks.haumea.editor.internal.setCursorsImpl
import com.itsvks.haumea.editor.internal.setDiagnosticsImpl
import com.itsvks.haumea.editor.internal.setDocumentColorsImpl
import com.itsvks.haumea.editor.internal.setDocumentHighlightsImpl
import com.itsvks.haumea.editor.internal.setDocumentLinksImpl
import com.itsvks.haumea.editor.internal.setFoldRangesImpl
import com.itsvks.haumea.editor.internal.setGutterMarkersImpl
import com.itsvks.haumea.editor.internal.setInlayHintsImpl
import com.itsvks.haumea.editor.internal.setLanguageImpl
import com.itsvks.haumea.editor.internal.setLineAnnotationsImpl
import com.itsvks.haumea.editor.internal.setLineBackgroundsImpl
import com.itsvks.haumea.editor.internal.setLineEndingImpl
import com.itsvks.haumea.editor.internal.setLinkedEditingRangesImpl
import com.itsvks.haumea.editor.internal.setSemanticTokensImpl
import com.itsvks.haumea.editor.internal.setTextImpl
import com.itsvks.haumea.editor.internal.setVcsBaselineTextImpl
import com.itsvks.haumea.editor.internal.setVcsDiffProviderImpl
import com.itsvks.haumea.editor.internal.showCodeActionsImpl
import com.itsvks.haumea.editor.internal.showCompletionsImpl
import com.itsvks.haumea.editor.internal.showInlineCompletionImpl
import com.itsvks.haumea.editor.internal.showLinkMenuImpl
import com.itsvks.haumea.editor.internal.showVcsPopoverImpl
import com.itsvks.haumea.editor.internal.shrinkSelectionImpl
import com.itsvks.haumea.editor.internal.snippetStopsOnLineImpl
import com.itsvks.haumea.editor.internal.sortLinesImpl
import com.itsvks.haumea.editor.internal.stageVcsHunkImpl
import com.itsvks.haumea.editor.internal.swapHistory
import com.itsvks.haumea.editor.internal.symbolBreadcrumbsImpl
import com.itsvks.haumea.editor.internal.textBeforeCursorOnLineImpl
import com.itsvks.haumea.editor.internal.textInRangeImpl
import com.itsvks.haumea.editor.internal.toggleBlockCommentImpl
import com.itsvks.haumea.editor.internal.toggleCodeActionsPopupImpl
import com.itsvks.haumea.editor.internal.toggleGutterMarkerImpl
import com.itsvks.haumea.editor.internal.toggleLineCommentImpl
import com.itsvks.haumea.editor.internal.toggleVcsHunkInlineImpl
import com.itsvks.haumea.editor.internal.transformSelectionCaseImpl
import com.itsvks.haumea.editor.internal.typeTextImpl
import com.itsvks.haumea.editor.internal.unfoldAllImpl
import com.itsvks.haumea.editor.internal.unfoldLineImpl
import com.itsvks.haumea.editor.internal.unindentSelectionImpl
import com.itsvks.haumea.editor.internal.vcsHunkOnLineImpl
import com.itsvks.haumea.editor.internal.wordRangeAtImpl
import com.itsvks.haumea.editor.internal.writeToAsyncImpl
import com.itsvks.haumea.editor.internal.writeToOutputImpl
import com.itsvks.haumea.editor.internal.writeToWriterImpl
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.editor.layout.PreparedLine
import com.itsvks.haumea.editor.layout.VisualLineIndex
import com.itsvks.haumea.editor.overlay.LinkMenuState
import com.itsvks.haumea.editor.settings.DetectedIndentation
import com.itsvks.haumea.editor.settings.EditorSettings
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.editor.settings.SaveOptions
import com.itsvks.haumea.editor.snapshot.EditorSessionSnapshot
import com.itsvks.haumea.editor.vcs.ChangeHunk
import com.itsvks.haumea.editor.vcs.DiffProvider
import com.itsvks.haumea.editor.vcs.VcsPopoverState
import com.itsvks.haumea.event.Event
import com.itsvks.haumea.event.EventListener
import com.itsvks.haumea.event.HoverRequest
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.language.ActiveLinkedRange
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.language.CodeLens
import com.itsvks.haumea.language.DocumentColor
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.language.LanguageRegistry
import com.itsvks.haumea.language.LinkedEditingRanges
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.completion.InlineCompletion
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import com.itsvks.haumea.language.fold.FoldKind
import com.itsvks.haumea.language.fold.FoldRange
import com.itsvks.haumea.language.highlight.DocumentHighlight
import com.itsvks.haumea.language.hover.HoverInfo
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.language.inlay.InlayHint
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.language.signature.SignatureHelp
import com.itsvks.haumea.language.symbol.DocumentSymbol
import com.itsvks.haumea.style.LineAnnotation
import com.itsvks.haumea.style.LineStyler
import com.itsvks.haumea.style.RainbowBrackets
import com.itsvks.haumea.style.defaultInlayStyle
import com.itsvks.haumea.style.gutter.GutterMarker
import com.itsvks.haumea.syntax.SemanticToken
import com.itsvks.haumea.text.Buffer
import com.itsvks.haumea.text.CaseTransform
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.LineEnding
import com.itsvks.haumea.text.TextEdit
import com.itsvks.haumea.text.TextPosition
import com.itsvks.haumea.text.TextRange
import com.itsvks.haumea.text.detectLineEnding
import com.itsvks.haumea.text.search.SearchMatch
import com.itsvks.haumea.text.search.SearchOptions
import com.itsvks.haumea.text.search.SearchState
import com.itsvks.haumea.text.snippet.ActiveSnippetStop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.Writer
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min

/**
 * The [CodeEditor] state.
 */
@Stable
class EditorState(
    initialText: String = "",
    language: Language = Language.PlainText,
    styler: LineStyler? = null,
    settings: EditorSettings = EditorSettings(),
    readOnly: Boolean = false,
) : AutoCloseable {

    private val syncInitialParse = !language.isPlainText && initialText.length <= SYNC_PARSE_LIMIT

    internal var buffer = Buffer(initialText, language, parseNow = syncInitialParse)

    /**
     * Active language used for syntax highlighting, folding, and defaults like comments.
     *
     * @see setLanguage
     */
    var language = language
        internal set

    /**
     * Optional custom line styler that overrides built-in highlighting for this editor.
     *
     * @see setStyler
     */
    var styler: LineStyler? = styler
        internal set

    /**
     * Optional single-line comment prefix override (for example `"//"`, `"#"`, or `"--"`).
     * When `null`, [toggleLineComment] picks a default from [language].
     */
    var lineCommentPrefix: String? = null

    /**
     * Current editor settings.
     *
     * @see updateSettings
     */
    var settings: EditorSettings by mutableStateOf(settings)
        internal set

    /**
     * Whether edits are disabled.
     *
     * @see setReadOnly
     */
    var readOnly: Boolean by mutableStateOf(readOnly)
        internal set

    /**
     * Line ending used when inserting new lines.
     *
     * @see setLineEnding
     */
    var lineEnding: LineEnding by mutableStateOf(detectLineEnding(initialText))
        internal set

    @InternalHaumeaApi
    var version by mutableIntStateOf(0)
        internal set

    /**
     * Active end of the primary selection as a UTF-16 offset from the start of the document.
     *
     * @see anchor
     */
    var cursor by mutableIntStateOf(0)
        internal set

    /**
     * Fixed start of the primary selection as a UTF-16 offset from the start of the document.
     * Equal to [cursor] when nothing is selected.
     *
     * @see cursor
     */
    var anchor by mutableIntStateOf(0)
        internal set

    /**
     * Extra cursors or selections, not including the primary cursor ([anchor] and [cursor]).
     *
     * @see allCursors
     * @see hasMultipleCursors
     */
    var extraCursors by mutableStateOf<List<Cursor>>(emptyList())
        internal set

    /**
     * Total number of lines in the document.
     */
    var lineCount by mutableIntStateOf(buffer.lineCount)
        internal set

    /**
     * Horizontal scroll offset in pixels.
     */
    var scrollX by mutableFloatStateOf(0f)
        internal set

    /**
     * Vertical scroll offset in pixels.
     */
    var scrollY by mutableFloatStateOf(0f)
        internal set

    /**
     * Current measured viewport height in pixels, or `0` before the first layout pass.
     */
    val viewportHeightPx: Int
        get() = viewportHeight

    /**
     * Maximum vertical scroll offset in pixels for the current content and viewport height.
     */
    val maxScrollY: Float
        get() = maxScrollYPx()

    /**
     * High-precision vertical scroll offset in pixels, avoiding Float quantization beyond ~16.7M px
     * (e.g. 500k+ lines at high density or zoom).
     */
    internal var scrollYD by mutableDoubleStateOf(0.0)
        private set

    @JvmName("assignScrollYD")
    internal fun setScrollYD(value: Double) {
        val safe = if (value.isFinite()) value.coerceAtLeast(0.0) else 0.0
        scrollYD = safe
        scrollY = safe.toFloat()
    }

    internal var revealTick by mutableIntStateOf(0)
    internal var caretOn by mutableStateOf(true)

    /**
     * Changes whenever fold ranges or collapsed folds are updated.
     */
    @InternalHaumeaApi
    var foldVersion by mutableIntStateOf(0)
        internal set

    /**
     * Changes whenever diagnostics are updated.
     */
    @InternalHaumeaApi
    var diagnosticsVersion by mutableIntStateOf(0)
        internal set

    /**
     * Whether any line currently has a gutter icon to display.
     */
    var hasGutterIcons by mutableStateOf(false)
        internal set

    /**
     * Whether any line currently has a VCS diff marker to display.
     */
    var hasDiffMarkers by mutableStateOf(false)
        internal set

    /**
     * When `true`, dragging with a single finger selects a rectangular column box instead of
     * scrolling. Turns off automatically once the drag ends.
     */
    var columnSelectionMode by mutableStateOf(false)
        internal set

    /**
     * Undo-aware content revision: increments on every edit and restores to its historical value
     * on [undo] / [redo].
     *
     * Compare against a saved checkpoint to track dirty state.
     */
    var revision by mutableIntStateOf(0)
        internal set

    /**
     * Whether [undo] can currently revert an edit.
     */
    var canUndo by mutableStateOf(false)
        internal set

    /**
     * Whether [redo] can currently re-apply an undone edit.
     */
    var canRedo by mutableStateOf(false)
        internal set

    internal val history = EditorHistoryStore()

    internal val eventListeners = ArrayList<EventListener>()
    internal val hasEventListeners: Boolean get() = eventListeners.isNotEmpty()

    /**
     * Currently visible completion suggestions (empty when the completion popup is closed).
     *
     * @see showCompletions
     * @see dismissCompletions
     */
    var completions by mutableStateOf<List<CompletionItem>>(emptyList())
        internal set

    /**
     * Index of the highlighted item in [completions].
     */
    var activeCompletionIndex by mutableIntStateOf(0)
        internal set

    /**
     * Partial word typed right before the cursor while [completions] is open (for example `"pr"`
     * when the cursor is after `pr`), used to filter and highlight matches. Empty when closed.
     */
    var completionPrefix by mutableStateOf("")
        internal set

    internal var rawCompletions: List<CompletionItem> = emptyList()
    internal var acceptingCompletion = false

    /**
     * Currently displayed hover card content, or `null` when hidden.
     *
     * @see showHover
     */
    var hoverInfo by mutableStateOf<HoverInfo?>(null)
        internal set

    /**
     * Currently displayed signature help tooltip, or `null` when hidden.
     *
     * @see showSignatureHelp
     */
    var signatureHelp by mutableStateOf<SignatureHelp?>(null)
        internal set

    /**
     * Available quick-fix or refactoring code actions.
     *
     * @see showCodeActions
     */
    var codeActions by mutableStateOf<List<CodeAction>>(emptyList())
        internal set

    /**
     * Whether the code actions popup is currently open.
     */
    var codeActionsPopupVisible by mutableStateOf(false)
        internal set

    /**
     * Currently displayed inline ghost-text completion, or `null` when hidden.
     *
     * @see showInlineCompletion
     * @see dismissInlineCompletion
     */
    var inlineCompletion by mutableStateOf<InlineCompletion?>(null)
        internal set

    internal var cachedGhostLine: Int = -1
    internal var cachedGhostExtraLines: List<String> = emptyList()
    internal var acceptingInlineCompletion = false

    /**
     * Whether snippet placeholder navigation is currently active.
     *
     * @see insertSnippet
     * @see exitSnippet
     */
    var isSnippetActive by mutableStateOf(false)
        internal set

    internal var snippetStops: List<ActiveSnippetStop> = emptyList()
    internal var snippetOrder: IntArray = IntArray(0)
    internal var snippetGroupCursor = -1
    internal var updatingSnippet = false

    /**
     * Whether linked editing (mirrored edits across multiple ranges) is currently active.
     *
     * @see setLinkedEditingRanges
     * @see clearLinkedEditing
     */
    var isLinkedEditingActive by mutableStateOf(false)
        internal set

    internal var linkedRanges: List<ActiveLinkedRange> = emptyList()
    internal var linkedWordPattern: Regex? = null
    internal var updatingLinkedEditing = false

    /**
     * Current find/replace query, options, matches, and active match.
     *
     * @see find
     * @see clearSearch
     */
    var searchState by mutableStateOf(SearchState())
        internal set

    internal var updatingSearch = false

    /**
     * Currently open link action menu state, or `null` when closed.
     *
     * @see showLinkMenu
     * @see dismissLinkMenu
     */
    var activeLinkMenu by mutableStateOf<LinkMenuState?>(null)
        internal set

    /**
     * Whether the floating text action menu (copy, paste, etc.) is currently open.
     */
    var textMenuVisible by mutableStateOf(false)
        internal set

    /**
     * Current line-level VCS changes against the active baseline or [DiffProvider].
     */
    var vcsHunks by mutableStateOf<List<ChangeHunk>>(emptyList())
        internal set

    /**
     * Set of VCS hunks currently expanded inline in the editor.
     */
    var expandedVcsHunks by mutableStateOf<Set<ChangeHunk>>(emptySet())
        internal set

    /**
     * Currently open VCS diff preview popover state, or `null` when closed.
     *
     * @see showVcsPopover
     * @see dismissVcsPopover
     */
    var activeVcsPopover by mutableStateOf<VcsPopoverState?>(null)
        internal set

    internal var caretPopupAnchor by mutableStateOf(Offset.Zero)

    /**
     * Document length in UTF-16 code units.
     */
    var length: Int = buffer.length
        internal set

    internal var viewportWidth = 0
    internal var viewportHeight = 0
    internal var wrapWidthPx = 0
    internal var lineHeightPx = 0f
    internal var charWidthPx = 0f
    internal var isUniformMonoFont = false
    internal var spPerPx = 0f
    internal var gutterWidthPx = 0f
    internal var textStartXPx = 0f
    internal var maxLineWidth = 0f
    internal var maxDecorationWidth = 0f
    internal var composingStart = -1
    internal var composingEnd = -1
    internal var imeSync: (() -> Unit)? = null

    internal var styleTable: Array<SpanStyle?> = EMPTY_STYLE_TABLE
    internal var rainbowBracketStyles: Array<SpanStyle> = EMPTY_SPAN_STYLES
    internal var inlayDefaultStyle: SpanStyle = defaultInlayStyle(Color(0xFF7A7E85), 14f)
    internal var inlayTypeStyle: SpanStyle = defaultInlayStyle(Color(0xFF6FAFBD), 14f)
    internal var inlayParameterStyle: SpanStyle = defaultInlayStyle(Color(0xFF9AA0A6), 14f)
    internal var ghostTextStyle: SpanStyle = SpanStyle(color = Color(0xFF6F737A), fontStyle = FontStyle.Italic)

    internal var linkStyle: SpanStyle = SpanStyle(
        color = Color(0xFF3574F0),
        textDecoration = TextDecoration.Underline,
    )

    // selection, matching-bracket & rainbow-depth frame cache
    internal var infoTextVersion = -1
    internal var infoCursor = -1
    internal var infoAnchor = -1
    internal var loLine = 0 // selection start line
    internal var loStart = 0 // selection start line offset
    internal var hiLine = 0 // selection end line
    internal var hiStart = 0 // selection end line offset
    internal var cursorLine = 0
    internal var cursorLineOffset = 0
    internal var matchBracketOpenLine = -1
    internal var matchBracketOpenColumn = -1
    internal var matchBracketCloseLine = -1
    internal var matchBracketCloseColumn = -1
    internal var rainbowDepthTextVersion = -1
    internal var rainbowDepthLine = -1
    internal var rainbowDepthValue = 0

    internal val visualIndex = VisualLineIndex(buffer.lineCount)
    internal val cache = SparseArray<CachedLine>()
    internal val preparedCache = SparseArray<PreparedLine>()

    internal val foldMap = SparseArray<FoldRange>()
    internal var autoFoldStarts: IntArray = EMPTY_INT_ARRAY
    internal var autoFoldEnds: IntArray = EMPTY_INT_ARRAY
    internal var autoFoldKinds: ByteArray = EMPTY_BYTE_ARRAY
    internal val autoFoldPlaceholders = SparseArray<String>()
    internal var regionFoldStarts: IntArray = EMPTY_INT_ARRAY
    internal var regionFoldEnds: IntArray = EMPTY_INT_ARRAY
    internal var regionFoldParents: IntArray = EMPTY_INT_ARRAY
    internal var stickyAncestorLines: IntArray = IntArray(64)
    internal var stickyAncestorEnds: IntArray = IntArray(64)
    internal var useLspFolds = false
    internal val collapsedStarts = HashSet<Int>()
    internal var hiddenRanges: List<IntRange> = emptyList()

    internal val inlayHintsByLine = SparseArray<ArrayList<InlayHint>>()
    internal val diagnosticsByLine = SparseArray<ArrayList<Diagnostic>>()
    internal var allDiagnosticsList: List<Diagnostic> = emptyList()
    internal val gutterMarkersByLine = SparseArray<ArrayList<GutterMarker>>()
    internal val vcsHunksByLine = SparseArray<ChangeHunk>()
    internal val expandedVcsHunkByAnchor = SparseArray<ChangeHunk>()
    internal val expandedVcsLinesByAnchor = SparseArray<ArrayList<String>>()
    internal val documentLinksByLine = SparseArray<ArrayList<DocumentLink>>()
    internal val documentColorsByLine = SparseArray<ArrayList<DocumentColor>>()
    internal val documentHighlightsByLine = SparseArray<ArrayList<DocumentHighlight>>()
    internal val searchMatchesByLine = SparseArray<ArrayList<SearchMatch>>()
    internal val semanticTokensByLine = SparseArray<ArrayList<SemanticToken>>()
    internal val codeLensByLine = SparseArray<ArrayList<CodeLens>>()
    internal val lineAnnotationsByLine = SparseArray<LineAnnotation>()
    internal val lineBackgroundsByLine = SparseArray<Color>()
    internal val extensions = ArrayList<EditorExtension>()
    internal val keyInterceptors = ArrayList<EditorKeyInterceptor>()
    internal val vimHost = EditorStateVimHost(this)
    internal val vimEngine = VimEngine(vimHost)

    /**
     * Current Vim modal state (mode, pending operator keys, command/search buffer, status message).
     * Active when [EditorSettings.vim] has `enabled = true`.
     */
    var vimState: VimUiState by mutableStateOf(VimUiState())
        internal set

    /**
     * Whether Vim mode is currently active for this editor.
     */
    val isVimEnabled: Boolean get() = settings.vim.enabled

    /**
     * Active character caret offset during Vim Visual / Visual Line mode (`-1` when inactive),
     * so the block cursor sits on the active selected character rather than the exclusive end.
     */
    internal var vimVisualCaretOffset: Int by mutableIntStateOf(-1)

    internal val extensionDecorationsBuffer = ArrayList<LineSpanDecoration>(16)
    internal val selectionExpandStack = ArrayDeque<Cursor>()

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal var parseJob: Job? = null
    internal var parseCancelHandle: Long = 0L
    internal var foldJob: Job? = null
    internal var searchJob: Job? = null
    internal var searchRequestId = 0
    internal var vcsDiffProvider: DiffProvider? = null
    internal var vcsDiffJob: Job? = null
    internal var vcsDiffRequestId = 0
    internal var textVersion = 0
    internal var closed = false

    /**
     * Start offset of the primary selection in UTF-16 code units (always `<=` [selEnd]).
     */
    val selStart: Int get() = min(cursor, anchor)

    /**
     * End offset of the primary selection in UTF-16 code units (always `>=` [selStart]).
     */
    val selEnd: Int get() = max(cursor, anchor)

    /**
     * Whether the primary cursor currently has a non-empty selection.
     */
    val hasSelection: Boolean get() = cursor != anchor

    /**
     * Whether one or more extra cursors are active alongside the primary cursor.
     */
    val hasMultipleCursors: Boolean get() = extraCursors.isNotEmpty()

    /**
     * Total number of active cursors, including the primary cursor.
     */
    val cursorCount: Int get() = 1 + extraCursors.size

    /**
     * All active cursors (primary and extra) sorted by position in the document.
     */
    val allCursors: List<Cursor>
        get() = if (extraCursors.isEmpty()) {
            listOf(Cursor(anchor, cursor))
        } else {
            ArrayList<Cursor>(extraCursors.size + 1).apply {
                add(Cursor(anchor, cursor))
                addAll(extraCursors)
                sortWith(compareBy({ it.start }, { it.end }))
            }
        }

    /**
     * Full text of the document as a `String`.
     */
    val text: String get() = buffer.substring(0, length)

    init {
        if (syncInitialParse && settings.autoFoldEnabled) {
            refreshAutoFolds()
        }
        if (buffer.hasGrammar && !syncInitialParse) {
            scheduleAsyncParse()
        }
    }

    fun addEventListener(listener: EventListener) {
        if (!eventListeners.contains(listener)) eventListeners.add(listener)
    }

    fun removeEventListener(listener: EventListener) {
        eventListeners.remove(listener)
    }

    internal inline fun emitEvent(factory: () -> Event) {
        if (eventListeners.isEmpty()) return
        val event = factory()
        for (listener in eventListeners) listener.onEvent(event)
    }

    internal fun emit(event: Event) = emitEvent { event }

    internal fun touchCaret() {
        caretOn = true
        revealTick++
    }

    fun updateSettings(newSettings: EditorSettings) {
        val prev = settings
        if (newSettings == prev) return
        settings = newSettings

        val wordWrapChanged = newSettings.wordWrap != prev.wordWrap
        if (wordWrapChanged && newSettings.wordWrap) scrollX = 0f

        val textDirChanged = newSettings.textDirection != prev.textDirection
        val indentSizeChanged = newSettings.indentSize != prev.indentSize
        val rainbowChanged = newSettings.rainbowBrackets != prev.rainbowBrackets

        val layoutChanged = wordWrapChanged ||
                textDirChanged ||
                indentSizeChanged ||
                rainbowChanged ||
                newSettings.autoDetectUrls != prev.autoDetectUrls ||
                newSettings.softWrapIndent != prev.softWrapIndent

        if (layoutChanged) {
            if (rainbowChanged) rainbowDepthTextVersion = -1

            invalidateLayouts()

            if (wordWrapChanged || textDirChanged) {
                if (wordWrapChanged) resetWrapVisualHeights()
                touchCaret()
            }
        }

        if (newSettings.autoFoldEnabled != prev.autoFoldEnabled && !useLspFolds) {
            if (newSettings.autoFoldEnabled) {
                refreshAutoFolds()
            } else {
                foldJob?.cancel()
                foldJob = null
                foldMap.clear()
                clearAutoFolds()
                collapsedStarts.clear()
                rebuildRegionFoldIndex()
                rebuildHiddenRanges()
            }
        }

        if (newSettings.matchBrackets != prev.matchBrackets) {
            infoTextVersion = -1
            version++
        } else if (
            newSettings.pinLineNumbers != prev.pinLineNumbers ||
            newSettings.stickyLines != prev.stickyLines ||
            newSettings.maxStickyLines != prev.maxStickyLines ||
            newSettings.rightMarginColumn != prev.rightMarginColumn ||
            newSettings.rightMarginWidth != prev.rightMarginWidth ||
            newSettings.indentGuideWidth != prev.indentGuideWidth ||
            newSettings.activeIndentGuideWidth != prev.activeIndentGuideWidth ||
            newSettings.renderWhitespace != prev.renderWhitespace ||
            newSettings.showEndOfLine != prev.showEndOfLine ||
            newSettings.showIndentGuides != prev.showIndentGuides ||
            newSettings.selectionCornerRadius != prev.selectionCornerRadius ||
            newSettings.minimap != prev.minimap
        ) {
            version++
        }

        if (newSettings.inlineDiagnostics != prev.inlineDiagnostics) {
            maxDecorationWidth = 0f

            val prevD = prev.inlineDiagnostics
            val nextD = newSettings.inlineDiagnostics

            val affectsVisualRows = prevD.position != nextD.position ||
                    (prevD.position == InlineDiagnosticsPosition.BelowLine &&
                            (prevD.enabled != nextD.enabled ||
                                    prevD.minSeverity != nextD.minSeverity ||
                                    prevD.showMultiplePerLine != nextD.showMultiplePerLine ||
                                    prevD.onlyCurrentLine != nextD.onlyCurrentLine))

            if (affectsVisualRows) {
                resetVisualIndex(lineCount)
            }

            clampScroll()
            version++
        }

        if (newSettings.vim.enabled != prev.vim.enabled) {
            vimEngine.reset(VimMode.Normal)
            vimState = vimEngine.uiState
            touchCaret()
            version++
        } else if (newSettings.relativeLineNumbers != prev.relativeLineNumbers) {
            version++
        }

        if (
            newSettings.scrollBeyondLastLine != prev.scrollBeyondLastLine ||
            newSettings.extraBottomLines != prev.extraBottomLines ||
            newSettings.scrollBeyondLastColumn != prev.scrollBeyondLastColumn
        ) {
            clampScroll()
            version++
        }
    }

    /**
     * Enables or disables modal Vim editing on this editor state.
     */
    fun setVimMode(enabled: Boolean) {
        if (settings.vim.enabled == enabled) return
        updateSettings { it.copy(vim = it.vim.copy(enabled = enabled)) }
    }

    inline fun updateSettings(transform: (EditorSettings) -> EditorSettings) {
        updateSettings(transform(settings))
    }

    /**
     * Sets the line ending used when pressing `Enter`. If [convertContent] is true and the
     * document is writable, existing line endings are converted in a single undo step.
     */
    fun setLineEnding(
        ending: LineEnding,
        convertContent: Boolean = false
    ) = setLineEndingImpl(ending, convertContent)

    fun setReadOnly(enabled: Boolean) {
        if (readOnly == enabled) return
        readOnly = enabled
        version++
    }

    fun setStyler(newStyler: LineStyler?) {
        if (styler === newStyler) return
        styler = newStyler
        invalidateLayouts()
    }

    fun setLanguage(newLanguage: Language) = setLanguageImpl(newLanguage)

    /**
     * Reloads the active language from [LanguageRegistry], e.g. after registering a grammar or
     * overriding a query.
     */
    fun reloadSyntax() = reloadSyntaxImpl()

    fun selectedText(): String = selectedTextImpl()

    fun cursorPosition(): TextPosition {
        val line = buffer.lineOf(cursor)
        return TextPosition(line, cursor - buffer.lineStart(line))
    }

    /**
     * Returns the identifier word range at UTF-16 [offset], or null if there isn't one.
     */
    fun wordRangeAt(offset: Int): TextRange? = wordRangeAtImpl(offset)

    /**
     * Returns the identifier prefix right before the cursor on the current line.
     */
    fun prefixBeforeCursor(): String = prefixBeforeCursorImpl()

    fun textBeforeCursorOnLine(): String = textBeforeCursorOnLineImpl()

    /**
     * Returns the text inside [range], clamped to the document bounds.
     */
    fun textInRange(range: TextRange): String = textInRangeImpl(range)

    /**
     * Returns the text of 0-based [line] without its trailing newline, clamped to valid bounds.
     */
    fun lineText(line: Int): String = lineTextImpl(line)

    /**
     * Returns lines from 0-based [startLine] (inclusive) to [endLine] (exclusive).
     */
    fun lines(startLine: Int, endLine: Int): List<String> = linesImpl(startLine, endLine)

    /**
     * Samples up to [maxSampledLines] lines to guess tabs vs spaces and indent width without
     * changing settings. Falls back to the defaults if no indented lines are found.
     *
     * @see applyDetectedIndentation
     */
    fun detectIndentation(
        maxSampledLines: Int = 500,
        defaultIndentSize: Int = settings.indentSize,
        defaultUseTabs: Boolean = settings.useTabs,
    ): DetectedIndentation = detectIndentationImpl(maxSampledLines, defaultIndentSize, defaultUseTabs)

    /**
     * Detects document indentation and applies it immediately.
     *
     * @return The detected indentation that was applied.
     * @see detectIndentation
     */
    @IgnorableReturnValue
    fun applyDetectedIndentation(maxSampledLines: Int = 500): DetectedIndentation =
        applyDetectedIndentationImpl(maxSampledLines)

    /**
     * Writes the current document encoded with [charset] to [output].
     *
     * @see writeToAsync
     * @see saveTo
     */
    fun writeTo(
        output: OutputStream,
        chunkBytes: Int = DEFAULT_SAVE_CHUNK_BYTES,
        options: SaveOptions = SaveOptions(),
        charset: Charset = StandardCharsets.UTF_8,
    ) = writeToOutputImpl(output, chunkBytes, options, charset)

    /**
     * Writes the current document to [writer].
     */
    fun writeTo(
        writer: Writer,
        chunkBytes: Int = DEFAULT_SAVE_CHUNK_BYTES,
        options: SaveOptions = SaveOptions(),
    ) = writeToWriterImpl(writer, chunkBytes, options)

    /**
     * Writes the current document encoded with [charset] to [output] and returns the [revision]
     * that was written.
     *
     * @see saveTo
     * @see loadFrom
     */
    suspend fun writeToAsync(
        output: OutputStream,
        chunkBytes: Int = DEFAULT_SAVE_CHUNK_BYTES,
        options: SaveOptions = SaveOptions(),
        charset: Charset = StandardCharsets.UTF_8,
    ): Int = writeToAsyncImpl(output, chunkBytes, options, charset)

    /**
     * Saves the current document encoded with [charset] to [file] and returns the [revision]
     * that was saved.
     *
     * @see writeToAsync
     * @see loadFrom
     */
    suspend fun saveTo(
        file: File,
        chunkBytes: Int = DEFAULT_SAVE_CHUNK_BYTES,
        options: SaveOptions = SaveOptions(),
        charset: Charset = StandardCharsets.UTF_8,
    ): Int = saveToFileImpl(file, chunkBytes, options, charset)

    /**
     * Reads text decoded with [charset] from [input] and replaces the current document once
     * loading finishes.
     */
    suspend fun loadFrom(
        input: InputStream,
        chunkBytes: Int = DEFAULT_LOAD_CHUNK_BYTES,
        charset: Charset = StandardCharsets.UTF_8,
    ) = loadFromStreamImpl(input, chunkBytes, charset)

    /**
     * Reads text decoded with [charset] from [file] and replaces the current document once
     * loading finishes.
     */
    suspend fun loadFrom(
        file: File,
        chunkBytes: Int = DEFAULT_LOAD_CHUNK_BYTES,
        charset: Charset = StandardCharsets.UTF_8,
    ) = loadFromFileImpl(file, chunkBytes, charset)

    /**
     * Scrolls so [line] sits at the top of the viewport, unfolding it first if hidden.
     *
     * @see revealLine
     * @see goToPosition
     */
    fun scrollToLine(line: Int) = scrollToLineImpl(line)

    /**
     * Scrolls vertically to the bottom of the document without changing horizontal scroll.
     *
     * @see isAtBottom
     * @see setScrollPosition
     */
    fun scrollToBottom() = scrollToBottomImpl()

    /**
     * Sets the editor scroll offset clamped to the current scrollable bounds.
     */
    fun setScrollPosition(
        x: Float = scrollX,
        y: Float = scrollY,
    ) = setScrollPositionImpl(x, y)

    /**
     * Whether the viewport is within [thresholdPx] pixels of the bottom of the document.
     */
    fun isAtBottom(
        thresholdPx: Float = lineHeightPx.coerceAtLeast(1f) * 2f,
    ): Boolean = isAtBottomImpl(thresholdPx)

    /**
     * Writes up to [EditorSettings.maxStickyLines] enclosing [FoldKind.Region] headers
     * (outermost first) into [outLines] and [outEnds], and returns how many were written.
     */
    fun collectStickyLines(
        firstVisibleLine: Int,
        outLines: IntArray,
        outEnds: IntArray,
        probeLine: Int = firstVisibleLine,
    ): Int = collectStickyLinesImpl(firstVisibleLine, outLines, outEnds, probeLine)

    fun setFoldRanges(ranges: List<FoldRange>) = setFoldRangesImpl(ranges)
    fun clearFoldRanges() = clearFoldRangesImpl()
    fun foldRangeAt(line: Int): FoldRange? = foldRangeAtImpl(line)
    fun isFolded(line: Int): Boolean = collapsedStarts.contains(line)
    fun isLineHidden(line: Int): Boolean = isLineHiddenImpl(line)
    fun foldLine(line: Int): Boolean = foldLineImpl(line)
    fun unfoldLine(line: Int): Boolean = unfoldLineImpl(line)
    fun toggleFold(line: Int): Boolean = if (collapsedStarts.contains(line)) unfoldLine(line) else foldLine(line)
    fun foldAll() = foldAllImpl()
    fun unfoldAll() = unfoldAllImpl()
    fun foldImports() = foldImportsImpl()

    /**
     * Unfolds any collapsed region that currently hides [line].
     */
    fun revealLine(line: Int) = revealLineImpl(line)

    fun setInlayHints(hints: List<InlayHint>) = setInlayHintsImpl(hints)
    fun clearInlayHints() = clearInlayHintsImpl()
    fun inlayHintsOnLine(line: Int): List<InlayHint> = inlayHintsByLine.get(line) ?: emptyList()

    fun setDiagnostics(diagnostics: List<Diagnostic>) = setDiagnosticsImpl(diagnostics)
    fun clearDiagnostics() = clearDiagnosticsImpl()
    fun diagnosticsOnLine(line: Int): List<Diagnostic> = diagnosticsByLine.get(line) ?: emptyList()
    fun diagnosticsAt(line: Int, column: Int): List<Diagnostic> =
        diagnosticsByLine.get(line)?.filter { it.range.contains(line, column) } ?: emptyList()

    fun allDiagnostics(): List<Diagnostic> = allDiagnosticsList
    fun highestSeverityOnLine(line: Int): DiagnosticSeverity? = highestSeverityOnLineImpl(line)

    /**
     * Jumps to the next diagnostic after the cursor, unfolding it if hidden and wrapping around.
     *
     * @see previousDiagnostic
     */
    fun nextDiagnostic(): Diagnostic? = jumpToAdjacentDiagnostic(forward = true)

    /**
     * Jumps to the previous diagnostic before the cursor, unfolding it if hidden and wrapping around.
     *
     * @see nextDiagnostic
     */
    fun previousDiagnostic(): Diagnostic? = jumpToAdjacentDiagnostic(forward = false)

    fun setGutterMarkers(markers: List<GutterMarker>) = setGutterMarkersImpl(markers)
    fun toggleGutterMarker(marker: GutterMarker) = toggleGutterMarkerImpl(marker)
    fun removeGutterMarkers(line: Int, tag: String? = null) = removeGutterMarkersImpl(line, tag)
    fun clearGutterMarkers() = clearGutterMarkersImpl()

    /**
     * Diffs the buffer against [baselineText] (for example Git `HEAD`) to show live gutter
     * markers. Pass null to turn it off.
     *
     * @see setVcsDiffProvider
     * @see clearVcsDiff
     */
    fun setVcsBaselineText(
        baselineText: String?,
        ignoreWhitespace: Boolean = false,
        sync: Boolean = false,
    ) = setVcsBaselineTextImpl(baselineText, ignoreWhitespace, sync)

    /**
     * Attaches a custom [DiffProvider] (such as JGit). Pass null to turn VCS diffing off.
     *
     * @see setVcsBaselineText
     * @see refreshVcsDiff
     * @see clearVcsDiff
     */
    fun setVcsDiffProvider(provider: DiffProvider?, sync: Boolean = false) =
        setVcsDiffProviderImpl(provider, sync)

    /**
     * Re-runs the active [DiffProvider], for example after a commit, reset, or branch switch.
     */
    fun refreshVcsDiff(sync: Boolean = false) = refreshVcsDiffImpl(sync)

    /**
     * Detaches the active diff provider and removes VCS gutter markers.
     */
    fun clearVcsDiff() = clearVcsDiffImpl()

    fun vcsHunkOnLine(line: Int): ChangeHunk? = vcsHunkOnLineImpl(line)

    /**
     * Expands [hunk] inline above its anchor line so baseline lines can be previewed or reverted.
     *
     * @return `true` if expanded, or `false` if [hunk] was already expanded.
     */
    fun expandVcsHunkInline(hunk: ChangeHunk): Boolean = expandVcsHunkInlineImpl(hunk)

    fun collapseVcsHunkInline(hunk: ChangeHunk): Boolean = collapseVcsHunkInlineImpl(hunk)

    fun toggleVcsHunkInline(hunk: ChangeHunk): Boolean = toggleVcsHunkInlineImpl(hunk)

    fun collapseAllVcsHunksInline() = collapseAllVcsHunksInlineImpl()

    fun isVcsHunkExpandedInline(hunk: ChangeHunk): Boolean = expandedVcsHunks.contains(hunk)

    /**
     * Opens the inline preview and revert popover for [hunk] at [anchorLine].
     */
    fun showVcsPopover(hunk: ChangeHunk, anchorLine: Int = hunk.startLine) =
        showVcsPopoverImpl(hunk, anchorLine)

    fun dismissVcsPopover() = dismissVcsPopoverImpl()

    /**
     * Reverts [hunk] to its baseline text as one undo step. Returns false if the buffer is read-only.
     */
    fun revertVcsHunk(hunk: ChangeHunk): Boolean = revertVcsHunkImpl(hunk)

    /**
     * Stages [hunk] through the active [DiffProvider] when it supports staging, then refreshes the diff.
     *
     * @return `true` if staged, or `false` if there is no active provider, staging is unsupported,
     * or staging failed.
     */
    fun stageVcsHunk(hunk: ChangeHunk): Boolean = stageVcsHunkImpl(hunk)

    /**
     * Jumps to the next VCS change hunk, wrapping around.
     *
     * @see previousVcsChange
     */
    fun nextVcsChange(): ChangeHunk? = nextVcsChangeImpl()

    /**
     * Jumps to the previous VCS change hunk, wrapping around.
     *
     * @see nextVcsChange
     */
    fun previousVcsChange(): ChangeHunk? = previousVcsChangeImpl()

    fun gutterMarkersOnLine(line: Int): List<GutterMarker> = gutterMarkersByLine.get(line) ?: emptyList()

    fun setDocumentLinks(links: List<DocumentLink>) = setDocumentLinksImpl(links)
    fun clearDocumentLinks() = clearDocumentLinksImpl()

    fun setDocumentColors(colors: List<DocumentColor>) = setDocumentColorsImpl(colors)
    fun clearDocumentColors() = clearDocumentColorsImpl()
    fun documentColorsOnLine(line: Int): List<DocumentColor> = documentColorsByLine.get(line) ?: emptyList()

    fun setDocumentHighlights(highlights: List<DocumentHighlight>) = setDocumentHighlightsImpl(highlights)
    fun clearDocumentHighlights() = clearDocumentHighlightsImpl()

    internal fun documentHighlightsOnLine(line: Int): List<DocumentHighlight> =
        documentHighlightsByLine.get(line) ?: emptyList()

    fun setSemanticTokens(tokens: List<SemanticToken>) = setSemanticTokensImpl(tokens)
    fun clearSemanticTokens() = clearSemanticTokensImpl()

    fun setCodeLenses(lenses: List<CodeLens>) = setCodeLensesImpl(lenses)
    fun clearCodeLenses() = clearCodeLensesImpl()
    fun codeLensesOnLine(line: Int): List<CodeLens> = codeLensByLine.get(line) ?: emptyList()

    internal fun codeLensExtraLineCount(line: Int): Int =
        if (codeLensByLine.get(line)?.isNotEmpty() == true) 1 else 0

    internal fun vcsInlineExtraLineCount(line: Int): Int {
        val lines = expandedVcsLinesByAnchor.get(line) ?: return 0
        return 1 + lines.size // 1 compact action header row + preview lines
    }

    internal fun topExtraLineCount(line: Int): Int =
        vcsInlineExtraLineCount(line) + codeLensExtraLineCount(line)

    fun setLineAnnotations(annotations: List<LineAnnotation>) = setLineAnnotationsImpl(annotations)
    fun clearLineAnnotations() = clearLineAnnotationsImpl()
    fun lineAnnotationOnLine(line: Int): LineAnnotation? = lineAnnotationsByLine.get(line)

    /**
     * Sets full-width background tints keyed by 0-based line index.
     */
    fun setLineBackgrounds(backgrounds: Map<Int, Color>) =
        setLineBackgroundsImpl(backgrounds)

    fun clearLineBackgrounds() = clearLineBackgroundsImpl()

    /**
     * Registers [interceptor] to run before built-in shortcuts and IME handling.
     */
    fun addKeyInterceptor(interceptor: EditorKeyInterceptor) {
        if (!keyInterceptors.contains(interceptor)) keyInterceptors.add(interceptor)
    }

    fun removeKeyInterceptor(interceptor: EditorKeyInterceptor): Boolean =
        keyInterceptors.remove(interceptor)

    fun clearKeyInterceptors() {
        keyInterceptors.clear()
    }

    internal fun dispatchKeyInterceptors(event: KeyEvent): Boolean {
        for (interceptor in keyInterceptors) {
            if (interceptor.onKeyEvent(this, event)) return true
        }
        return false
    }

    internal fun dispatchCommitTextInterceptors(text: String): Boolean {
        for (interceptor in keyInterceptors) {
            if (interceptor.onCommitText(this, text)) return true
        }
        return false
    }

    fun addExtension(extension: EditorExtension) = addExtensionImpl(extension)
    fun removeExtension(extension: EditorExtension): Boolean = removeExtensionImpl(extension)
    fun removeExtension(id: String): Boolean = removeExtensionByIdImpl(id)

    fun invalidateExtensions() {
        if (extensions.isEmpty()) return
        invalidateLayouts()
    }

    fun showCompletions(items: List<CompletionItem>) = showCompletionsImpl(items)
    fun dismissCompletions() = dismissCompletionsImpl()

    fun selectNextCompletion() {
        if (completions.isEmpty()) return
        activeCompletionIndex = (activeCompletionIndex + 1) % completions.size
    }

    fun selectPreviousCompletion() {
        if (completions.isEmpty()) return
        activeCompletionIndex = (activeCompletionIndex - 1 + completions.size) % completions.size
    }

    /**
     * Accepts [item], or the currently highlighted completion when [item] is `null`.
     *
     * @return `true` if a completion was accepted, or `false` if none was available.
     */
    fun acceptCompletion(item: CompletionItem? = null): Boolean = acceptCompletionImpl(item)

    /**
     * Expands a snippet template (`$1`, `${2:default}`, `$0`, mirrored stops) from
     * [replaceStart] (inclusive) to [replaceEnd] (exclusive) and turns on `Tab`/`Shift+Tab` stop
     * navigation.
     *
     * ```
     * state.insertSnippet("fun ${1:name}(${2:arg}: Int) {\n    $0\n}")
     * ```
     *
     * @return `true` if inserted, or `false` if the buffer is read-only.
     */
    fun insertSnippet(
        template: String,
        replaceStart: Int = selStart,
        replaceEnd: Int = selEnd,
    ): Boolean = insertSnippetImpl(template, replaceStart, replaceEnd)

    /**
     * Jumps to the next snippet placeholder, exiting snippet mode once past the last stop or at `$0`.
     *
     * @return `true` if moved or exited, or `false` if no snippet is active.
     * @see previousSnippetStop
     */
    fun nextSnippetStop(): Boolean = nextSnippetStopImpl()

    /**
     * Jumps to the previous snippet placeholder (clamping at the first stop).
     *
     * @return `true` if handled, or `false` if no snippet is active.
     * @see nextSnippetStop
     */
    fun previousSnippetStop(): Boolean = previousSnippetStopImpl()

    fun exitSnippet() = exitSnippetImpl()

    internal fun snippetStopsOnLine(line: Int): List<Pair<IntRange, Boolean>> = snippetStopsOnLineImpl(line)

    /**
     * Current mirrored ranges when [isLinkedEditingActive] is `true`.
     */
    val linkedEditingRanges: List<TextRange> get() = linkedEditingRangesImpl()

    /**
     * Turns linked editing on or off. While the caret stays inside one range, edits mirror to
     * the others until the cursor leaves, `Escape` is pressed, or [LinkedEditingRanges.wordPattern]
     * stops matching.
     */
    fun setLinkedEditingRanges(ranges: LinkedEditingRanges?) = setLinkedEditingRangesImpl(ranges)

    /**
     * Activates linked editing from a list of [TextRange]s. Clears linked editing if fewer than
     * two ranges are passed.
     */
    fun setLinkedEditingRanges(ranges: List<TextRange>, wordPattern: String? = null) =
        setLinkedEditingRangesImpl(if (ranges.size < 2) null else LinkedEditingRanges(ranges, wordPattern))

    /**
     * Exits linked editing without changing the document text.
     */
    fun clearLinkedEditing() = clearLinkedEditingImpl()

    internal fun clearLinkedEditingIfOutside() = clearLinkedEditingIfOutsideImpl()
    internal fun linkedRangesOnLine(line: Int): List<Pair<IntRange, Boolean>> = linkedRangesOnLineImpl(line)

    fun showHover(info: HoverInfo?) {
        hoverInfo = info
    }

    /**
     * Emits a [HoverRequest] at UTF-16 [offset].
     */
    fun requestHoverAtOffset(offset: Int, source: HoverSource = HoverSource.Programmatic) =
        requestHoverAtOffsetImpl(offset, source)

    fun requestHoverAtCursor(source: HoverSource = HoverSource.Programmatic) =
        requestHoverAtOffset(cursor, source)

    fun showSignatureHelp(help: SignatureHelp?) {
        signatureHelp = help
    }

    fun showCodeActions(actions: List<CodeAction>, showPopup: Boolean = true) =
        showCodeActionsImpl(actions, showPopup)

    fun toggleCodeActionsPopup(): Boolean = toggleCodeActionsPopupImpl()

    internal fun activeGhostExtraLinesFor(line: Int): List<String> =
        if (line == cachedGhostLine) cachedGhostExtraLines else emptyList()

    /**
     * Shows or clears inline ghost text at `(completion.line, completion.column)`. Handles both
     * single-line suffixes and multi-line blocks that push later lines down.
     */
    fun showInlineCompletion(completion: InlineCompletion?) = showInlineCompletionImpl(completion)

    fun showInlineCompletionAtCursor(
        text: String,
        replaceRange: TextRange? = null,
        data: Any? = null,
    ) {
        (val line, val column) = cursorPosition()
        showInlineCompletion(InlineCompletion(text, line, column, replaceRange, data))
    }

    fun dismissInlineCompletion() = dismissInlineCompletionImpl()

    /**
     * Inserts the full active inline completion.
     *
     * @return `true` if accepted, or `false` if no inline completion is visible.
     */
    fun acceptInlineCompletion(): Boolean = acceptInlineCompletionImpl()

    /**
     * Inserts the next word chunk from the active inline completion.
     *
     * @return `true` if accepted, or `false` if no inline completion is visible or it is empty.
     */
    fun acceptInlineCompletionWord(): Boolean = acceptInlineCompletionWordImpl()

    fun showLinkMenu(
        link: DocumentLink,
        anchor: Offset,
        anchorLine: Int = link.range.startLine,
        anchorCol: Int = link.range.startColumn,
    ) = showLinkMenuImpl(link, anchor, anchorLine, anchorCol)

    fun dismissLinkMenu() {
        if (activeLinkMenu != null) activeLinkMenu = null
    }

    fun showTextMenu() {
        activeLinkMenu = null; textMenuVisible = true
    }

    fun dismissTextMenu() {
        if (textMenuVisible) textMenuVisible = false
    }

    fun dismissPopups() = dismissPopupsImpl()

    internal fun searchMatchesOnLine(line: Int): List<SearchMatch> = searchMatchesByLine.get(line) ?: emptyList()

    /**
     * Searches the document for [query] and updates [searchState] with the results.
     * When [selectFirst] is `true`, jumps to the first match at or after [fromOffset].
     *
     * @return The updated [SearchState].
     */
    fun find(
        query: String,
        options: SearchOptions = searchState.options,
        selectFirst: Boolean = true,
        fromOffset: Int = selStart,
    ): SearchState = findImpl(query, options, selectFirst, fromOffset)

    fun setSearchOptions(options: SearchOptions): SearchState {
        val prev = searchState
        val scope = when {
            !options.inSelection -> null
            !prev.options.inSelection -> if (hasSelection) selStart..selEnd else null
            else -> prev.selectionScope ?: if (hasSelection) selStart..selEnd else null
        }
        val effectiveOptions = if (options.inSelection && scope == null) {
            options.copy(inSelection = false)
        } else {
            options
        }
        return if (prev.isActive) {
            findWithScope(
                query = prev.query,
                options = effectiveOptions,
                selectionScope = scope,
                selectFirst = !effectiveOptions.inSelection,
                fromOffset = scope?.first ?: selStart,
            )
        } else {
            searchState = prev.copy(options = effectiveOptions, selectionScope = scope)
            searchState
        }
    }

    /**
     * Turns searching only inside the selected text on or off.
     *
     * @return `true` if updated, or `false` if [enabled] is `true` and there is no active selection.
     */
    fun setSearchInSelection(enabled: Boolean): Boolean {
        if (enabled && !hasSelection && searchState.selectionScope == null) {
            return false
        }
        setSearchOptions(searchState.options.copy(inSelection = enabled))
        return !enabled || searchState.isScopedToSelection
    }

    fun clearSearch() = clearSearchImpl()
    fun findNext(): SearchMatch? = findNextImpl()
    fun findPrevious(): SearchMatch? = findPreviousImpl()

    /**
     * Binary-searches [searchState.matches][SearchState.matches] and moves [SearchState.activeIndex] to the match
     * containing or starting at [offset] without re-running search.
     */
    internal fun syncActiveSearchMatch(offset: Int) {
        val matches = searchState.matches
        if (matches.isEmpty()) return
        var lo = 0
        var hi = matches.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val m = matches[mid]
            when {
                offset < m.startOffset -> hi = mid - 1
                offset >= m.endOffset -> lo = mid + 1
                else -> {
                    found = mid
                    break
                }
            }
        }
        if (found >= 0 && found != searchState.activeIndex) {
            searchState = searchState.copy(activeIndex = found)
            version++
        }
    }

    /**
     * Replaces the active search match with [replacement] and moves to the next match.
     *
     * @return `true` if an active match was found, or `false` if there is no active match.
     */
    fun replaceCurrent(replacement: String): Boolean = replaceCurrentImpl(replacement)

    /**
     * Replaces all active search matches with [replacement].
     *
     * @return Number of replacements made, or `0` if read-only, no search is active, the regex is
     * invalid, or nothing matched.
     */
    fun replaceAll(replacement: String): Int = replaceAllImpl(replacement)

    internal fun cachedLine(i: Int): CachedLine? = cache.get(i)

    /**
     * Returns the bracket nesting depth at the start of [targetLine], scanning back at most
     * [maxLookbackLines] lines.
     */
    internal fun bracketDepthBefore(targetLine: Int, maxLookbackLines: Int = 256): Int {
        if (!settings.rainbowBrackets || targetLine <= 0) return 0

        val clamped = targetLine.coerceAtMost(lineCount - 1)
        if (clamped <= 0) return 0

        if (rainbowDepthTextVersion == textVersion && rainbowDepthLine in 0..clamped && clamped - rainbowDepthLine <= maxLookbackLines) {
            var depth = rainbowDepthValue
            for (ln in rainbowDepthLine until clamped) {
                val cl = cache.get(ln)
                val t = cl?.text ?: buffer.line(ln)
                depth = RainbowBrackets.advanceDepth(depth, t, cl?.monoSpans)
            }
            rainbowDepthLine = clamped
            rainbowDepthValue = depth
            return depth
        }

        val scanStart = (clamped - maxLookbackLines).coerceAtLeast(0)
        var depth = 0
        for (ln in scanStart until clamped) {
            val cl = cache.get(ln)
            val t = cl?.text ?: buffer.line(ln)
            depth = RainbowBrackets.advanceDepth(depth, t, cl?.monoSpans)
        }

        rainbowDepthTextVersion = textVersion
        rainbowDepthLine = clamped
        rainbowDepthValue = depth
        return depth
    }

    internal fun prefetch(
        from: Int,
        to: Int,
        measurer: TextMeasurer,
        style: TextStyle,
        anchorLine: Int = -1,
    ) = prefetchImpl(from, to, measurer, style, anchorLine)

    /**
     * Relayouts after a font size or wrap width change without throwing away syntax or link caches.
     *
     * @see invalidateLayouts
     */
    internal fun relayoutForMetrics() = relayoutForMetricsImpl()

    /**
     * Clears layout and cached line decorations after theme, syntax, inlay, link, or language changes.
     *
     * @see relayoutForMetrics
     */
    internal fun invalidateLayouts() = invalidateLayoutsImpl()

    internal fun clampScroll() = clampScrollImpl()
    internal fun refreshSelectionInfo() = refreshSelectionInfoImpl()
    internal fun screenPositionFor(line: Int, documentColumn: Int): Offset? = screenPositionForImpl(line, documentColumn)
    internal fun screenPositionForDocumentOffset(offset: Int): Offset? = screenPositionForDocumentOffsetImpl(offset)

    /**
     * Adds an extra cursor (or selection) and merges any overlapping ranges.
     */
    fun addCursor(offset: Int, anchorOffset: Int = offset) = addCursorImpl(offset, anchorOffset)

    /**
     * Replaces all cursors at once. The last item in [cursors] becomes the primary cursor.
     */
    fun setCursors(cursors: List<Cursor>) = setCursorsImpl(cursors)

    fun clearExtraCursors(): Boolean = clearExtraCursorsImpl()

    /**
     * Selects the next occurrence of the primary selection, wrapping around. If nothing is
     * selected yet, selects the word at the primary cursor first.
     *
     * @see selectAllOccurrences
     */
    fun addNextOccurrence(): Boolean = addNextOccurrenceImpl()

    /**
     * Selects every occurrence of the current selection (or word at the cursor), capped at 500
     * cursors. Returns the total number of cursors.
     *
     * @see addNextOccurrence
     */
    fun selectAllOccurrences(): Int = selectAllOccurrencesImpl()

    /**
     * Adds a cursor one visible line above the topmost active cursor.
     *
     * @return `true` if a cursor was added, or `false` if already on the first visible line.
     * @see addCursorBelow
     */
    fun addCursorAbove(): Boolean = addCursorVertically(-1)

    /**
     * Adds a cursor one visible line below the bottommost active cursor.
     *
     * @return `true` if a cursor was added, or `false` if already on the last visible line.
     * @see addCursorAbove
     */
    fun addCursorBelow(): Boolean = addCursorVertically(1)

    /**
     * Turns a rectangular box into multi-cursor ranges, skipping folded lines. Returns the new
     * [cursorCount].
     */
    fun selectColumnBox(
        startLine: Int,
        startColumn: Int,
        endLine: Int,
        endColumn: Int,
        skipShortLines: Boolean = false,
    ): Int = selectColumnBoxImpl(startLine, startColumn, endLine, endColumn, skipShortLines)

    fun selectColumnBox(
        start: TextPosition,
        end: TextPosition,
        skipShortLines: Boolean = false,
    ): Int = selectColumnBoxImpl(start.line, start.column, end.line, end.column, skipShortLines)

    /**
     * Grows or shrinks the column selection vertically while keeping its column span.
     *
     * @return `true` if extended, or `false` if [delta] is `0`, the document is empty, or the
     * edge cursor is already at the first or last visible line.
     */
    fun extendColumnSelectionVertically(delta: Int): Boolean =
        extendColumnSelectionVerticallyImpl(delta)

    /**
     * Enables or disables rectangular column selection mode for touch dragging.
     */
    fun setColumnSelectionMode(enabled: Boolean) {
        columnSelectionMode = enabled
    }

    fun insert(text: String) = insertImpl(text)

    /**
     * Replaces the entire document text, working even when [readOnly] is `true`.
     *
     * When [preservePosition] is `true`, keeps the existing cursor, selection, and scroll offset
     * (clamped to the new document bounds) instead of resetting to offset `0`.
     */
    fun setText(
        text: String,
        preservePosition: Boolean = false,
    ) = setTextImpl(text, preservePosition)

    /**
     * Appends [text] to the end of the document without replacing the entire buffer.
     */
    fun appendText(
        text: String,
        allowWhenReadOnly: Boolean = false,
        preserveCursor: Boolean = false,
        recordUndo: Boolean = !allowWhenReadOnly,
    ) = appendTextImpl(text, allowWhenReadOnly, preserveCursor, recordUndo)

    /**
     * Applies a batch of non-overlapping [TextEdit]s as a single undo step.
     *
     * @return Number of edits applied, or `0` if read-only, [edits] is empty, or every edit is a no-op.
     * @throws IllegalArgumentException if any two edits overlap.
     */
    fun applyTextEdits(edits: List<TextEdit>): Int = applyTextEditsImpl(edits)

    internal fun replace(
        start: Int,
        end: Int,
        text: String,
        cursorAfter: Int = -1,
        sync: Boolean = true,
        allowWhenReadOnly: Boolean = false,
        recordUndoEntry: Boolean = true,
        revealCaret: Boolean = true,
    ) = replaceImpl(start, end, text, cursorAfter, sync, allowWhenReadOnly, recordUndoEntry, revealCaret)

    /**
     * Inserts typed text with auto-closing brackets and quotes, pair skip-over, selection
     * wrapping, and closing-bracket dedent.
     *
     * @see insert
     */
    fun typeText(text: String) = typeTextImpl(text)

    fun deleteBackward() = deleteBackwardImpl()
    fun deleteForward() = deleteForwardImpl()

    /**
     * Inserts a newline with auto-indent, pair splitting, and the active [lineEnding].
     */
    fun newline() = newlineImpl()

    fun indentSelection() = indentSelectionImpl()

    fun unindentSelection() = unindentSelectionImpl()

    fun duplicateLine() = duplicateLineImpl()

    fun deleteLine() = deleteLineImpl()

    fun moveLineUp(): Boolean = moveLineUpImpl()

    fun moveLineDown(): Boolean = moveLineDownImpl()

    /**
     * Toggles single-line comments on the current line or every line in the selection. Uses
     * [lineCommentPrefix] or the language default when [prefix] is `null`.
     *
     * ```
     * // Before
     * val a = 1
     * val b = 2
     *
     * // After toggleLineComment()
     * // val a = 1
     * // val b = 2
     * ```
     *
     * @return `true` if toggled, or `false` if read-only or no comment prefix is available.
     */
    fun toggleLineComment(prefix: String? = null): Boolean = toggleLineCommentImpl(prefix)

    /**
     * Merges lines into a single line separated by single spaces. Joins the current line with the
     * next when nothing (or one line) is selected, or joins all selected lines when multiple lines
     * are selected.
     *
     * Trims whitespace at joined edges and skips blank lines, keeping the caret at the end of the
     * original first line.
     *
     * ```
     * // Before
     * val x = 1
     *     + 2
     *
     * // After
     * val x = 1 + 2
     * ```
     *
     * @return `true` if lines were joined, or `false` if read-only or already on the last line
     * with no multi-line selection.
     */
    fun joinLines(): Boolean = joinLinesImpl()

    /**
     * Sorts the lines covered by a multi-line selection and keeps the sorted block selected.
     *
     * When [deduplicate] is `true`, duplicate lines are collapsed (keeping the first occurrence),
     * matched using [caseSensitive].
     *
     * ```
     * // Before
     * cherry
     * apple
     * Banana
     * apple
     *
     * // After sortLines(deduplicate = true)
     * apple
     * Banana
     * cherry
     * ```
     *
     * @return `true` if the lines changed, or `false` if read-only, only one line is selected, or
     * the result matches the existing order.
     */
    fun sortLines(
        ascending: Boolean = true,
        caseSensitive: Boolean = false,
        deduplicate: Boolean = false,
    ): Boolean = sortLinesImpl(ascending, caseSensitive, deduplicate)

    /**
     * Changes the letter case of the selected text using [transform], keeping it selected.
     * When nothing is selected, transforms the identifier word under the cursor instead.
     *
     * ```
     * // "hello world" with CaseTransform.Upper -> "HELLO WORLD"
     * // "hello world" with CaseTransform.Title -> "Hello World"
     * // "HeLLo"       with CaseTransform.Toggle -> "hEllO"
     * ```
     *
     * @return `true` if the text changed, or `false` if read-only, nothing matched, or the result
     * was unchanged.
     */
    fun transformSelectionCase(transform: CaseTransform): Boolean = transformSelectionCaseImpl(transform)

    /**
     * Toggles block comment delimiters around the selection, or the current line when nothing is
     * selected. Uses language defaults when [open] or [close] is `null`.
     *
     * ```
     * // Before (with "value" selected in Kotlin)
     * val x = value
     *
     * // After toggleBlockComment()
     * val x = /* value */
     * ```
     *
     * @return `true` if toggled, or `false` if read-only or no delimiters are available for the language.
     */
    fun toggleBlockComment(open: String? = null, close: String? = null): Boolean =
        toggleBlockCommentImpl(open, close)

    /**
     * Moves the caret to `(line, column)` and unfolds that line first if it is hidden.
     */
    fun goToPosition(
        line: Int,
        column: Int = 0,
        oneBased: Boolean = false,
        centerVertically: Boolean = true,
    ) = goToPositionImpl(line, column, oneBased, centerVertically)

    internal fun imeCommit(text: String, newCursorPos: Int, composing: Boolean) =
        imeCommitImpl(text, newCursorPos, composing)

    internal fun imeDeleteSurrounding(before: Int, after: Int) =
        imeDeleteSurroundingImpl(before, after)

    internal fun imeSetComposingRegion(start: Int, end: Int) {
        composingStart = min(start, end).coerceIn(0, length)
        composingEnd = max(start, end).coerceIn(0, length)
        if (composingStart == composingEnd) {
            composingStart = -1; composingEnd = -1
        }
    }

    internal fun imeFinishComposing() {
        composingStart = -1; composingEnd = -1
    }

    /**
     * @param extend Keeps the current selection anchor and stretches the selection to [offset].
     */
    fun moveCursorTo(offset: Int, extend: Boolean = false) = moveCursorToImpl(offset, extend)

    /**
     * @param extend Keeps the current selection anchor and stretches the selection to `(line, column)`.
     */
    fun moveCursorToPosition(line: Int, column: Int, extend: Boolean = false) =
        moveCursorToPositionImpl(line, column, extend)

    /**
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun moveHorizontal(forward: Boolean, extend: Boolean) = moveHorizontalImpl(forward, extend)

    /**
     * @param delta Number of lines to move (negative for up, positive for down).
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun moveVertical(delta: Int, extend: Boolean) = moveVerticalImpl(delta, extend)

    /**
     * @param end `true` for end of line, `false` for start of line.
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun moveToLineEdge(end: Boolean, extend: Boolean) = moveToLineEdgeImpl(end, extend)

    /**
     * @param end `true` for end of document, `false` for start of document.
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun moveToDocumentEdge(end: Boolean, extend: Boolean) = moveCursorTo(if (end) length else 0, extend)

    /**
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun movePage(forward: Boolean, extend: Boolean) = movePageImpl(forward, extend)

    /**
     * @param extend Keeps the current selection anchor and stretches the selection instead of collapsing it.
     */
    fun moveWordHorizontal(forward: Boolean, extend: Boolean) = moveWordHorizontalImpl(forward, extend)

    fun selectAll() {
        extraCursors = emptyList()
        anchor = 0
        cursor = length

        clearLinkedEditingIfOutside()
        touchCaret()
        imeSync?.invoke()

        emitEvent {
            val cLine = buffer.lineOf(cursor)
            SelectionChanged(0, length, cLine, cursor - buffer.lineStart(cLine))
        }
    }

    fun selectRange(start: Int, end: Int, reveal: Boolean = true) {
        extraCursors = emptyList()
        anchor = start.coerceIn(0, length)
        cursor = end.coerceIn(0, length)

        clearLinkedEditingIfOutside()

        val cLine = buffer.lineOf(cursor)
        if (reveal) revealLine(cLine)

        composingStart = -1
        composingEnd = -1

        if (reveal) {
            touchCaret()
        } else {
            caretOn = true
        }

        emitEvent { SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)) }
        imeSync?.invoke()
    }

    fun selectWordAt(offset: Int) = selectWordAtImpl(offset)

    /**
     * Expands the primary selection to the enclosing syntax node.
     *
     * @return `true` if the selection expanded, or `false` if no larger range was found.
     * @see shrinkSelection
     */
    fun expandSelection(): Boolean = expandSelectionImpl()

    /**
     * Restores the previous selection saved by [expandSelection].
     *
     * @return `true` if a previous selection was restored, or `false` if the history stack is empty.
     * @see expandSelection
     */
    fun shrinkSelection(): Boolean = shrinkSelectionImpl()

    /**
     * Selects the entire line containing [offset] (even if wrapped across multiple rows),
     * including its trailing newline unless it is the last line.
     */
    fun selectLineAt(offset: Int) = selectLineAtImpl(offset)

    /**
     * Returns structural symbols from the current syntax tree in document order with 0-based `depth`.
     *
     * @see symbolBreadcrumbs
     * @see jumpToSymbol
     */
    fun documentSymbols(): List<DocumentSymbol> = documentSymbolsImpl()

    /**
     * Returns the enclosing symbols from root to leaf at UTF-16 [offset].
     *
     * @see documentSymbols
     * @see jumpToSymbol
     */
    fun symbolBreadcrumbs(offset: Int = cursor): List<DocumentSymbol> = symbolBreadcrumbsImpl(offset)

    /**
     * Unfolds [symbol] if hidden, scrolls to it, and moves the caret to its identifier.
     *
     * @see documentSymbols
     */
    fun jumpToSymbol(symbol: DocumentSymbol) = jumpToSymbolImpl(symbol)

    /**
     * Reverts the most recent edit.
     *
     * @return `true` if an edit was undone, or `false` if read-only or there is nothing to undo.
     * @see redo
     */
    fun undo(): Boolean = if (readOnly) false else swapHistory(history.undoStack, history.redoStack)

    /**
     * Re-applies the most recently undone edit.
     *
     * @return `true` if an edit was redone, or `false` if read-only or there is nothing to redo.
     * @see undo
     */
    fun redo(): Boolean = if (readOnly) false else swapHistory(history.redoStack, history.undoStack)

    /**
     * Captures a serializable [EditorSessionSnapshot] with settings, cursors, scroll position,
     * folds, revision, optional text, and bounded undo/redo history.
     *
     * @see restoreSessionSnapshot
     */
    fun captureSessionSnapshot(
        includeText: Boolean = false,
        maxUndoEntries: Int = SESSION_DEFAULT_MAX_UNDO_ENTRIES,
        maxUndoBytes: Int = SESSION_DEFAULT_MAX_UNDO_BYTES,
    ): EditorSessionSnapshot = captureSessionSnapshotImpl(includeText, maxUndoEntries, maxUndoBytes)

    fun restoreSessionSnapshot(
        snapshot: EditorSessionSnapshot,
        restoreSettings: Boolean = true,
        restoreHistory: Boolean = true,
    ) = restoreSessionSnapshotImpl(snapshot, restoreSettings, restoreHistory)

    override fun close() {
        if (closed) return
        closed = true
        cancelActiveParse()
        foldJob?.cancel()
        foldJob = null
        searchJob?.cancel()
        vcsDiffJob?.cancel()
        vcsDiffProvider?.close()
        vcsDiffProvider = null
        scope.cancel()
        clearUndo()
        val old = buffer
        buffer = Buffer.Closed
        old.close()
    }

    companion object {
        internal const val SYNC_PARSE_LIMIT = 64 * 1024
        internal const val SYNC_SEARCH_LIMIT = 64 * 1024
        internal const val SYNC_EDIT_THRESHOLD = 16 * 1024
        internal const val SYNC_EDIT_DOC_LIMIT = 512 * 1024

        internal const val SEARCH_DEBOUNCE_MS = 80L
        internal const val MAX_SEARCH_MATCHES = 5_000
        internal const val VCS_DIFF_DEBOUNCE_MS = 120L

        internal const val DEFAULT_SAVE_CHUNK_BYTES = 64 * 1024
        internal const val DEFAULT_LOAD_CHUNK_BYTES = 256 * 1024

        internal val EMPTY_INT_ARRAY = IntArray(0)
        internal val EMPTY_BYTE_ARRAY = ByteArray(0)
        internal val EMPTY_STYLE_TABLE = emptyArray<SpanStyle?>()
        internal val EMPTY_SPAN_STYLES = emptyArray<SpanStyle>()
    }
}
