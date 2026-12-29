package com.itsvks.haumea.editor.merge

import androidx.compose.runtime.Immutable

/**
 * Result of parsing a file containing Git `<<<<<<<` / `=======` / `>>>>>>>` markers.
 */
@Immutable
data class ParsedGitConflict(
    val base: String,
    val ours: String,
    val theirs: String,
    val oursLabel: String,
    val theirsLabel: String,
    val baseLabel: String,
    val hasDiff3Base: Boolean,
)
