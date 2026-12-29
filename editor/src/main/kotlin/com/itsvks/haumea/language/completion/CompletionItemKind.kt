package com.itsvks.haumea.language.completion

/**
 * Category of a [CompletionItem].
 */
enum class CompletionItemKind {
    /**
     * Plain text completion.
     */
    Text,

    /**
     * Instance or class method.
     */
    Method,

    /**
     * Free or top-level function.
     */
    Function,

    /**
     * Type constructor.
     */
    Constructor,

    /**
     * Field or backing storage member.
     */
    Field,

    /**
     * Local variable or parameter.
     */
    Variable,

    /**
     * Class declaration.
     */
    Class,

    /**
     * Interface or trait declaration.
     */
    Interface,

    /**
     * Module, package, or namespace.
     */
    Module,

    /**
     * Property with getter/setter semantics.
     */
    Property,

    /**
     * Language keyword.
     */
    Keyword,

    /**
     * Expandable code snippet template.
     */
    Snippet,

    /**
     * Compile-time or immutable constant.
     */
    Constant,

    /**
     * Enum declaration or entry.
     */
    Enum,

    /**
     * Struct or value-type declaration.
     */
    Struct,

    /**
     * Generic type parameter.
     */
    TypeParameter,
}
