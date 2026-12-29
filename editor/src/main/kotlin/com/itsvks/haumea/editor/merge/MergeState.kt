@file:OptIn(DirectMergeStateAccess::class)

package com.itsvks.haumea.editor.merge

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Holds the three input versions, conflict resolutions, and editing actions for [MergeEditor].
 *
 * Call [close] when you are finished with this state so its documents and background work are
 * cleaned up.
 *
 * @param baseText Text of the common ancestor version.
 * @param oursText Text of the local version.
 * @param theirsText Text of the incoming version.
 * @param language Language used for syntax highlighting across all panes.
 * @param settings Shared editor display and editing settings.
 * @param layoutMode Initial layout mode for the merge view.
 * @param ignoreWhitespace Whether whitespace-only differences are ignored during merging.
 * @param diff3Markers Whether unresolved conflicts include the common base section.
 * @param oursTitle Heading shown for the local version pane.
 * @param baseTitle Heading shown for the common ancestor pane.
 * @param theirsTitle Heading shown for the incoming version pane.
 * @param resultTitle Heading shown for the merged result pane.
 */
@Stable
class MergeState(
    baseText: String,
    oursText: String,
    theirsText: String,
    language: Language = Language.PlainText,
    settings: EditorSettings = EditorSettings(),
    layoutMode: MergeLayoutMode = MergeLayoutMode.Auto,
    ignoreWhitespace: Boolean = false,
    diff3Markers: Boolean = true,
    val oursTitle: String = "Ours (HEAD)",
    val baseTitle: String = "Base (Common)",
    val theirsTitle: String = "Theirs (Incoming)",
    val resultTitle: String = "Merged Result",
) : AutoCloseable {

    private val ignoreWhitespaceState = mutableStateOf(ignoreWhitespace)
    private val diff3MarkersState = mutableStateOf(diff3Markers)

    /**
     * Layout mode controlling whether source panes appear side by side, in tabs, or hidden.
     */
    var layoutMode: MergeLayoutMode by mutableStateOf(layoutMode)

    /**
     * Whether differences consisting only of whitespace changes are ignored when merging.
     */
    var ignoreWhitespace: Boolean
        get() = ignoreWhitespaceState.value
        set(value) {
            if (ignoreWhitespaceState.value == value) return
            ignoreWhitespaceState.value = value
            refreshMerge(sync = (base.length + ours.length + theirs.length) <= SYNC_MERGE_LIMIT)
        }

    /**
     * Whether unresolved conflicts include the common base section between ours and theirs.
     */
    var diff3Markers: Boolean
        get() = diff3MarkersState.value
        set(value) {
            if (diff3MarkersState.value == value) return
            diff3MarkersState.value = value
            rebuildResultText()
        }

    /**
     * Latest comparison result across the base, ours, and theirs documents.
     */
    var mergeResult: MergeResult by mutableStateOf(MergeResult.Empty)
        internal set

    /**
     * Chosen resolution for each conflict, keyed by 0-based conflict index.
     */
    var resolutions: Map<Int, ConflictResolution> by mutableStateOf(emptyMap())
        internal set

    /**
     * 0-based index of the currently focused conflict.
     */
    var activeConflictIndex: Int by mutableIntStateOf(0)
        internal set

    /**
     * Whether a merge update is currently in progress.
     */
    var isMerging: Boolean by mutableStateOf(false)
        internal set

    /**
     * Whether the merged result contains manual edits that could be replaced by a bulk action.
     */
    var hasManualEdits: Boolean by mutableStateOf(false)
        internal set

    /**
     * Whether there is a conflict resolution change available to undo.
     */
    var canUndo: Boolean by mutableStateOf(false)
        private set

    /**
     * Whether there is a previously undone conflict resolution change available to redo.
     */
    var canRedo: Boolean by mutableStateOf(false)
        private set

    /**
     * Number of conflicts that still need a resolution.
     */
    val unresolvedCount: Int
        get() = mergeResult.conflicts.indices.count {
            (resolutions[it] ?: ConflictResolution.Unresolved) == ConflictResolution.Unresolved
        }

    /**
     * Whether every conflict has been resolved.
     */
    val isFullyResolved: Boolean
        get() = unresolvedCount == 0

    internal var pendingOverwriteAction: MergePendingAction? by mutableStateOf(null)

    /**
     * Read-only common ancestor document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [MergeState] so merge results and highlights
     * stay in sync.
     */
    @DirectMergeStateAccess
    val base = EditorState(
        initialText = baseText,
        language = language,
        settings = settings,
        readOnly = true,
    )

    /**
     * Read-only local version document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [MergeState] so merge results and highlights
     * stay in sync.
     */
    @DirectMergeStateAccess
    val ours = EditorState(
        initialText = oursText,
        language = language,
        settings = settings,
        readOnly = true,
    )

    /**
     * Read-only incoming version document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [MergeState] so merge results and highlights
     * stay in sync.
     */
    @DirectMergeStateAccess
    val theirs = EditorState(
        initialText = theirsText,
        language = language,
        settings = settings,
        readOnly = true,
    )

    /**
     * Editable merged result document managed by this state.
     *
     * Avoid modifying it directly. Prefer the APIs on [MergeState] so conflict resolutions and
     * highlights stay in sync.
     */
    @DirectMergeStateAccess
    val resultEditor = EditorState(
        initialText = "",
        language = language,
        settings = settings,
        readOnly = false,
    )

    private val undoResolutions = ArrayDeque<Map<Int, ConflictResolution>>()
    private val redoResolutions = ArrayDeque<Map<Int, ConflictResolution>>()

    private var conflictStartLines = IntArray(0)
    private var conflictEndLines = IntArray(0)
    private var lastHunkStartLines = IntArray(0)
    private var lastHunkEndLines = IntArray(0)
    private var lastColors: EditorColors = EditorColors.dark()
    private var rebuildingResult = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mergeJob: Job? = null
    private var requestId = 0
    private var closed = false

    private val resultChangeListener = EventListener { event ->
        if (event is TextChanged && !rebuildingResult && !closed) {
            hasManualEdits = true
            val editLine = resultEditor.buffer.lineOf(event.start)

            for (idx in mergeResult.conflicts.indices) {
                val startLine = conflictStartLines.getOrNull(idx) ?: continue
                val endLine = conflictEndLines.getOrNull(idx) ?: continue

                if (editLine in startLine..maxOf(startLine, endLine - 1)) {
                    val previous = resolutions[idx] ?: ConflictResolution.Unresolved

                    if (previous != ConflictResolution.Custom) {
                        resolutions = resolutions + (idx to ConflictResolution.Custom)
                    }

                    syncResultGutterMarkers()
                    syncLineBackgroundTints()
                    break
                }
            }
        }
    }

    init {
        resultEditor.addEventListener(resultChangeListener)
        refreshMerge(sync = (base.length + ours.length + theirs.length) <= SYNC_MERGE_LIMIT)
    }

    /**
     * Applies new editor [settings] to all three input panes and the merged result editor.
     */
    fun updateSettings(settings: EditorSettings) {
        base.updateSettings(settings)
        ours.updateSettings(settings)
        theirs.updateSettings(settings)
        resultEditor.updateSettings(settings)
    }

    /**
     * Recomputes the merge from the current base, ours, and theirs documents.
     *
     * @param sync Whether to finish the update before returning.
     */
    fun refreshMerge(sync: Boolean = false) {
        if (closed) return

        if (sync) {
            mergeJob?.cancel()
            mergeJob = null
            requestId++
            val baseSnapshot = base.buffer.snapshot()
            val oursSnapshot = ours.buffer.snapshot()
            val theirsSnapshot = theirs.buffer.snapshot()

            val flat = try {
                baseSnapshot.mergeWith(oursSnapshot, theirsSnapshot, ignoreWhitespace)
            } finally {
                baseSnapshot.free()
                oursSnapshot.free()
                theirsSnapshot.free()
            }
            applyMergeResult(unpackMergeResult(flat))
        } else {
            mergeJob?.cancel()
            val currentRequestId = ++requestId
            val baseSnapshot = base.buffer.snapshot()
            val oursSnapshot = ours.buffer.snapshot()
            val theirsSnapshot = theirs.buffer.snapshot()
            val shouldIgnoreWhitespace = ignoreWhitespace

            isMerging = true
            mergeJob = scope.launch {
                try {
                    val unpacked = withContext(Dispatchers.Default) {
                        unpackMergeResult(baseSnapshot.mergeWith(oursSnapshot, theirsSnapshot, shouldIgnoreWhitespace))
                    }
                    if (isActive && !closed && currentRequestId == requestId) {
                        applyMergeResult(unpacked)
                    }
                } finally {
                    baseSnapshot.free()
                    oursSnapshot.free()
                    theirsSnapshot.free()
                }
            }
        }
    }

    /**
     * Applies [resolution] to the conflict at [conflictIndex] and updates the merged result.
     *
     * @return `true` if the conflict resolution changed.
     */
    fun resolveConflict(conflictIndex: Int, resolution: ConflictResolution): Boolean {
        if (conflictIndex !in mergeResult.conflicts.indices) return false
        val previousResolutions = resolutions

        if ((previousResolutions[conflictIndex] ?: ConflictResolution.Unresolved) == resolution) return false

        undoResolutions.addLast(previousResolutions)
        redoResolutions.clear()

        resolutions = previousResolutions + (conflictIndex to resolution)
        activeConflictIndex = conflictIndex
        hasManualEdits = false
        pendingOverwriteAction = null

        syncHistoryFlags()
        rebuildResultText(jumpToConflict = conflictIndex)
        return true
    }

    /**
     * Resolves the conflict at [conflictIndex] by keeping the local version.
     *
     * @return `true` if the conflict resolution changed.
     */
    fun acceptOurs(conflictIndex: Int = activeConflictIndex): Boolean =
        resolveConflict(conflictIndex, ConflictResolution.AcceptOurs)

    /**
     * Resolves the conflict at [conflictIndex] by keeping the incoming version.
     *
     * @return `true` if the conflict resolution changed.
     */
    fun acceptTheirs(conflictIndex: Int = activeConflictIndex): Boolean =
        resolveConflict(conflictIndex, ConflictResolution.AcceptTheirs)

    /**
     * Resolves the conflict at [conflictIndex] by keeping both versions.
     *
     * @param oursFirst When `true`, places the local version before the incoming version.
     * @return `true` if the conflict resolution changed.
     */
    fun acceptBoth(conflictIndex: Int = activeConflictIndex, oursFirst: Boolean = true): Boolean =
        resolveConflict(
            conflictIndex = conflictIndex,
            resolution = if (oursFirst) ConflictResolution.AcceptBothOursFirst else ConflictResolution.AcceptBothTheirsFirst,
        )

    /**
     * Resolves the conflict at [conflictIndex] by keeping the common ancestor version.
     *
     * @return `true` if the conflict resolution changed.
     */
    fun acceptBase(conflictIndex: Int = activeConflictIndex): Boolean =
        resolveConflict(conflictIndex, ConflictResolution.AcceptBase)

    /**
     * Resolves every conflict by keeping the local version.
     *
     * @return `true` if there were conflicts to resolve.
     */
    fun acceptAllOurs(): Boolean {
        if (mergeResult.conflicts.isEmpty()) return false

        undoResolutions.addLast(resolutions)
        redoResolutions.clear()

        resolutions = mergeResult.conflicts.indices.associateWith { ConflictResolution.AcceptOurs }
        hasManualEdits = false
        pendingOverwriteAction = null
        syncHistoryFlags()
        rebuildResultText()
        return true
    }

    /**
     * Resolves every conflict by keeping the incoming version.
     *
     * @return `true` if there were conflicts to resolve.
     */
    fun acceptAllTheirs(): Boolean {
        if (mergeResult.conflicts.isEmpty()) return false

        undoResolutions.addLast(resolutions)
        redoResolutions.clear()
        resolutions = mergeResult.conflicts.indices.associateWith { ConflictResolution.AcceptTheirs }
        hasManualEdits = false
        pendingOverwriteAction = null
        syncHistoryFlags()
        rebuildResultText()
        return true
    }

    /**
     * Undoes the most recent conflict resolution change.
     *
     * @return `true` if a change was undone.
     */
    fun undo(): Boolean {
        if (undoResolutions.isEmpty()) return false

        redoResolutions.addLast(resolutions)
        resolutions = undoResolutions.removeLast()
        hasManualEdits = false
        pendingOverwriteAction = null
        syncHistoryFlags()
        rebuildResultText(jumpToConflict = activeConflictIndex)
        return true
    }

    /**
     * Redoes the most recently undone conflict resolution change.
     *
     * @return `true` if a change was redone.
     */
    fun redo(): Boolean {
        if (redoResolutions.isEmpty()) return false

        undoResolutions.addLast(resolutions)
        resolutions = redoResolutions.removeLast()
        hasManualEdits = false
        pendingOverwriteAction = null
        syncHistoryFlags()
        rebuildResultText(jumpToConflict = activeConflictIndex)
        return true
    }

    /**
     * Moves focus to the next conflict across all panes, wrapping around after the last one.
     */
    fun nextConflict() {
        if (mergeResult.conflicts.isEmpty()) return

        activeConflictIndex = (activeConflictIndex + 1) % mergeResult.conflicts.size
        jumpToConflict(activeConflictIndex)
    }

    /**
     * Moves focus to the previous conflict across all panes, wrapping around before the first one.
     */
    fun previousConflict() {
        if (mergeResult.conflicts.isEmpty()) return

        activeConflictIndex = (activeConflictIndex - 1 + mergeResult.conflicts.size) % mergeResult.conflicts.size
        jumpToConflict(activeConflictIndex)
    }

    /**
     * Returns the current merged text, including any manual edits.
     */
    fun buildFinalMergedText(): String = resultEditor.text

    /**
     * Cancels pending work and releases resources owned by all panes.
     */
    override fun close() {
        if (closed) return
        closed = true
        resultEditor.removeEventListener(resultChangeListener)
        mergeJob?.cancel()
        scope.cancel()
        base.close()
        ours.close()
        theirs.close()
        resultEditor.close()
    }

    internal fun applyThemeTints(colors: EditorColors) {
        lastColors = colors
        syncSourceGutterMarkers(mergeResult)
        syncResultGutterMarkers()
        syncLineBackgroundTints()
    }

    internal fun requestResolution(conflictIndex: Int, resolution: ConflictResolution) {
        if (hasManualEdits) {
            pendingOverwriteAction = MergePendingAction.ResolveConflict(conflictIndex, resolution)
        } else {
            resolveConflict(conflictIndex, resolution)
        }
    }

    internal fun requestAcceptAllOurs() {
        if (hasManualEdits) {
            pendingOverwriteAction = MergePendingAction.AcceptAllOurs
        } else {
            acceptAllOurs()
        }
    }

    internal fun requestAcceptAllTheirs() {
        if (hasManualEdits) {
            pendingOverwriteAction = MergePendingAction.AcceptAllTheirs
        } else {
            acceptAllTheirs()
        }
    }

    internal fun requestToggleDiff3Markers() {
        if (hasManualEdits) {
            pendingOverwriteAction = MergePendingAction.ToggleDiff3Markers
        } else {
            diff3Markers = !diff3Markers
        }
    }

    internal fun requestToggleIgnoreWhitespace() {
        if (hasManualEdits) {
            pendingOverwriteAction = MergePendingAction.ToggleIgnoreWhitespace
        } else {
            ignoreWhitespace = !ignoreWhitespace
        }
    }

    internal fun confirmPendingAction() {
        val action = pendingOverwriteAction ?: return
        pendingOverwriteAction = null
        hasManualEdits = false

        when (action) {
            is MergePendingAction.ResolveConflict -> resolveConflict(action.conflictIndex, action.resolution)
            MergePendingAction.AcceptAllOurs -> acceptAllOurs()
            MergePendingAction.AcceptAllTheirs -> acceptAllTheirs()
            MergePendingAction.ToggleDiff3Markers -> diff3Markers = !diff3Markers
            MergePendingAction.ToggleIgnoreWhitespace -> ignoreWhitespace = !ignoreWhitespace
        }
    }

    internal fun cancelPendingAction() {
        pendingOverwriteAction = null
    }

    private fun applyMergeResult(next: MergeResult) {
        isMerging = false
        mergeResult = next
        resolutions = emptyMap()
        undoResolutions.clear()
        redoResolutions.clear()
        syncHistoryFlags()
        activeConflictIndex =
            if (next.conflicts.isEmpty()) 0 else activeConflictIndex.coerceIn(0, next.conflicts.lastIndex)
        syncSourceGutterMarkers(next)
        rebuildResultText()
    }

    private fun syncHistoryFlags() {
        canUndo = undoResolutions.isNotEmpty()
        canRedo = redoResolutions.isNotEmpty()
    }

    private fun jumpToConflict(index: Int) {
        (val baseStart, val oursStart, val theirsStart) = mergeResult.conflicts.getOrNull(index) ?: return

        ours.goToPosition(oursStart.coerceIn(0, (ours.lineCount - 1).coerceAtLeast(0)), 0)
        base.goToPosition(baseStart.coerceIn(0, (base.lineCount - 1).coerceAtLeast(0)), 0)
        theirs.goToPosition(theirsStart.coerceIn(0, (theirs.lineCount - 1).coerceAtLeast(0)), 0)

        val resultLine = conflictStartLines.getOrNull(index) ?: return
        resultEditor.goToPosition(resultLine.coerceIn(0, (resultEditor.lineCount - 1).coerceAtLeast(0)), 0)
    }

    private fun rebuildResultText(jumpToConflict: Int? = null) {
        val baseLines = if (base.length == 0) emptyList() else base.buffer.lines(0, base.lineCount)
        val oursLines = if (ours.length == 0) emptyList() else ours.buffer.lines(0, ours.lineCount)
        val theirsLines = if (theirs.length == 0) emptyList() else theirs.buffer.lines(0, theirs.lineCount)

        val assembled = assembleMergedText(
            baseLines = baseLines,
            oursLines = oursLines,
            theirsLines = theirsLines,
            result = mergeResult,
            resolutions = resolutions,
            includeMarkers = true,
            diff3Style = diff3Markers,
            oursLabel = oursTitle,
            theirsLabel = theirsTitle,
            baseLabel = baseTitle,
        )

        conflictStartLines = assembled.conflictStartLines
        conflictEndLines = assembled.conflictEndLines
        lastHunkStartLines = assembled.hunkStartLines
        lastHunkEndLines = assembled.hunkEndLines

        resultEditor.history.lastEditAt = 0L
        rebuildingResult = true
        try {
            resultEditor.replace(0, resultEditor.length, assembled.text, cursorAfter = 0)
        } finally {
            rebuildingResult = false
        }
        syncResultGutterMarkers()
        syncLineBackgroundTints()
        if (jumpToConflict != null) {
            jumpToConflict(jumpToConflict)
        }
    }

    private fun isConflictMarkerLine(text: String): Boolean =
        text.startsWith("<<<<<<<") ||
                text.startsWith("|||||||") ||
                text.startsWith("=======") ||
                text.startsWith(">>>>>>>")

    private fun conflictStillHasMarkers(startLine: Int, endLine: Int): Boolean {
        val safeEnd = endLine.coerceAtMost(resultEditor.lineCount)
        if (safeEnd <= startLine) return false
        return resultEditor.buffer.lines(startLine, safeEnd).any { isConflictMarkerLine(it) }
    }

    private fun syncLineBackgroundTints() {
        (
            val addedTint = diffAddedBg,
            val modifiedTint = diffModifiedBg,
            val conflictTint = mergeConflictBg,
            val conflictMarkerTint = mergeConflictMarkerBg,
            val resolvedTint = mergeResolvedBg
        ) = lastColors

        val oursBackgrounds = HashMap<Int, Color>()
        val baseBackgrounds = HashMap<Int, Color>()
        val theirsBackgrounds = HashMap<Int, Color>()

        for (hunk in mergeResult.hunks) {
            when (hunk.kind) {
                MergeHunkKind.OursOnly -> {
                    val tint = if (hunk.baseCount == 0) addedTint else modifiedTint
                    for (line in hunk.oursStart until hunk.oursEnd) oursBackgrounds[line] = tint
                }

                MergeHunkKind.TheirsOnly -> {
                    val tint = if (hunk.baseCount == 0) addedTint else modifiedTint
                    for (line in hunk.theirsStart until hunk.theirsEnd) theirsBackgrounds[line] = tint
                }

                MergeHunkKind.BothSame -> {
                    val tint = if (hunk.baseCount == 0) addedTint else modifiedTint
                    for (line in hunk.oursStart until hunk.oursEnd) oursBackgrounds[line] = tint
                    for (line in hunk.theirsStart until hunk.theirsEnd) theirsBackgrounds[line] = tint
                }

                MergeHunkKind.Conflict -> {
                    for (line in hunk.oursStart until maxOf(hunk.oursEnd, hunk.oursStart + 1)) {
                        oursBackgrounds[line] = conflictTint
                    }

                    for (line in hunk.baseStart until maxOf(hunk.baseEnd, hunk.baseStart + 1)) {
                        baseBackgrounds[line] = conflictTint
                    }

                    for (line in hunk.theirsStart until maxOf(hunk.theirsEnd, hunk.theirsStart + 1)) {
                        theirsBackgrounds[line] = conflictTint
                    }
                }

                MergeHunkKind.Equal -> Unit
            }
        }
        ours.setLineBackgrounds(oursBackgrounds)
        base.setLineBackgrounds(baseBackgrounds)
        theirs.setLineBackgrounds(theirsBackgrounds)

        val resultBackgrounds = HashMap<Int, Color>()
        for ([index, hunk] in mergeResult.hunks.withIndex()) {
            if (hunk.kind == MergeHunkKind.OursOnly || hunk.kind == MergeHunkKind.TheirsOnly || hunk.kind == MergeHunkKind.BothSame) {
                val startLine = lastHunkStartLines.getOrNull(index) ?: continue
                val endLine = lastHunkEndLines.getOrNull(index) ?: continue

                val tint = if (hunk.baseCount == 0) addedTint else modifiedTint
                for (line in startLine until endLine) resultBackgrounds[line] = tint
            }
        }

        for (conflictIndex in mergeResult.conflicts.indices) {
            val startLine = conflictStartLines.getOrNull(conflictIndex) ?: continue
            val endLine = conflictEndLines.getOrNull(conflictIndex) ?: continue

            val resolution = resolutions[conflictIndex] ?: ConflictResolution.Unresolved
            val stillConflicted = resolution == ConflictResolution.Unresolved ||
                    (resolution == ConflictResolution.Custom && conflictStillHasMarkers(startLine, endLine))

            if (stillConflicted) {
                val safeEnd = endLine.coerceAtMost(resultEditor.lineCount)
                val lines = if (safeEnd > startLine) resultEditor.buffer.lines(startLine, safeEnd) else emptyList()

                for (offset in lines.indices) {
                    val line = startLine + offset
                    resultBackgrounds[line] = if (isConflictMarkerLine(lines[offset])) {
                        conflictMarkerTint
                    } else {
                        conflictTint
                    }
                }
            } else {
                for (line in startLine until maxOf(endLine, startLine + 1)) {
                    resultBackgrounds[line] = resolvedTint
                }
            }
        }
        resultEditor.setLineBackgrounds(resultBackgrounds)
    }

    private fun syncSourceGutterMarkers(result: MergeResult) {
        (
            val diffGutterAdded,
            val diffGutterModified,
            val diffGutterDeletedNeutral,
            val mergeConflictGutter
        ) = lastColors

        val addedIcon = GutterIcon.Added(color = diffGutterAdded)
        val modifiedIcon = GutterIcon.Modified(color = diffGutterModified)
        val conflictIcon = GutterIcon.Modified(color = mergeConflictGutter)
        val deletedIcon = GutterIcon.Deleted(color = diffGutterDeletedNeutral)

        val oursMarkers = ArrayList<GutterMarker>()
        val baseMarkers = ArrayList<GutterMarker>()
        val theirsMarkers = ArrayList<GutterMarker>()

        for (hunk in result.hunks) {
            when (hunk.kind) {
                MergeHunkKind.OursOnly -> {
                    if (hunk.oursCount == 0 && hunk.baseCount > 0) {
                        oursMarkers.add(
                            GutterMarker(
                                line = hunk.oursStart.coerceIn(0, (ours.lineCount - 1).coerceAtLeast(0)),
                                icon = deletedIcon,
                                tag = "merge"
                            )
                        )
                    } else {
                        val icon = if (hunk.baseCount == 0) addedIcon else modifiedIcon
                        for (line in hunk.oursStart until hunk.oursEnd) {
                            oursMarkers.add(
                                GutterMarker(
                                    line = line,
                                    icon = icon,
                                    tag = "merge"
                                )
                            )
                        }
                    }
                }

                MergeHunkKind.TheirsOnly -> {
                    if (hunk.theirsCount == 0 && hunk.baseCount > 0) {
                        theirsMarkers.add(
                            GutterMarker(
                                line = hunk.theirsStart.coerceIn(0, (theirs.lineCount - 1).coerceAtLeast(0)),
                                icon = deletedIcon,
                                tag = "merge"
                            )
                        )
                    } else {
                        val icon = if (hunk.baseCount == 0) addedIcon else modifiedIcon
                        for (line in hunk.theirsStart until hunk.theirsEnd) {
                            theirsMarkers.add(
                                GutterMarker(
                                    line = line,
                                    icon = icon,
                                    tag = "merge"
                                )
                            )
                        }
                    }
                }

                MergeHunkKind.BothSame -> {
                    if (hunk.oursCount == 0 && hunk.baseCount > 0) {
                        oursMarkers.add(
                            GutterMarker(
                                hunk.oursStart.coerceIn(0, (ours.lineCount - 1).coerceAtLeast(0)),
                                deletedIcon,
                                "merge"
                            )
                        )
                    } else {
                        val icon = if (hunk.baseCount == 0) addedIcon else modifiedIcon
                        for (line in hunk.oursStart until hunk.oursEnd) {
                            oursMarkers.add(
                                GutterMarker(
                                    line,
                                    icon,
                                    "merge"
                                )
                            )
                        }
                    }

                    if (hunk.theirsCount == 0 && hunk.baseCount > 0) {
                        theirsMarkers.add(
                            GutterMarker(
                                line = hunk.theirsStart.coerceIn(0, (theirs.lineCount - 1).coerceAtLeast(0)),
                                icon = deletedIcon,
                                tag = "merge"
                            )
                        )
                    } else {
                        val icon = if (hunk.baseCount == 0) addedIcon else modifiedIcon
                        for (line in hunk.theirsStart until hunk.theirsEnd) {
                            theirsMarkers.add(
                                GutterMarker(
                                    line = line,
                                    icon = icon,
                                    tag = "merge"
                                )
                            )
                        }
                    }
                }

                MergeHunkKind.Conflict -> {
                    for (line in hunk.oursStart until maxOf(hunk.oursEnd, hunk.oursStart + 1)) {
                        oursMarkers.add(GutterMarker(line, conflictIcon, "conflict"))
                    }
                    for (line in hunk.baseStart until maxOf(hunk.baseEnd, hunk.baseStart + 1)) {
                        baseMarkers.add(GutterMarker(line, conflictIcon, "conflict"))
                    }
                    for (line in hunk.theirsStart until maxOf(hunk.theirsEnd, hunk.theirsStart + 1)) {
                        theirsMarkers.add(GutterMarker(line, conflictIcon, "conflict"))
                    }
                }

                MergeHunkKind.Equal -> Unit
            }
        }
        ours.setGutterMarkers(oursMarkers)
        base.setGutterMarkers(baseMarkers)
        theirs.setGutterMarkers(theirsMarkers)
    }

    private fun syncResultGutterMarkers() {
        (
            val diffGutterAdded,
            val diffGutterModified,
            val mergeConflictGutter,
            val mergeResolvedGutter
        ) = lastColors

        val addedIcon = GutterIcon.Added(color = diffGutterAdded)
        val modifiedIcon = GutterIcon.Modified(color = diffGutterModified)
        val conflictIcon = GutterIcon.Modified(color = mergeConflictGutter)
        val resolvedIcon = GutterIcon.Modified(color = mergeResolvedGutter)
        val markers = ArrayList<GutterMarker>()

        for ([index, hunk] in mergeResult.hunks.withIndex()) {
            val startLine = lastHunkStartLines.getOrNull(index) ?: continue
            val endLine = lastHunkEndLines.getOrNull(index) ?: continue

            when (hunk.kind) {
                MergeHunkKind.OursOnly, MergeHunkKind.TheirsOnly, MergeHunkKind.BothSame -> {
                    val icon = if (hunk.baseCount == 0) addedIcon else modifiedIcon
                    for (line in startLine until endLine) {
                        markers.add(GutterMarker(line, icon, "merge"))
                    }
                }

                MergeHunkKind.Conflict -> Unit
                MergeHunkKind.Equal -> Unit
            }
        }
        for (conflictIndex in mergeResult.conflicts.indices) {
            val startLine = conflictStartLines.getOrNull(conflictIndex) ?: continue
            val endLine = conflictEndLines.getOrNull(conflictIndex) ?: continue

            val resolution = resolutions[conflictIndex] ?: ConflictResolution.Unresolved
            val stillConflicted = resolution == ConflictResolution.Unresolved ||
                    (resolution == ConflictResolution.Custom && conflictStillHasMarkers(startLine, endLine))

            val icon = if (stillConflicted) conflictIcon else resolvedIcon
            val tag = if (stillConflicted) "conflict" else "resolved"

            for (line in startLine until maxOf(endLine, startLine + 1)) {
                markers.add(GutterMarker(line, icon, tag))
            }
        }
        resultEditor.setGutterMarkers(markers)
    }

    companion object {
        private const val SYNC_MERGE_LIMIT = 64 * 1024

        /**
         * Creates a [MergeState] from text containing Git conflict markers.
         *
         * Returns `null` if [conflictedText] has no complete conflict block.
         */
        fun fromConflictMarkers(
            conflictedText: String,
            language: Language = Language.PlainText,
            settings: EditorSettings = EditorSettings(),
        ): MergeState? {
            (
                val base,
                val ours,
                val theirs,
                val oursLabel,
                val theirsLabel,
                val baseLabel,
                val hasDiff3Base
            ) = parseConflictMarkers(conflictedText) ?: return null

            return MergeState(
                baseText = base,
                oursText = ours,
                theirsText = theirs,
                language = language,
                settings = settings,
                diff3Markers = hasDiff3Base,
                oursTitle = "Ours ($oursLabel)",
                baseTitle = "Base ($baseLabel)",
                theirsTitle = "Theirs ($theirsLabel)",
            )
        }
    }
}
