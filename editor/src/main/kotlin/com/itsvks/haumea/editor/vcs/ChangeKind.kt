package com.itsvks.haumea.editor.vcs

/**
 * Classification of a line-level change against a VCS baseline (e.g. Git `HEAD` or index).
 */
enum class ChangeKind {
    Added,
    Modified,
    Deleted,
}
