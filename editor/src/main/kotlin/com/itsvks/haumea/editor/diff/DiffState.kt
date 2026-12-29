package com.itsvks.haumea.editor.diff

import android.util.SparseArray
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.EditorSettings
import com.itsvks.haumea.event.EventListener
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterMarker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds

internal class CachedDiffText(
    val layout: TextLayoutResult,
    val width: Float,
    val height: Float = layout.size.height.toFloat(),
    var lastFrame: Int = 0,
)

/**
 * Holds the two documents, view options, navigation state, and actions for [DiffEditor].
 *
 * Call [close] when you are finished with this state so its documents and background work are
 * cleaned up.
 *
 * @param originalText Initial text of the baseline document.
 * @param modifiedText Initial text of the updated document.
 * @param language Language used for syntax highlighting in both documents.
 * @param settings Shared editor display and editing settings.
 * @param mode Initial layout mode for the diff view.
 * @param contextLines Number of unchanged lines kept visible around each change when collapsed.
 * @param collapseUnchanged Whether long unchanged sections start collapsed.
 * @param ignoreWhitespace Whether whitespace-only differences are ignored when comparing.
 * @param editable Whether changes can be edited, reverted, or accepted.
 * @param originalTitle Heading displayed for the baseline document.
 * @param modifiedTitle Heading displayed for the updated document.
 */
@Stable
class DiffState(
    originalText: String,
    modifiedText: String,
    language: Language = Language.PlainText,
    settings: EditorSettings = EditorSettings(),
    mode: DiffMode = DiffMode.Auto,
    contextLines: Int = 3,
    collapseUnchanged: Boolean = true,
    ignoreWhitespace: Boolean = false,
    editable: Boolean = true,
    val originalTitle: String = "Original",
    val modifiedTitle: String = "Modified",
) : AutoCloseable {

    private val contextLinesState = mutableIntStateOf(contextLines.coerceAtLeast(0))
    private val collapseUnchangedState = mutableStateOf(collapseUnchanged)
    private val wordWrapState = mutableStateOf(false)
    private val ignoreWhitespaceState = mutableStateOf(ignoreWhitespace)
    private val editableState = mutableStateOf(editable)

    /**
     * Read-only baseline document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [DiffState] so diff results and history stay
     * in sync.
     */
    @DirectDiffStateAccess
    val original = EditorState(
        initialText = originalText,
        language = language,
        settings = settings,
        readOnly = true,
    )

    /**
     * Updated document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [DiffState] so diff results and history stay
     * in sync.
     */
    @DirectDiffStateAccess
    val modified = EditorState(
        initialText = modifiedText,
        language = language,
        settings = settings,
        readOnly = !editable,
    )

    /**
     * Current text of the baseline document.
     */
    val originalText: String
        get() = original.text

    /**
     * Current text of the updated document.
     */
    val modifiedText: String
        get() = modified.text

    /**
     * Layout mode controlling whether the diff is shown unified, side by side, or automatically.
     */
    var mode: DiffMode by mutableStateOf(mode)

    /**
     * Number of unchanged lines shown above and below each change when unchanged sections are
     * collapsed. Values below `0` are treated as `0`.
     */
    var contextLines: Int
        get() = contextLinesState.intValue
        set(value) {
            val next = value.coerceAtLeast(0)
            if (contextLinesState.intValue == next) return
            contextLinesState.intValue = next
            rebuildVisualRows()
        }

    /**
     * Whether long unchanged sections are folded into expandable placeholder rows.
     */
    var collapseUnchanged: Boolean
        get() = collapseUnchangedState.value
        set(value) {
            if (collapseUnchangedState.value == value) return
            collapseUnchangedState.value = value
            clearSelection()
            rebuildVisualRows()
        }

    /**
     * Whether long lines wrap to fit within the pane width instead of scrolling horizontally.
     */
    var wordWrap: Boolean
        get() = wordWrapState.value
        set(value) {
            if (wordWrapState.value == value) return
            wordWrapState.value = value
            scrollX = 0f
            oldLayoutCache.clear()
            newLayoutCache.clear()
            maxContentWidth = 0f
            renderVersion++
        }

    /**
     * Whether differences consisting only of whitespace changes are ignored.
     */
    var ignoreWhitespace: Boolean
        get() = ignoreWhitespaceState.value
        set(value) {
            if (ignoreWhitespaceState.value == value) return
            ignoreWhitespaceState.value = value
            refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        }

    /**
     * Whether the user can edit the updated document and revert or accept changes.
     */
    var editable: Boolean
        get() = editableState.value
        set(value) {
            if (editableState.value == value) return
            editableState.value = value
            modified.setReadOnly(!value)
            if (!value) editingModified = false
        }

    /**
     * Whether the view is currently in live editing mode for the updated document instead of diff
     * review mode.
     */
    var editingModified: Boolean by mutableStateOf(false)

    /**
     * Latest comparison result between the original and modified documents.
     */
    var result: DiffResult by mutableStateOf(DiffResult.Empty)
        internal set

    /**
     * Whether a comparison update is currently in progress.
     */
    var isDiffing: Boolean by mutableStateOf(false)
        internal set

    /**
     * 0-based index of the currently focused changed hunk.
     */
    var activeHunkIndex: Int by mutableIntStateOf(0)
        internal set

    /**
     * Indices of unchanged sections that the user has expanded.
     */
    var expandedRanges: Set<Int> by mutableStateOf(emptySet())
        internal set

    /**
     * Current vertical scroll position in pixels.
     */
    var scrollY by mutableFloatStateOf(0f)
        internal set

    /**
     * Current horizontal scroll position in pixels.
     */
    var scrollX by mutableFloatStateOf(0f)
        internal set

    /**
     * Current display zoom multiplier relative to the configured font size.
     */
    var zoomFactor by mutableFloatStateOf(1f)
        internal set

    /**
     * Whether the find bar is currently visible.
     */
    var showFindBar: Boolean by mutableStateOf(false)
        internal set

    /**
     * Current search text entered in the find bar.
     */
    var findQuery: String by mutableStateOf("")
        internal set

    /**
     * Whether diff search distinguishes between uppercase and lowercase letters.
     */
    var findMatchCase: Boolean by mutableStateOf(false)
        internal set

    /**
     * All matches found for the current [findQuery] across both sides of the diff.
     */
    var diffMatches: List<DiffMatch> by mutableStateOf(emptyList())
        internal set

    /**
     * 0-based index of the currently focused match in [diffMatches].
     */
    var activeMatchIndex: Int by mutableIntStateOf(0)
        internal set

    /**
     * Row index where the current selection began, or `-1` when nothing is selected.
     */
    var selectedStartRow: Int by mutableIntStateOf(-1)
        internal set

    /**
     * Row index where the current selection ends, or `-1` when nothing is selected.
     */
    var selectedEndRow: Int by mutableIntStateOf(-1)
        internal set

    /**
     * Side of the diff associated with the current selection in side-by-side mode, or `null`.
     */
    var selectionSide: DiffSide? by mutableStateOf(null)
        internal set

    /**
     * Whether one or more rows are currently selected.
     */
    val hasSelection: Boolean
        get() = selectedStartRow >= 0 && selectedEndRow >= 0

    /**
     * Whether there is an edit, revert, or accept action available to undo.
     */
    var canUndo: Boolean by mutableStateOf(false)
        private set

    /**
     * Whether there is a previously undone action available to redo.
     */
    var canRedo: Boolean by mutableStateOf(false)
        private set

    /**
     * Current rows for unified display.
     */
    val unifiedRows: List<DiffUnifiedRow>
        get() = buildUnifiedRows(
            result = result,
            oldLines = if (original.length == 0) emptyList() else original.buffer.lines(0, original.lineCount),
            newLines = if (modified.length == 0) emptyList() else modified.buffer.lines(0, modified.lineCount),
            contextLines = contextLines,
            collapseUnchanged = collapseUnchanged,
            expandedRanges = expandedRanges,
        )

    /**
     * Current rows for side-by-side display.
     */
    val splitRows: List<DiffSplitRow>
        get() = buildSplitRows(
            result = result,
            oldLines = if (original.length == 0) emptyList() else original.buffer.lines(0, original.lineCount),
            newLines = if (modified.length == 0) emptyList() else modified.buffer.lines(0, modified.lineCount),
            contextLines = contextLines,
            collapseUnchanged = collapseUnchanged,
            expandedRanges = expandedRanges,
        )

    internal var renderVersion by mutableIntStateOf(0)
    internal var maxContentWidth = 0f
    internal var lastViewportHeight = 0f
    internal var lastLineHeight = 0f

    internal val findOldByLine = SparseArray<ArrayList<DiffMatch>>()
    internal val findNewByLine = SparseArray<ArrayList<DiffMatch>>()

    internal var unifiedRowTable = RowIndex.EmptyUnified
    internal var splitRowTable = RowIndex.EmptySplit
    internal var unifiedTicks = IntArray(0)
    internal var splitTicks = IntArray(0)

    internal val inlineOldByLine = SparseArray<ArrayList<DiffInlineSpan>>()
    internal val inlineNewByLine = SparseArray<ArrayList<DiffInlineSpan>>()
    internal val oldLayoutCache = SparseArray<CachedDiffText>()
    internal val newLayoutCache = SparseArray<CachedDiffText>()

    private var findJob: Job? = null
    private var findRequestId = 0

    private val undoSources = ArrayDeque<DiffSide>()
    private val redoSources = ArrayDeque<DiffSide>()
    private var lastUndoCount = 0
    private var lastRedoCount = 0
    private var performingHistoryOp = false

    private var cachedLayoutKey: Any? = null
    private var lastWrapWidthPx = 0
    private var lastOriginalRevision = -1
    private var lastModifiedRevision = -1
    private var cacheFrame = 0
    private val prefetchScratchRow = VisualRow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var diffJob: Job? = null
    private var requestId = 0
    private var closed = false

    private val changeListener = EventListener { event ->
        if (event is TextChanged && !closed) {
            if (!performingHistoryOp) {
                val currentUndoCount = modified.history.undoStack.size
                if (currentUndoCount > lastUndoCount) {
                    repeat(currentUndoCount - lastUndoCount) { undoSources.addLast(DiffSide.Modified) }
                    redoSources.clear()
                }
                lastUndoCount = currentUndoCount
                lastRedoCount = modified.history.redoStack.size
                syncHistoryFlags()
            }
            newLayoutCache.clear()
            maxContentWidth = 0f
            scheduleDiff(debounceMs = DIFF_DEBOUNCE_MS)
        }
    }

    init {
        modified.addEventListener(changeListener)
        refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        syncHistoryFlags()
    }

    /**
     * Changes the text zoom level, keeping the result within the configured font size range.
     *
     * @param factor Desired zoom multiplier, where `1f` is the default font size.
     */
    fun setZoom(factor: Float) {
        val baseSp = modified.settings.fontSize.value.coerceAtLeast(1f)
        val minZ = (modified.settings.minFontSize.value / baseSp).coerceAtLeast(0.5f)
        val maxZ = (modified.settings.maxFontSize.value / baseSp).coerceAtLeast(1f)
        val clamped = factor.coerceIn(minZ, maxZ)

        if (abs(clamped - zoomFactor) < 0.005f) return

        zoomFactor = clamped
        oldLayoutCache.clear()
        newLayoutCache.clear()
        maxContentWidth = 0f
        renderVersion++
    }

    /**
     * Restores the text zoom level back to its default size (`1f`).
     */
    fun resetZoom() = setZoom(1f)

    /**
     * Undoes the last change, whether it was an edit, revert, or accept action.
     *
     * @return `true` if something was undone, or `false` if there is nothing to undo.
     */
    fun undo(): Boolean {
        val side = undoSources.lastOrNull()

        val undone = if (side == DiffSide.Original) {
            val wasReadOnly = original.readOnly
            original.setReadOnly(false)
            performingHistoryOp = true

            try {
                if (original.undo()) {
                    undoSources.removeLast()
                    redoSources.addLast(DiffSide.Original)
                    oldLayoutCache.clear()
                    true
                } else false
            } finally {
                performingHistoryOp = false
                original.setReadOnly(wasReadOnly)
            }
        } else {
            performingHistoryOp = true

            try {
                if (modified.undo()) {
                    if (undoSources.isNotEmpty()) undoSources.removeLast()

                    redoSources.addLast(DiffSide.Modified)
                    lastUndoCount = modified.history.undoStack.size
                    lastRedoCount = modified.history.redoStack.size
                    newLayoutCache.clear()
                    true
                } else false
            } finally {
                performingHistoryOp = false
            }
        }

        if (undone) {
            syncHistoryFlags()
            refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        }

        return undone
    }

    /**
     * Redoes the most recently undone edit, revert, or accept action.
     *
     * @return `true` if something was redone, or `false` if there is nothing to redo.
     */
    fun redo(): Boolean {
        val side = redoSources.lastOrNull()

        val redone = if (side == DiffSide.Original) {
            val wasReadOnly = original.readOnly
            original.setReadOnly(false)
            performingHistoryOp = true

            try {
                if (original.redo()) {
                    redoSources.removeLast()
                    undoSources.addLast(DiffSide.Original)
                    oldLayoutCache.clear()
                    true
                } else false
            } finally {
                performingHistoryOp = false
                original.setReadOnly(wasReadOnly)
            }
        } else {
            performingHistoryOp = true

            try {
                if (modified.redo()) {
                    if (redoSources.isNotEmpty()) redoSources.removeLast()

                    undoSources.addLast(DiffSide.Modified)
                    lastUndoCount = modified.history.undoStack.size
                    lastRedoCount = modified.history.redoStack.size
                    newLayoutCache.clear()
                    true
                } else false
            } finally {
                performingHistoryOp = false
            }
        }

        if (redone) {
            syncHistoryFlags()
            refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        }

        return redone
    }

    /**
     * Applies new editor [settings].
     */
    fun updateSettings(settings: EditorSettings) {
        original.updateSettings(settings)
        modified.updateSettings(settings)
        oldLayoutCache.clear()
        newLayoutCache.clear()
        maxContentWidth = 0f
        renderVersion++
    }

    /**
     * Expands an unchanged section if it is collapsed, or collapses it if it is expanded.
     *
     * @param rangeIndex Identifier of the unchanged section to toggle.
     */
    fun toggleCollapsedRange(rangeIndex: Int) {
        expandedRanges = if (rangeIndex in expandedRanges) {
            expandedRanges - rangeIndex
        } else {
            expandedRanges + rangeIndex
        }
        rebuildVisualRows()
    }

    fun expandAll() {
        expandedRanges = result.ops.indices.filter { result.ops[it].kind == DiffOpKind.Equal }.toSet()
        rebuildVisualRows()
    }

    fun collapseAll() {
        expandedRanges = emptySet()
        rebuildVisualRows()
    }

    /**
     * Recompares the original and modified documents to bring differences up to date.
     *
     * @param sync Whether to finish the update before returning.
     */
    fun refreshDiff(sync: Boolean = false) {
        if (closed) return

        if (sync) {
            diffJob?.cancel()
            diffJob = null
            requestId++
            val originalSnapshot = original.buffer.snapshot()
            val modifiedSnapshot = modified.buffer.snapshot()
            val flat = try {
                originalSnapshot.diffTo(modifiedSnapshot, ignoreWhitespace, includeInline = true)
            } finally {
                originalSnapshot.free()
                modifiedSnapshot.free()
            }
            applyDiffResult(unpackDiffResult(flat))
        } else {
            scheduleDiff(debounceMs = 0L)
        }
    }

    fun openDiffFind() {
        showFindBar = true
    }

    fun clearDiffFind() {
        findJob?.cancel()
        findJob = null
        findRequestId++
        showFindBar = false
        findQuery = ""
        diffMatches = emptyList()
        activeMatchIndex = 0
        findOldByLine.clear()
        findNewByLine.clear()
        renderVersion++
    }

    /**
     * Searches both documents for [query] and highlights matching text.
     *
     * If [query] is empty, existing search results are cleared.
     *
     * @param query Text to find.
     * @param matchCase Whether the search should be case-sensitive.
     * @param isSplit Whether the diff is currently shown side by side.
     * @param autoJump Whether to scroll to the first match when found.
     */
    fun findInDiff(
        query: String,
        matchCase: Boolean = findMatchCase,
        isSplit: Boolean = false,
        autoJump: Boolean = true,
    ) {
        findQuery = query
        findMatchCase = matchCase
        findJob?.cancel()

        if (query.isEmpty() || closed) {
            findOldByLine.clear()
            findNewByLine.clear()
            diffMatches = emptyList()
            activeMatchIndex = 0
            renderVersion++
            return
        }

        val currentRequestId = ++findRequestId
        val originalSnapshot = original.buffer.snapshot()
        val modifiedSnapshot = modified.buffer.snapshot()
        val opsSnapshot = result.ops

        findJob = scope.launch {
            try {
                val found = withContext(Dispatchers.Default) {
                    collectDiffMatchesFromSnapshots(originalSnapshot, modifiedSnapshot, opsSnapshot, query, matchCase)
                }

                if (isActive && !closed && currentRequestId == findRequestId) {
                    findOldByLine.clear()
                    findNewByLine.clear()

                    for (match in found) {
                        val target = if (match.side == DiffSide.Original) findOldByLine else findNewByLine
                        val list = target.get(match.line)
                        if (list == null) {
                            target.put(match.line, arrayListOf(match))
                        } else {
                            list.add(match)
                        }
                    }

                    diffMatches = found
                    activeMatchIndex = 0
                    renderVersion++

                    if (autoJump && found.isNotEmpty()) {
                        jumpToMatchImpl(found[0], lastLineHeight, isSplit)
                    }
                }
            } finally {
                originalSnapshot.free()
                modifiedSnapshot.free()
            }
        }
    }

    /**
     * Selects and scrolls to the next search match, wrapping around to the first match.
     *
     * @param lineHeight Row height in pixels used to compute the scroll target.
     * @param isSplit Whether the diff is currently shown side by side.
     * @return The active match, or `null` if there are no matches.
     */
    fun nextMatch(lineHeight: Float = lastLineHeight, isSplit: Boolean = false): DiffMatch? {
        if (diffMatches.isEmpty()) return null

        activeMatchIndex = (activeMatchIndex + 1) % diffMatches.size
        val match = diffMatches[activeMatchIndex]
        jumpToMatchImpl(match, lineHeight, isSplit)
        return match
    }

    /**
     * Selects and scrolls to the previous search match, wrapping around to the last match.
     *
     * @param lineHeight Row height in pixels used to compute the scroll target.
     * @param isSplit Whether the diff is currently shown side by side.
     * @return The active match, or `null` if there are no matches.
     */
    fun previousMatch(lineHeight: Float = lastLineHeight, isSplit: Boolean = false): DiffMatch? {
        if (diffMatches.isEmpty()) return null

        activeMatchIndex = (activeMatchIndex - 1 + diffMatches.size) % diffMatches.size
        val match = diffMatches[activeMatchIndex]
        jumpToMatchImpl(match, lineHeight, isSplit)
        return match
    }

    /**
     * Selects the rows between [startRow] and [endRow] inclusive.
     *
     * @param startRow First row index in the selection.
     * @param endRow Last row index in the selection.
     * @param side Which pane the selection belongs to in side-by-side mode.
     */
    fun selectRowRange(startRow: Int, endRow: Int, side: DiffSide? = selectionSide) {
        selectedStartRow = startRow
        selectedEndRow = endRow
        selectionSide = side
        renderVersion++
    }

    /**
     * Clears any active selection.
     */
    fun clearSelection() {
        if (selectedStartRow < 0 && selectedEndRow < 0 && selectionSide == null) return
        selectedStartRow = -1
        selectedEndRow = -1
        selectionSide = null
        renderVersion++
    }

    /**
     * Returns how many rows are currently selected.
     */
    fun selectedRowCount(): Int =
        if (!hasSelection) 0 else abs(selectedEndRow - selectedStartRow) + 1

    /**
     * Returns the text of the currently selected rows, or an empty string if nothing is selected.
     *
     * @param isSplit Whether the diff is currently shown side by side.
     */
    fun selectedText(isSplit: Boolean): String = selectedTextImpl(isSplit)

    /**
     * Returns `true` when the current selection contains at least one added, removed, or modified
     * line.
     *
     * @param isSplit Whether the diff is currently shown side by side.
     */
    fun selectionHasChanges(isSplit: Boolean): Boolean = selectionHasChangesImpl(isSplit)

    /**
     * Discards changes in the selected rows by restoring those lines in the modified document from
     * the original document.
     *
     * @param isSplit Whether the diff is currently shown side by side.
     * @return `true` if any lines were reverted.
     */
    fun revertSelectedLines(isSplit: Boolean): Boolean = applySelectedLinesImpl(isSplit, acceptToOriginal = false)

    /**
     * Applies changes in the selected rows into the original document.
     *
     * @param isSplit Whether the diff is currently shown side by side.
     * @return `true` if any lines were accepted.
     */
    fun acceptSelectedLines(isSplit: Boolean): Boolean = applySelectedLinesImpl(isSplit, acceptToOriginal = true)

    /**
     * Focuses and scrolls to the next changed hunk, wrapping around to the first hunk.
     *
     * @param lineHeight Row height in pixels used to compute the scroll target.
     * @param isSplit Whether the diff is currently shown side by side.
     * @return The active hunk, or `null` if the documents are identical.
     */
    fun nextHunk(lineHeight: Float = 0f, isSplit: Boolean = false): DiffRange? {
        if (result.hunks.isEmpty()) return null

        activeHunkIndex = (activeHunkIndex + 1) % result.hunks.size
        scrollToActiveHunk(lineHeight, isSplit)
        return result.hunks[activeHunkIndex]
    }

    /**
     * Focuses and scrolls to the previous changed hunk, wrapping around to the last hunk.
     *
     * @param lineHeight Row height in pixels used to compute the scroll target.
     * @param isSplit Whether the diff is currently shown side by side.
     * @return The active hunk, or `null` if the documents are identical.
     */
    fun previousHunk(lineHeight: Float = 0f, isSplit: Boolean = false): DiffRange? {
        if (result.hunks.isEmpty()) return null

        activeHunkIndex = (activeHunkIndex - 1 + result.hunks.size) % result.hunks.size
        scrollToActiveHunk(lineHeight, isSplit)
        return result.hunks[activeHunkIndex]
    }

    /**
     * Undoes the changes in [hunk] by replacing those lines in the modified document with the
     * original document.
     *
     * @return `true` if the hunk was reverted, or `false` if editing is disabled or nothing changed.
     */
    fun revertHunk(hunk: DiffRange): Boolean {
        if (!editable || !hunk.isChange) return false

        val edit = computeLineBlockEdit(
            source = original,
            sourceStart = hunk.oldStart,
            sourceEnd = hunk.oldEnd,
            target = modified,
            targetStart = hunk.newStart,
            targetEnd = hunk.newEnd,
        )

        modified.history.lastEditAt = 0L
        performingHistoryOp = true

        val applied = try {
            modified.applyTextEdits(listOf(edit)) > 0
        } finally {
            performingHistoryOp = false
        }

        if (applied) {
            undoSources.addLast(DiffSide.Modified)
            redoSources.clear()
            lastUndoCount = modified.history.undoStack.size
            lastRedoCount = modified.history.redoStack.size
            syncHistoryFlags()
            newLayoutCache.clear()
            refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        }
        return applied
    }

    /**
     * Restores the entire modified document to match the original document.
     *
     * @return `true` if any changes were reverted, or `false` if editing is disabled or both sides
     * already match.
     */
    fun revertAllHunks(): Boolean {
        if (!editable || result.isIdentical) return false

        val originalText = original.text
        modified.history.lastEditAt = 0L
        performingHistoryOp = true
        try {
            modified.replace(0, modified.length, originalText, cursorAfter = 0)
        } finally {
            performingHistoryOp = false
        }

        undoSources.addLast(DiffSide.Modified)
        redoSources.clear()
        lastUndoCount = modified.history.undoStack.size
        lastRedoCount = modified.history.redoStack.size
        syncHistoryFlags()
        newLayoutCache.clear()
        refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        return true
    }

    /**
     * Copies the changes from [hunk] into the original document.
     *
     * @return `true` if the hunk was accepted.
     */
    fun acceptHunk(hunk: DiffRange): Boolean {
        if (!hunk.isChange) return false

        val wasReadOnly = original.readOnly
        original.setReadOnly(false)
        performingHistoryOp = true

        val applied = try {
            val edit = computeLineBlockEdit(
                source = modified,
                sourceStart = hunk.newStart,
                sourceEnd = hunk.newEnd,
                target = original,
                targetStart = hunk.oldStart,
                targetEnd = hunk.oldEnd,
            )
            original.history.lastEditAt = 0L
            original.applyTextEdits(listOf(edit)) > 0
        } finally {
            performingHistoryOp = false
            original.setReadOnly(wasReadOnly)
        }

        if (applied) {
            undoSources.addLast(DiffSide.Original)
            redoSources.clear()
            syncHistoryFlags()
            oldLayoutCache.clear()
            refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
        }
        return applied
    }

    /**
     * Cancels pending work and releases resources owned by both documents.
     */
    override fun close() {
        if (closed) return
        closed = true
        modified.removeEventListener(changeListener)
        findJob?.cancel()
        diffJob?.cancel()
        scope.cancel()
        original.close()
        modified.close()
    }

    internal fun rebuildVisualRowsForOps() = rebuildVisualRows()

    internal fun applyPartialLineRange(
        oldStart: Int,
        oldEnd: Int,
        newStart: Int,
        newEnd: Int,
        acceptToOriginal: Boolean,
    ): Boolean {
        if (!editable) return false

        return if (acceptToOriginal) {
            val wasReadOnly = original.readOnly
            original.setReadOnly(false)
            performingHistoryOp = true

            val applied = try {
                val edit = computeLineBlockEdit(
                    source = modified,
                    sourceStart = newStart,
                    sourceEnd = newEnd,
                    target = original,
                    targetStart = oldStart,
                    targetEnd = oldEnd,
                )
                original.history.lastEditAt = 0L
                original.applyTextEdits(listOf(edit)) > 0
            } finally {
                performingHistoryOp = false
                original.setReadOnly(wasReadOnly)
            }

            if (applied) {
                undoSources.addLast(DiffSide.Original)
                redoSources.clear()
                syncHistoryFlags()
                oldLayoutCache.clear()
                refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
            }
            applied
        } else {
            val edit = computeLineBlockEdit(
                source = original,
                sourceStart = oldStart,
                sourceEnd = oldEnd,
                target = modified,
                targetStart = newStart,
                targetEnd = newEnd,
            )
            modified.history.lastEditAt = 0L

            performingHistoryOp = true
            val applied = try {
                modified.applyTextEdits(listOf(edit)) > 0
            } finally {
                performingHistoryOp = false
            }

            if (applied) {
                undoSources.addLast(DiffSide.Modified)
                redoSources.clear()
                lastUndoCount = modified.history.undoStack.size
                lastRedoCount = modified.history.redoStack.size
                syncHistoryFlags()
                newLayoutCache.clear()
                refreshDiff(sync = (original.length + modified.length) <= SYNC_DIFF_LIMIT)
            }
            applied
        }
    }

    internal fun prefetchWindow(
        rows: RowIndex,
        firstRow: Int,
        lastRow: Int,
        measurer: TextMeasurer,
        textStyle: TextStyle,
        colors: EditorColors,
        styleTable: Array<SpanStyle?>,
        wrapWidthPx: Int = 0,
    ) {
        val key = Triple(colors.syntax, textStyle.fontSize, textStyle.fontFamily)
        val effectiveWrap = if (wordWrap) wrapWidthPx.coerceAtLeast(40) else 0

        if (cachedLayoutKey != key || lastWrapWidthPx != effectiveWrap) {
            cachedLayoutKey = key
            lastWrapWidthPx = effectiveWrap
            oldLayoutCache.clear()
            newLayoutCache.clear()
            maxContentWidth = 0f
        }

        val startRow = firstRow.coerceAtLeast(0)
        val endRow = lastRow.coerceAtMost(rows.lastIndex)
        if (startRow > endRow) return

        val frame = ++cacheFrame
        var oldLo = Int.MAX_VALUE
        var oldHi = -1
        var newLo = Int.MAX_VALUE
        var newHi = -1
        val oldLineCount = original.lineCount
        val newLineCount = modified.lineCount
        val row = prefetchScratchRow

        for (rowIndex in startRow..endRow) {
            if (!rows.readInto(rowIndex, row)) continue
            if (row.isHunkHeader || row.kind == DiffRowKind.Collapsed) continue

            val oldLine = row.oldLine
            if (oldLine in 0 until oldLineCount) {
                val cached = oldLayoutCache.get(oldLine)

                if (cached != null) {
                    cached.lastFrame = frame
                } else if (oldLo > oldHi) {
                    oldLo = oldLine
                    oldHi = oldLine
                } else if (oldLine == oldHi + 1) {
                    oldHi = oldLine
                } else {
                    populateSideCache(
                        side = DiffSide.Original,
                        lo = oldLo,
                        hi = oldHi,
                        frame = frame,
                        wrapWidthPx = effectiveWrap,
                        measurer = measurer,
                        textStyle = textStyle,
                        styleTable = styleTable,
                        inlineWordBg = colors.diffRemovedWordBg,
                    )
                    oldLo = oldLine
                    oldHi = oldLine
                }
            }

            val newLine = row.newLine
            if (newLine in 0 until newLineCount) {
                val cached = newLayoutCache.get(newLine)
                if (cached != null) {
                    cached.lastFrame = frame
                } else if (newLo > newHi) {
                    newLo = newLine
                    newHi = newLine
                } else if (newLine == newHi + 1) {
                    newHi = newLine
                } else {
                    populateSideCache(
                        side = DiffSide.Modified,
                        lo = newLo,
                        hi = newHi,
                        frame = frame,
                        wrapWidthPx = effectiveWrap,
                        measurer = measurer,
                        textStyle = textStyle,
                        styleTable = styleTable,
                        inlineWordBg = colors.diffAddedWordBg,
                    )
                    newLo = newLine
                    newHi = newLine
                }
            }
        }

        if (oldLo <= oldHi) {
            populateSideCache(
                side = DiffSide.Original,
                lo = oldLo,
                hi = oldHi,
                frame = frame,
                wrapWidthPx = effectiveWrap,
                measurer = measurer,
                textStyle = textStyle,
                styleTable = styleTable,
                inlineWordBg = colors.diffRemovedWordBg,
            )
        }

        if (newLo <= newHi) {
            populateSideCache(
                side = DiffSide.Modified,
                lo = newLo,
                hi = newHi,
                frame = frame,
                wrapWidthPx = effectiveWrap,
                measurer = measurer,
                textStyle = textStyle,
                styleTable = styleTable,
                inlineWordBg = colors.diffAddedWordBg,
            )
        }

        evictStaleCache(oldLayoutCache, frame)
        evictStaleCache(newLayoutCache, frame)
    }

    private fun syncHistoryFlags() {
        canUndo = undoSources.isNotEmpty() || modified.canUndo
        canRedo = redoSources.isNotEmpty() || modified.canRedo
    }

    private fun scheduleDiff(debounceMs: Long) {
        diffJob?.cancel()
        if (closed) return

        val currentRequestId = ++requestId
        val originalSnapshot = original.buffer.snapshot()
        val modifiedSnapshot = modified.buffer.snapshot()
        val shouldIgnoreWhitespace = ignoreWhitespace

        isDiffing = true
        diffJob = scope.launch {
            try {
                if (debounceMs > 0L) delay(debounceMs.milliseconds)

                val unpacked = withContext(Dispatchers.Default) {
                    val flat = originalSnapshot.diffTo(modifiedSnapshot, shouldIgnoreWhitespace, includeInline = true)
                    unpackDiffResult(flat)
                }

                if (isActive && !closed && currentRequestId == requestId) {
                    applyDiffResult(unpacked)
                }
            } finally {
                originalSnapshot.free()
                modifiedSnapshot.free()
            }
        }
    }

    private fun applyDiffResult(next: DiffResult) {
        isDiffing = false
        result = next
        expandedRanges = emptySet()
        activeHunkIndex = if (next.hunks.isEmpty()) 0 else activeHunkIndex.coerceIn(0, next.hunks.lastIndex)

        val prevOldInline = IntArray(inlineOldByLine.size) { inlineOldByLine.keyAt(it) }
        val prevNewInline = IntArray(inlineNewByLine.size) { inlineNewByLine.keyAt(it) }

        inlineOldByLine.clear()
        inlineNewByLine.clear()
        for (span in next.inlineSpans) {
            val target = if (span.side == DiffSide.Original) inlineOldByLine else inlineNewByLine
            val existing = target.get(span.line)

            if (existing == null) {
                target.put(span.line, arrayListOf(span))
            } else {
                existing.add(span)
            }
        }

        val origChanged = original.revision != lastOriginalRevision
        val modChanged = modified.revision != lastModifiedRevision
        lastOriginalRevision = original.revision
        lastModifiedRevision = modified.revision

        if (origChanged) {
            oldLayoutCache.clear()
        } else {
            for (ln in prevOldInline) {
                oldLayoutCache.remove(ln)
            }

            for (i in 0 until inlineOldByLine.size) {
                oldLayoutCache.remove(inlineOldByLine.keyAt(i))
            }
        }

        if (modChanged) {
            newLayoutCache.clear()
        } else {
            for (ln in prevNewInline) {
                newLayoutCache.remove(ln)
            }

            for (i in 0 until inlineNewByLine.size) {
                newLayoutCache.remove(inlineNewByLine.keyAt(i))
            }
        }

        if (origChanged || modChanged) {
            maxContentWidth = 0f
            clearSelection()
        }

        rebuildVisualRows()
        syncModifiedGutterMarkers(next)

        if (showFindBar && findQuery.isNotEmpty()) {
            findInDiff(findQuery, findMatchCase, isSplit = false, autoJump = false)
        }
    }

    private fun rebuildVisualRows() {
        val built = RowIndex.build(
            result = result,
            contextLines = contextLines,
            collapseUnchanged = collapseUnchanged,
            expandedRanges = expandedRanges,
        )

        unifiedRowTable = built.unified
        splitRowTable = built.split
        unifiedTicks = built.unifiedTicks
        splitTicks = built.splitTicks
        if (lastLineHeight > 0f && lastViewportHeight > 0f) {
            val lineHeight = lastLineHeight
            val viewportHeight = lastViewportHeight
            val rows = max(built.unified.size, built.split.size)
            val maxY = max(
                0f,
                rows * lineHeight - viewportHeight + modified.settings.extraBottomSpacePx(lineHeight, viewportHeight)
            )
            if (scrollY > maxY) scrollY = maxY
        }
        renderVersion++
    }

    private fun syncModifiedGutterMarkers(diff: DiffResult) {
        val markers = ArrayList<GutterMarker>()

        for ((val newStart, val newEnd, val kind) in diff.hunks) {
            when (kind) {
                DiffOpKind.Insert -> for (ln in newStart until newEnd) {
                    markers.add(GutterMarker(line = ln, icon = GutterIcon.Added(), tag = "diff"))
                }

                DiffOpKind.Replace -> for (ln in newStart until newEnd) {
                    markers.add(GutterMarker(line = ln, icon = GutterIcon.Modified(), tag = "diff"))
                }

                DiffOpKind.Delete -> {
                    val ln = newStart.coerceIn(0, (modified.lineCount - 1).coerceAtLeast(0))
                    markers.add(GutterMarker(line = ln, icon = GutterIcon.Deleted(), tag = "diff"))
                }

                DiffOpKind.Equal -> Unit
            }
        }
        modified.setGutterMarkers(markers)
    }

    private fun scrollToActiveHunk(lineHeight: Float, isSplit: Boolean) {
        val hunk = result.hunks.getOrNull(activeHunkIndex) ?: return

        if (editingModified) {
            modified.goToPosition(hunk.newStart.coerceIn(0, (modified.lineCount - 1).coerceAtLeast(0)), 0)
            return
        }

        if (lineHeight > 0f) {
            val table = if (isSplit) splitRowTable else unifiedRowTable
            val rowIndex = table.hunkHeaderRow(activeHunkIndex)

            if (rowIndex >= 0) {
                val targetScrollY = (rowIndex - 1).coerceAtLeast(0) * lineHeight
                scrollY = if (lastViewportHeight > 0f) {
                    val maxScrollY = max(
                        0f,
                        table.size * lineHeight - lastViewportHeight + modified.settings.extraBottomSpacePx(
                            lineHeight,
                            lastViewportHeight,
                        ),
                    )
                    targetScrollY.coerceIn(0f, maxScrollY)
                } else {
                    targetScrollY
                }
                renderVersion++
            }
        }
    }

    private fun evictStaleCache(cache: SparseArray<CachedDiffText>, frame: Int) {
        if (cache.size <= MAX_CACHED_LINES) return

        for (k in cache.size - 1 downTo 0) {
            if (frame - cache.valueAt(k).lastFrame > 4) {
                cache.removeAt(k)
            }
        }
    }

    private fun populateSideCache(
        side: DiffSide,
        lo: Int,
        hi: Int,
        frame: Int,
        wrapWidthPx: Int,
        measurer: TextMeasurer,
        textStyle: TextStyle,
        styleTable: Array<SpanStyle?>,
        inlineWordBg: Color,
    ) {
        val editor = if (side == DiffSide.Original) original else modified
        val cache = if (side == DiffSide.Original) oldLayoutCache else newLayoutCache
        val inlineMap = if (side == DiffSide.Original) inlineOldByLine else inlineNewByLine

        val texts = editor.buffer.lines(lo, hi + 1)
        val spans = if (editor.buffer.hasGrammar && styleTable.isNotEmpty()) {
            editor.buffer.highlightLines(lo, hi + 1)
        } else IntArray(0)

        var spanIdx = 0
        val constraints = if (wrapWidthPx > 0) Constraints(maxWidth = wrapWidthPx) else Constraints()
        val softWrap = wrapWidthPx > 0
        val maxLines = if (softWrap) Int.MAX_VALUE else 1
        val wordStyle = SpanStyle(background = inlineWordBg)

        for (line in lo..hi) {
            val existing = cache.get(line)

            if (existing != null) {
                existing.lastFrame = frame
                continue
            }

            val lineText = texts.getOrNull(line - lo) ?: continue
            val lineLength = lineText.length

            while (spanIdx + 3 < spans.size && spans[spanIdx] < line) {
                spanIdx += 4
            }

            val inlineSpans = inlineMap.get(line)
            val hasSyntax = spanIdx + 3 < spans.size && spans[spanIdx] == line

            val annotated = if (hasSyntax || !inlineSpans.isNullOrEmpty()) {
                val builder = AnnotatedString.Builder(lineText)

                if (hasSyntax) {
                    while (spanIdx + 3 < spans.size && spans[spanIdx] == line) {
                        val start = spans[spanIdx + 1].coerceIn(0, lineLength)
                        val end = spans[spanIdx + 2].coerceIn(start, lineLength)

                        val styleId = spans[spanIdx + 3]
                        if (start < end && styleId in styleTable.indices) {
                            styleTable[styleId]?.let { builder.addStyle(it, start, end) }
                        }
                        spanIdx += 4
                    }
                }

                if (!inlineSpans.isNullOrEmpty()) {
                    for ((val startColumn, val endColumn) in inlineSpans) {
                        val start = startColumn.coerceIn(0, lineLength)
                        val end = endColumn.coerceIn(start, lineLength)

                        if (start < end) builder.addStyle(wordStyle, start, end)
                    }
                }
                builder.toAnnotatedString()
            } else {
                AnnotatedString(lineText)
            }

            val layout = measurer.measure(
                text = annotated,
                style = textStyle,
                overflow = TextOverflow.Clip,
                softWrap = softWrap,
                maxLines = maxLines,
                constraints = constraints,
                skipCache = true,
            )

            val w = layout.size.width.toFloat()
            val h = layout.size.height.toFloat()

            if (!softWrap && w > maxContentWidth) maxContentWidth = w

            cache.put(line, CachedDiffText(layout, w, h, lastFrame = frame))
        }
    }

    companion object {
        private const val SYNC_DIFF_LIMIT = 64 * 1024
        private const val DIFF_DEBOUNCE_MS = 120L
        private const val MAX_CACHED_LINES = 600
    }
}
