@file:UseSerializers(DpSerializer::class)

package com.itsvks.haumea.editor.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itsvks.haumea.internal.DpSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * Configuration for the optional unified right-edge minimap scrollbar.
 */
@Immutable
@Serializable
data class MinimapOptions(
    val enabled: Boolean = false,
    val width: Dp = 56.dp,
    val lineHeight: Dp = 2.dp,
    val lineGap: Dp = 1.dp,
    val maxSampledLines: Int = 2_000,
    val renderCharacters: Boolean = true,
    val showDiagnostics: Boolean = true,
    val showSearchMatches: Boolean = true,
    val showVcsChanges: Boolean = true,
    val showViewportBorder: Boolean = true,
)
