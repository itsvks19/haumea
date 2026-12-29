package com.itsvks.haumea.language.hover

/**
 * Describes how a hover documentation request was triggered.
 */
enum class HoverSource {
    /**
     * Triggered by a real mouse, trackpad, or stylus hover dwell.
     */
    Pointer,

    /**
     * Triggered by the `"Docs"` action inside the floating selection/text menu.
     */
    TextMenu,

    /**
     * Triggered programmatically (for example via `requestHoverAtCursor()` or
     * `requestHoverAtOffset()` on `EditorState`).
     */
    Programmatic,
}
