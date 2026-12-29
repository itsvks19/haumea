package com.itsvks.haumea.language

/**
 * Identifier for a language supported by the editor (for syntax highlighting,
 * Tree-sitter parsing, or custom styling).
 *
 * Predefined constants cover built-in languages, custom languages registered
 * through [LanguageRegistry] can be represented with any non-blank [id].
 *
 * @property id Case-insensitive language identifier (e.g. `"kotlin"`, `"rust"`, `"plaintext"`).
 */
@JvmInline
value class Language(val id: String) {

    /**
     * `true` when [id] is blank or matches [PlainText] (ignoring case).
     */
    val isPlainText: Boolean
        get() = id.isBlank() || id.equals(PlainText.id, ignoreCase = true)

    companion object {
        val PlainText = Language("plaintext")
        val Kotlin = Language("kotlin")
        val Rust = Language("rust")
        val Java = Language("java")
        val Json = Language("json")
        val JavaScript = Language("javascript")
        val Python = Language("python")

        /**
         * Resolves the registered language for a file [extension] (with or without
         * a leading dot), falling back to [PlainText] if unknown.
         *
         * @see LanguageRegistry.forExtension
         */
        fun fromExtension(extension: String) = LanguageRegistry.forExtension(extension)

        /**
         * Resolves the registered language for [fileName] by matching its suffix
         * (e.g. `"build.gradle.kts"`), falling back to [PlainText] if unknown.
         *
         * @see LanguageRegistry.forFileName
         */
        fun forFileName(fileName: String) = LanguageRegistry.forFileName(fileName)
    }
}
