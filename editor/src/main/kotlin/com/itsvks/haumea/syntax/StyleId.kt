package com.itsvks.haumea.syntax

/**
 * Syntax highlight style category matching [SyntaxColors].
 */
//order must match `StyleId` discriminants (`0..14`) in `syntax.rs`.
enum class StyleId {
    Plain,
    Keyword,
    String,
    Comment,
    Number,
    Constant,
    Type,
    Function,
    Property,
    Variable,
    Operator,
    Punctuation,
    Attribute,
    Escape,
    Namespace,
}
