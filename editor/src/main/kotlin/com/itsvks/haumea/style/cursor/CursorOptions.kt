@file:UseSerializers(DpSerializer::class)

package com.itsvks.haumea.style.cursor

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itsvks.haumea.internal.DpSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * Configuration options controlling the appearance, blinking behavior, and movement
 * animations of the editor caret.
 *
 * @property style Visual shape of the caret. Defaults to [CursorStyle.Line].
 * @property blinking Blink animation style while the editor is focused and idle.
 *   Defaults to [CursorBlinking.Smooth].
 * @property width Caret width for [CursorStyle.Line]. Defaults to `2.dp`.
 * @property cornerRadius Corner radius applied to the caret shape. Defaults to `1.5.dp`.
 * @property verticalPadding Vertical inset between the caret and the line bounds.
 *   Defaults to `1.dp`.
 * @property blinkIntervalMs Interval in milliseconds between blink transitions.
 *   Defaults to `530L`.
 * @property fadeDurationMs Duration in milliseconds of the fade animation for
 *   fade-based [CursorBlinking] modes (such as [CursorBlinking.Smooth] and
 *   [CursorBlinking.Phase]). Defaults to `360`.
 * @property showWhenUnfocused Whether the caret remains visible when the editor
 *   does not have focus. Defaults to `false`.
 * @property smoothMovement Whether to animate the primary caret in its isolated
 *   overlay `Canvas` without redrawing editor text. Defaults to `true`.
 * @property movementMode Interpolation mode used when the caret moves between
 *   positions. Defaults to [CursorMovementMode.Tween].
 * @property movementDurationMs Duration in milliseconds for
 *   [CursorMovementMode.Tween] glides. Defaults to `90`.
 * @property movementEasing Easing curve for [CursorMovementMode.Tween] glides.
 *   Defaults to [CursorEasing.EaseOutCubic].
 * @property springStiffness Spring stiffness for [CursorMovementMode.Spring] glides
 *   (higher values move faster). Defaults to `900f`.
 * @property springDampingRatio Spring damping ratio for [CursorMovementMode.Spring]
 *   glides (`1f` = no bounce, `< 1f` = subtle bounce). Defaults to `0.85f`.
 * @property smoothWhileTyping Whether to animate caret movement during text edits.
 *   When `false`, edits snap immediately on the same frame so fast typing or
 *   deleting never trails behind text. Defaults to `false`.
 * @property smoothMaxDistanceLines Maximum line distance to animate across. Larger
 *   jumps snap immediately. Defaults to `40`.
 * @property smoothBlockWidth Whether to smoothly interpolate [CursorStyle.Block]
 *   and [CursorStyle.Underline] caret widths between narrow and wide glyphs.
 *   Defaults to `true`.
 */
@Immutable
@Serializable
data class CursorOptions(
    val style: CursorStyle = CursorStyle.Line,
    val blinking: CursorBlinking = CursorBlinking.Smooth,
    val width: Dp = 2.dp,
    val cornerRadius: Dp = 1.5.dp,
    val verticalPadding: Dp = 1.dp,
    val blinkIntervalMs: Long = 530L,
    val fadeDurationMs: Int = 360,
    val showWhenUnfocused: Boolean = false,
    val smoothMovement: Boolean = true,
    val movementMode: CursorMovementMode = CursorMovementMode.Tween,
    val movementDurationMs: Int = 90,
    val movementEasing: CursorEasing = CursorEasing.EaseOutCubic,
    val springStiffness: Float = 900f,
    val springDampingRatio: Float = 0.85f,
    val smoothWhileTyping: Boolean = false,
    val smoothMaxDistanceLines: Int = 40,
    val smoothBlockWidth: Boolean = true,
)
