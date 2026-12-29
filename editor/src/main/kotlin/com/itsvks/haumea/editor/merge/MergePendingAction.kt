package com.itsvks.haumea.editor.merge

/**
 * Action waiting for user confirmation before overwriting manual edits in the merge result.
 */
internal sealed interface MergePendingAction {
    data class ResolveConflict(val conflictIndex: Int, val resolution: ConflictResolution) : MergePendingAction
    data object AcceptAllOurs : MergePendingAction
    data object AcceptAllTheirs : MergePendingAction
    data object ToggleDiff3Markers : MergePendingAction
    data object ToggleIgnoreWhitespace : MergePendingAction
}
