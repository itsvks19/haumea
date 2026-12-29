package com.itsvks.haumea.editor.settings

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class SaveOptions(
    val trimTrailingWhitespace: Boolean = false,
    val ensureFinalNewline: Boolean = false,
)
