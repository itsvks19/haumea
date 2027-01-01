package com.itsvks.haumea.editor.vim

import androidx.compose.runtime.Immutable

/**
 * Active editing mode when Vim mode is enabled.
 */
enum class VimMode(val displayName: String) {
    Normal("NORMAL"),
    Insert("INSERT"),
    Visual("VISUAL"),
    VisualLine("V-LINE"),
    Replace("REPLACE"),
    Command("COMMAND"),
    SearchForward("SEARCH"),
    SearchBackward("SEARCH");

    val isVisual: Boolean get() = this == Visual || this == VisualLine
    val isCommandLine: Boolean get() = this == Command || this == SearchForward || this == SearchBackward
    val isSearch: Boolean get() = this == SearchForward || this == SearchBackward
}

/**
 * Immutable snapshot of Vim UI state for rendering status bars, mode indicators, and the command
 * line.
 */
@Immutable
data class VimUiState(
    val mode: VimMode = VimMode.Normal,
    val pendingKeys: String = "",
    val commandPrefix: String = "",
    val commandText: String = "",
    val statusMessage: String? = null,
    val lastError: String? = null,
    val activeRegister: Char = '"',
    val recordingMacro: Char? = null,
)
