package com.itsvks.haumea.editor.vcs

import com.itsvks.haumea.editor.EditorState

interface DiffProvider {
    /**
     * Return `true` to expose a "Stage" action in the built-in VCS revert popover.
     */
    val supportsStaging: Boolean get() = false

    /**
     * Computes all current line-level changes between the VCS baseline and [documentText].
     */
    suspend fun computeDiff(documentText: String): List<ChangeHunk>

    /**
     * Optional hook invoked when the user clicks "Stage" for [hunk] inside the popover.
     */
    fun stageHunk(hunk: ChangeHunk): Boolean = false

    /**
     * Optional hook called when detached or when the owning [EditorState] closes.
     */
    fun close() {}
}
