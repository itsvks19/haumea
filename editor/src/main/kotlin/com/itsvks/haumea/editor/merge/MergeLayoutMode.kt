package com.itsvks.haumea.editor.merge

/**
 * Display layout mode for [MergeEditor].
 */
enum class MergeLayoutMode {
    /**
     * Uses [ThreePane] on wide screens (`>= 600.dp`) and a tabbed compact layout on phones.
     */
    Auto,
    ThreePane,
    ResultOnly,
}
