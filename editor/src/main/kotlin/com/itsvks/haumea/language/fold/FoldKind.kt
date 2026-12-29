package com.itsvks.haumea.language.fold

/**
 * Semantic category of a collapsible [FoldRange].
 */
//order must match `FoldKind` discriminants (`0..2`) in `syntax.rs`.
enum class FoldKind {
    /**
     * General code block or explicit region.
     */
    Region,

    /**
     * Multi-line or grouped comment block.
     */
    Comment,

    /**
     * Grouped import statements.
     */
    Imports,
}
