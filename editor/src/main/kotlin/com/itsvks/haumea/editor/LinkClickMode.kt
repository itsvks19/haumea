package com.itsvks.haumea.editor

import com.itsvks.haumea.language.link.DocumentLink
import kotlinx.serialization.Serializable

/**
 * Interaction mode controlling how taps activate a [DocumentLink] inside the editor.
 */
@Serializable
enum class LinkClickMode {
    /**
     * Shows a link action menu on long press and opens the link immediately on `Ctrl`+tap.
     */
    LongPress,

    /**
     * Opens the link immediately on a single tap without requiring `Ctrl`.
     */
    SingleTap,

    /**
     * Opens the link only when `Ctrl` is held during a tap (desktop IDE convention).
     */
    CtrlTap,
}
