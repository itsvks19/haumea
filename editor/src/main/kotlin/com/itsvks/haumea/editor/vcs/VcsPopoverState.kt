package com.itsvks.haumea.editor.vcs

import androidx.compose.runtime.Immutable

/**
 * UI state for the anchored inline VCS change preview / revert popover.
 */
@Immutable
data class VcsPopoverState(
    val hunk: ChangeHunk,
    val anchorLine: Int,
)
