package com.itsvks.haumea.language.symbol

/**
 * Kind of a document outline or symbol.
 */
//order must match `SymbolKind` discriminants (`0..17`) in `syntax.rs`.
enum class DocumentSymbolKind {
    /**
     * Source file root.
     */
    File,

    /**
     * Module declaration.
     */
    Module,

    /**
     * Class declaration.
     */
    Class,

    /**
     * Struct or value-type declaration.
     */
    Struct,

    /**
     * Interface declaration.
     */
    Interface,

    /**
     * Trait declaration.
     */
    Trait,

    /**
     * Enum declaration.
     */
    Enum,

    /**
     * Implementation block (e.g. Rust `impl`).
     */
    Impl,

    /**
     * Free or top-level function.
     */
    Function,

    /**
     * Member method inside a type or impl block.
     */
    Method,

    /**
     * Property declaration.
     */
    Property,

    /**
     * Field declaration.
     */
    Field,

    /**
     * Constant declaration.
     */
    Constant,

    /**
     * Variable declaration.
     */
    Variable,

    /**
     * Constructor declaration.
     */
    Constructor,

    /**
     * Singleton object declaration (e.g. Kotlin `object`).
     */
    Object,

    /**
     * Namespace or package declaration.
     */
    Namespace,

    /**
     * Named section (e.g. a Markdown heading or config table).
     */
    Section,
}
