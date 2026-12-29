package com.itsvks.haumea.editor.merge

/**
 * Resolution chosen for a conflicting hunk in [MergeEditor].
 */
enum class ConflictResolution {
    Unresolved,
    AcceptOurs,
    AcceptTheirs,
    AcceptBothOursFirst,
    AcceptBothTheirsFirst,
    AcceptBase,
    Custom,
}
