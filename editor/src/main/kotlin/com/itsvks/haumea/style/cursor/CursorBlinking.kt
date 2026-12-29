package com.itsvks.haumea.style.cursor

import kotlinx.serialization.Serializable

/**
 * Animation style for the editor caret while focused and idle.
 */
@Serializable
enum class CursorBlinking {
    /**
     * Classic on/off toggle.
     */
    Blink,

    /**
     * Smooth fade-in / fade-out between blinks.
     */
    Smooth,

    /**
     * Solid caret with no blinking.
     */
    Solid,

    /**
     * Continuous gentle breathing fade.
     */
    Phase,
}
