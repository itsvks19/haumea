package com.itsvks.haumea.style

import kotlinx.serialization.Serializable

/**
 * Controls which invisible whitespace characters (spaces/tabs) are drawn in the editor.
 */
@Serializable
enum class RenderWhitespace {
    None,
    Trailing,
    Selection,
    All,
}
