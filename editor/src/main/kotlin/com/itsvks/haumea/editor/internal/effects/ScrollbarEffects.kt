package com.itsvks.haumea.editor.internal.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shows scrollbars on scroll or drag activity and fades them out after inactivity.
 */
@Composable
internal fun ScrollbarFadeEffect(
    scrollbarActiveTick: Int,
    draggingScrollbar: Boolean,
    scrollbarAlpha: Animatable<Float, AnimationVector1D>,
) {
    LaunchedEffect(scrollbarActiveTick, draggingScrollbar) {
        if (draggingScrollbar) {
            scrollbarAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        if (scrollbarActiveTick == 0) return@LaunchedEffect

        scrollbarAlpha.snapTo(1f)
        delay(1200.milliseconds)
        scrollbarAlpha.animateTo(0f, tween(300))
    }
}
