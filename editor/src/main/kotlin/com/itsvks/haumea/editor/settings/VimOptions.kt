package com.itsvks.haumea.editor.settings

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.editor.CodeEditor
import com.itsvks.haumea.style.cursor.CursorOptions
import com.itsvks.haumea.style.cursor.CursorStyle
import kotlinx.serialization.Serializable

/**
 * Per-mode cursor shape overrides for Vim mode.
 *
 * A `null` [insert] value inherits [CursorOptions.style]
 */
@Immutable
@Serializable
data class VimCursorShapes(
    val normal: CursorStyle = CursorStyle.Block,
    val insert: CursorStyle? = null,
    val visual: CursorStyle = CursorStyle.Block,
    val replace: CursorStyle = CursorStyle.Underline,
    val command: CursorStyle = CursorStyle.Block,
)

/**
 * Configuration options for modal Vim editing.
 *
 * @property enabled Enables Vim modal key handling, cursor shape switching, and command line.
 * @property relativeLineNumbers Displays visible line distance relative to the cursor line (with
 *   the current line showing its absolute 1-based number), skipping collapsed folds.
 * @property useSystemClipboard Syncs unnamed yanks/deletes/pastes with the system clipboard when
 *   supported by the host.
 * @property ignoreCase Makes Vim searches (`/`, `?`, `:s`) case-insensitive by default.
 * @property smartCase Overrides [ignoreCase] when a search pattern contains an uppercase letter.
 * @property showCommandBar Shows the built-in bottom command/search bar (`:`, `/`, `?`) inside
 *   [CodeEditor].
 * @property cursorShapes Per-mode cursor shape overrides (defaults: `Block` in
 *   Normal/Visual/Command, `Underline` in Replace, inherit editor style in Insert).
 */
@Immutable
@Serializable
data class VimOptions(
    val enabled: Boolean = false,
    val relativeLineNumbers: Boolean = false,
    val useSystemClipboard: Boolean = false,
    val ignoreCase: Boolean = true,
    val smartCase: Boolean = true,
    val showCommandBar: Boolean = true,
    val cursorShapes: VimCursorShapes = VimCursorShapes(),
)
