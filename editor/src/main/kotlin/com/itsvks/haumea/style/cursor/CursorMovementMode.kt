package com.itsvks.haumea.style.cursor

import kotlinx.serialization.Serializable

/**
 * Interpolation mode controlling how the editor caret moves between positions
 * when [CursorOptions.smoothMovement] is enabled.
 *
 * @see CursorOptions.movementMode
 */
@Serializable
enum class CursorMovementMode {
    /**
     * Jumps directly to the target position with no animation.
     */
    Instant,

    /**
     * Glides over a fixed duration using an easing curve.
     *
     * Controlled by [CursorOptions.movementDurationMs] and [CursorOptions.movementEasing].
     */
    Tween,

    /**
     * Glides using a physics-based spring animation that responds naturally to
     * rapid retargeting.
     *
     * Controlled by [CursorOptions.springStiffness] and [CursorOptions.springDampingRatio].
     */
    Spring,
}
