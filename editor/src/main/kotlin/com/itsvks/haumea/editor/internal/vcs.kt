package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.vcs.ChangeHunk
import com.itsvks.haumea.editor.vcs.ChangeKind
import com.itsvks.haumea.editor.vcs.DiffProvider
import com.itsvks.haumea.editor.vcs.VcsPopoverState
import com.itsvks.haumea.event.ChangeHunkReverted
import com.itsvks.haumea.event.ChangeHunkStaged
import com.itsvks.haumea.text.Buffer
import com.itsvks.haumea.text.BufferSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds

/**
 * Default [DiffProvider] that compares the editor buffer against an immutable snapshot of
 * [baselineText].
 */
class BaselineVcsDiffProvider(
    baselineText: String,
    private val ignoreWhitespace: Boolean = false,
) : DiffProvider {

    private val lock = Any()
    private var baselineBuffer = Buffer(baselineText, parseNow = false)
    private var closed = false

    override suspend fun computeDiff(documentText: String): List<ChangeHunk> {
        val doc = Buffer(documentText, parseNow = false)
        val docSnap = doc.snapshot()
        return try {
            computeDiffFromSnapshot(docSnap)
        } finally {
            docSnap.free()
            doc.close()
        }
    }

    internal fun computeDiffFromSnapshot(docSnapshot: BufferSnapshot): List<ChangeHunk> {
        val baseSnap = synchronized(lock) {
            if (closed || !baselineBuffer.isValid) BufferSnapshot.Invalid else baselineBuffer.snapshot()
        }
        if (!baseSnap.isValid || !docSnapshot.isValid) return emptyList()
        return try {
            val flat = baseSnap.diffTo(
                modified = docSnapshot,
                ignoreWhitespace = ignoreWhitespace,
                includeInline = false,
            )
            synchronized(lock) {
                val baseLines = if (closed || !baselineBuffer.isValid) null else baselineBuffer
                unpackVcsHunks(flat) { oldStart, oldEnd ->
                    if (baseLines == null) {
                        ""
                    } else {
                        val total = baseLines.lineCount
                        val s = oldStart.coerceIn(0, total)
                        val e = oldEnd.coerceIn(s, total)
                        if (e <= s) "" else baseLines.lines(s, e).joinToString("\n") { it.removeSuffix("\r") }
                    }
                }
            }
        } finally {
            baseSnap.free()
        }
    }

    override fun close() {
        val bufToFree = synchronized(lock) {
            if (closed) Buffer.Closed else {
                closed = true
                val b = baselineBuffer
                baselineBuffer = Buffer.Closed
                b
            }
        }
        bufToFree.close()
    }

    companion object {
        internal fun unpackVcsHunks(flat: IntArray, baselineLines: List<String>): List<ChangeHunk> =
            unpackVcsHunks(flat) { oldStart, oldEnd ->
                val safeStart = oldStart.coerceIn(0, baselineLines.size)
                val safeEnd = oldEnd.coerceIn(safeStart, baselineLines.size)
                baselineLines.subList(safeStart, safeEnd).joinToString("\n")
            }

        internal fun unpackVcsHunks(
            flat: IntArray,
            readOriginal: (oldStart: Int, oldEnd: Int) -> String,
        ): List<ChangeHunk> {
            if (flat.size < 2) return emptyList()
            val opCount = flat[0].coerceAtLeast(0)
            val opsStart = 2
            if (flat.size < opsStart + opCount * 5) return emptyList()

            val out = ArrayList<ChangeHunk>()
            for (i in 0 until opCount) {
                val base = opsStart + i * 5
                val kind = when (flat[base]) {
                    1 -> ChangeKind.Deleted
                    2 -> ChangeKind.Added
                    3 -> ChangeKind.Modified
                    else -> continue
                }
                val oldStart = flat[base + 1]
                val oldEnd = flat[base + 2]
                val newStart = flat[base + 3]
                val newEnd = flat[base + 4]
                val origText = if (kind == ChangeKind.Added || oldEnd <= oldStart) {
                    ""
                } else {
                    readOriginal(oldStart, oldEnd)
                }
                out.add(
                    ChangeHunk(
                        kind = kind,
                        startLine = newStart,
                        endLine = newEnd,
                        baselineStartLine = oldStart,
                        baselineEndLine = oldEnd,
                        originalText = origText,
                    ),
                )
            }
            return out
        }
    }
}

internal data class VcsRevertEdit(
    val startOffset: Int,
    val endOffset: Int,
    val replacement: String,
    val cursorAfter: Int,
)

/**
 * Computes the exact document replacement to revert this hunk back to its baseline text.
 */
internal fun ChangeHunk.computeRevertEdit(
    lineCount: Int,
    docLength: Int,
    lineStart: (Int) -> Int,
    endsWithNewline: Boolean,
    lineSeparator: String,
): VcsRevertEdit {
    val orig = if (lineSeparator == "\n") originalText else originalText.replace("\n", lineSeparator)
    return when (kind) {
        ChangeKind.Added -> {
            val s = startLine.coerceIn(0, max(0, lineCount - 1))
            val e = endLine.coerceIn(s, lineCount)
            if (e < lineCount) {
                val from = lineStart(s)
                val to = lineStart(e)
                VcsRevertEdit(from, to, "", from)
            } else if (s > 0) {
                // removing trailing added lines at EOF: also strip the preceding newline separator
                val lineStartS = lineStart(s)
                val from = (lineStartS - lineSeparator.length).coerceAtLeast(0)
                VcsRevertEdit(from, docLength, "", from)
            } else {
                VcsRevertEdit(0, docLength, "", 0)
            }
        }

        ChangeKind.Modified -> {
            val s = startLine.coerceIn(0, max(0, lineCount - 1))
            val e = endLine.coerceIn(s, lineCount)
            if (e < lineCount) {
                val from = lineStart(s)
                val to = lineStart(e)
                val rep = if (orig.isEmpty()) "" else orig + lineSeparator
                VcsRevertEdit(from, to, rep, from)
            } else {
                val from = lineStart(s)
                VcsRevertEdit(from, docLength, orig, from)
            }
        }

        ChangeKind.Deleted -> {
            if (startLine < lineCount) {
                val at = lineStart(startLine.coerceAtLeast(0))
                val rep = if (orig.isEmpty()) "" else orig + lineSeparator
                VcsRevertEdit(at, at, rep, at)
            } else {
                val rep = when {
                    docLength == 0 || endsWithNewline -> orig
                    else -> lineSeparator + orig
                }
                VcsRevertEdit(docLength, docLength, rep, docLength)
            }
        }
    }
}

internal fun EditorState.setVcsBaselineTextImpl(
    baselineText: String?,
    ignoreWhitespace: Boolean,
    sync: Boolean,
) {
    if (baselineText == null) {
        clearVcsDiffImpl()
        return
    }
    setVcsDiffProviderImpl(BaselineVcsDiffProvider(baselineText, ignoreWhitespace), sync = sync)
}

internal fun EditorState.setVcsDiffProviderImpl(
    provider: DiffProvider?,
    sync: Boolean,
) {
    vcsDiffJob?.cancel()
    vcsDiffJob = null
    val oldProvider = vcsDiffProvider
    vcsDiffProvider = provider
    if (oldProvider != null && oldProvider !== provider) {
        oldProvider.close()
    }
    dismissVcsPopoverImpl()
    if (provider == null) {
        applyVcsHunks(emptyList())
        return
    }
    refreshVcsDiffImpl(sync = sync)
}

internal fun EditorState.clearVcsDiffImpl() {
    vcsDiffJob?.cancel()
    vcsDiffJob = null
    vcsDiffRequestId++
    vcsDiffProvider?.close()
    vcsDiffProvider = null
    dismissVcsPopoverImpl()
    collapseAllVcsHunksInlineImpl()
    applyVcsHunks(emptyList())
}

internal fun EditorState.scheduleVcsDiff(debounceMs: Long = EditorState.VCS_DIFF_DEBOUNCE_MS) {
    if (closed || vcsDiffProvider == null) return
    refreshVcsDiffImpl(sync = false, debounceMs = debounceMs)
}

internal fun EditorState.refreshVcsDiffImpl(sync: Boolean = false, debounceMs: Long = 0L) {
    val provider = vcsDiffProvider ?: return
    if (closed) return
    vcsDiffJob?.cancel()
    val reqId = ++vcsDiffRequestId

    if (sync && provider is BaselineVcsDiffProvider) {
        val docSnap = buffer.snapshot()
        val next = try {
            provider.computeDiffFromSnapshot(docSnap)
        } finally {
            docSnap.free()
        }
        applyVcsHunks(next)
        return
    }

    if (provider is BaselineVcsDiffProvider) {
        val docSnap = buffer.snapshot()
        vcsDiffJob = scope.launch {
            try {
                if (debounceMs > 0L) delay(debounceMs.milliseconds)
                val next = withContext(Dispatchers.Default) {
                    provider.computeDiffFromSnapshot(docSnap)
                }
                if (isActive && !closed && reqId == vcsDiffRequestId && vcsDiffProvider === provider) {
                    applyVcsHunks(next)
                }
            } finally {
                docSnap.free()
            }
        }
    } else {
        val docText = text
        vcsDiffJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs.milliseconds)
            val next = withContext(Dispatchers.Default) {
                provider.computeDiff(docText)
            }
            if (isActive && !closed && reqId == vcsDiffRequestId && vcsDiffProvider === provider) {
                applyVcsHunks(next)
            }
        }
    }
}

internal fun EditorState.applyVcsHunks(hunks: List<ChangeHunk>) {
    vcsHunksByLine.clear()
    val maxLine = max(0, lineCount - 1)
    for (h in hunks) {
        if (h.kind == ChangeKind.Deleted) {
            val anchor = h.startLine.coerceIn(0, maxLine)
            if (vcsHunksByLine.get(anchor) == null) vcsHunksByLine.put(anchor, h)
        } else {
            val s = h.startLine.coerceIn(0, maxLine)
            val e = h.endLine.coerceIn(s + 1, maxLine + 1)
            for (ln in s until e) {
                vcsHunksByLine.put(ln, h)
            }
        }
    }
    vcsHunks = hunks
    val active = activeVcsPopover
    if (active != null && hunks.none { it == active.hunk }) {
        activeVcsPopover = null
    }
    if (expandedVcsHunks.isNotEmpty()) {
        val surviving = expandedVcsHunks.filterTo(HashSet()) { it in hunks }
        expandedVcsHunks = surviving
        rebuildExpandedVcsAnchors()
        resetVisualIndex(lineCount)
    }
    refreshGutterFlags()
    version++
}

private const val MAX_INLINE_VCS_PREVIEW_LINES = 64

internal fun EditorState.rebuildExpandedVcsAnchors() {
    expandedVcsHunkByAnchor.clear()
    expandedVcsLinesByAnchor.clear()
    if (expandedVcsHunks.isEmpty()) return
    val maxLine = max(0, lineCount - 1)
    for (h in expandedVcsHunks) {
        val anchor = h.startLine.coerceIn(0, maxLine)
        if (expandedVcsHunkByAnchor.get(anchor) != null) continue
        val rawLines = if (h.originalText.isEmpty()) {
            arrayListOf()
        } else {
            h.originalText.split('\n')
        }
        val preview = if (rawLines.size > MAX_INLINE_VCS_PREVIEW_LINES) {
            ArrayList<String>(MAX_INLINE_VCS_PREVIEW_LINES + 1).apply {
                addAll(rawLines.subList(0, MAX_INLINE_VCS_PREVIEW_LINES))
                add("... +${rawLines.size - MAX_INLINE_VCS_PREVIEW_LINES} more lines")
            }
        } else {
            rawLines as ArrayList
        }
        expandedVcsHunkByAnchor.put(anchor, h)
        expandedVcsLinesByAnchor.put(anchor, preview)
    }
}

internal fun EditorState.expandVcsHunkInlineImpl(hunk: ChangeHunk): Boolean {
    if (expandedVcsHunks.contains(hunk)) return false
    expandedVcsHunks = expandedVcsHunks + hunk
    rebuildExpandedVcsAnchors()
    resetVisualIndex(lineCount)
    version++
    return true
}

internal fun EditorState.collapseVcsHunkInlineImpl(hunk: ChangeHunk): Boolean {
    if (!expandedVcsHunks.contains(hunk)) return false
    expandedVcsHunks = expandedVcsHunks - hunk
    rebuildExpandedVcsAnchors()
    resetVisualIndex(lineCount)
    version++
    return true
}

internal fun EditorState.toggleVcsHunkInlineImpl(hunk: ChangeHunk): Boolean =
    if (expandedVcsHunks.contains(hunk)) {
        collapseVcsHunkInlineImpl(hunk)
        false
    } else {
        expandVcsHunkInlineImpl(hunk)
        true
    }

internal fun EditorState.collapseAllVcsHunksInlineImpl() {
    if (expandedVcsHunks.isEmpty()) return
    expandedVcsHunks = emptySet()
    expandedVcsHunkByAnchor.clear()
    expandedVcsLinesByAnchor.clear()
    resetVisualIndex(lineCount)
    version++
}

internal fun EditorState.vcsHunkOnLineImpl(line: Int): ChangeHunk? = vcsHunksByLine.get(line)

internal fun EditorState.showVcsPopoverImpl(hunk: ChangeHunk, anchorLine: Int) {
    dismissPopupsImpl()
    activeVcsPopover = VcsPopoverState(
        hunk = hunk,
        anchorLine = anchorLine.coerceIn(0, max(0, lineCount - 1)),
    )
}

internal fun EditorState.dismissVcsPopoverImpl() {
    if (activeVcsPopover != null) activeVcsPopover = null
}

internal fun EditorState.revertVcsHunkImpl(hunk: ChangeHunk): Boolean {
    if (readOnly) return false

    val sep = lineEnding.separator
    val endsWithNl = length > 0 && buffer.substring((length - 1).coerceAtLeast(0), length) == "\n"
    (val startOffset, val endOffset, val replacement, val cursorAfter) = hunk.computeRevertEdit(
        lineCount = lineCount,
        docLength = length,
        lineStart = { ln -> buffer.lineStart(ln) },
        endsWithNewline = endsWithNl,
        lineSeparator = sep,
    )
    dismissVcsPopoverImpl()
    collapseVcsHunkInlineImpl(hunk)
    replace(startOffset, endOffset, replacement, cursorAfter = cursorAfter)
    emitEvent { ChangeHunkReverted(hunk) }
    return true
}

internal fun EditorState.stageVcsHunkImpl(hunk: ChangeHunk): Boolean {
    val provider = vcsDiffProvider ?: return false
    if (!provider.supportsStaging) return false

    val staged = provider.stageHunk(hunk)
    if (staged) {
        dismissVcsPopoverImpl()
        emitEvent { ChangeHunkStaged(hunk) }
        refreshVcsDiffImpl(sync = false)
    }
    return staged
}

internal fun EditorState.nextVcsChangeImpl(): ChangeHunk? {
    if (vcsHunks.isEmpty()) return null
    val target = vcsHunks.firstOrNull { it.startLine > cursorLine } ?: vcsHunks.first()
    val anchor = target.startLine.coerceIn(0, max(0, lineCount - 1))
    scrollToLine(anchor)
    moveCursorTo(buffer.lineStart(anchor))
    return target
}

internal fun EditorState.previousVcsChangeImpl(): ChangeHunk? {
    if (vcsHunks.isEmpty()) return null
    val target = vcsHunks.lastOrNull { it.startLine < cursorLine } ?: vcsHunks.last()
    val anchor = target.startLine.coerceIn(0, max(0, lineCount - 1))
    scrollToLine(anchor)
    moveCursorTo(buffer.lineStart(anchor))
    return target
}
