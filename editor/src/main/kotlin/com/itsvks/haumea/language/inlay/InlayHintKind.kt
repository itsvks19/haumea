package com.itsvks.haumea.language.inlay

/**
 * Semantic category of an [InlayHint].
 */
enum class InlayHintKind {
    /**
     * Inferred type annotation (e.g. `: String`).
     */
    Type,

    /**
     * Parameter name hint at a call site (e.g. `count =`).
     */
    Parameter,

    /**
     * General hint that does not fit [Type] or [Parameter].
     */
    Other,
}
