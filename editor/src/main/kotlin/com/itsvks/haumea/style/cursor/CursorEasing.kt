package com.itsvks.haumea.style.cursor

import kotlinx.serialization.Serializable

/**
 * Easing curve applied to caret glides when [CursorOptions.movementMode] is
 * [CursorMovementMode.Tween].
 *
 * @see CursorOptions.movementEasing
 */
@Serializable
enum class CursorEasing {
    /**
     * Constant speed from start to finish with no acceleration or deceleration.
     */
    Linear,

    /**
     * Starts quickly and decelerates smoothly using a cubic curve.
     */
    EaseOutCubic,

    /**
     * Accelerates gradually from rest and decelerates smoothly into the target
     * using a cubic curve.
     */
    EaseInOutCubic,

    /**
     * Starts very quickly and settles with a sharp exponential deceleration tail.
     */
    EaseOutExpo,
}
