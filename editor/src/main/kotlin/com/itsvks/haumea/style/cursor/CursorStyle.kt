package com.itsvks.haumea.style.cursor

import kotlinx.serialization.Serializable

/**
 * Visual shape of the editor caret.
 */
@Serializable
enum class CursorStyle {
    Line,
    Block,
    Underline,
}
