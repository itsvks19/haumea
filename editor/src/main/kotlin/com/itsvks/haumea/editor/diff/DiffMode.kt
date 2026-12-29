package com.itsvks.haumea.editor.diff

/**
 * Display layout mode for [DiffEditor].
 */
enum class DiffMode {
    /**
     * Switches to [SideBySide] on wide screens (`>= 600.dp`) and [Unified] on compact screens.
     */
    Auto,
    Unified,
    SideBySide,
}
