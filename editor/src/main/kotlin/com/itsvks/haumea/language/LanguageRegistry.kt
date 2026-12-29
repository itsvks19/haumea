package com.itsvks.haumea.language

import com.itsvks.haumea.native.NativeLanguageRegistry
import com.itsvks.haumea.style.LineStyler
import java.util.concurrent.ConcurrentHashMap

/**
 * Global registry for editor languages, Tree-sitter grammars, and file extension mappings.
 */
object LanguageRegistry {
    private val kotlinStylers = ConcurrentHashMap<String, LineStyler>()

    /**
     * Dynamically loads a compiled Tree-sitter grammar `.so` and compiles its highlight query.
     *
     * @param id Unique language identifier (e.g. `"go"`, `"cpp"`, `"toml"`).
     * @param libraryPath Absolute path to the compiled `.so` (e.g. from nativeLibs or a downloaded pack).
     * @param symbolName C entry-point symbol exported by the grammar (defaults to `"tree_sitter_<id>"`).
     * @param highlightsQuery Tree-sitter `highlights.scm` query text.
     * @param extensions File extensions to associate with this language (e.g. `listOf("go")`).
     * @return The registered [Language] handle with a normalized identifier.
     */
    fun registerTreeSitter(
        id: String,
        libraryPath: String,
        highlightsQuery: String,
        symbolName: String = "tree_sitter_${id.trim().lowercase()}",
        extensions: List<String> = emptyList(),
    ): Language {
        val normalized = id.trim().lowercase()
        NativeLanguageRegistry.registerLanguage(
            id = normalized,
            soPath = libraryPath,
            symbolName = symbolName,
            highlightsScm = highlightsQuery,
            extensions = extensions.toTypedArray(),
        )
        return Language(normalized)
    }

    /**
     * Registers an external Tree-sitter grammar from a raw `TSLanguage*` pointer,
     * e.g. from another C/JNI grammar loader.
     *
     * Pass the `TSLanguage*` struct pointer itself (not a `TSLanguage* (*)(void)` function
     * pointer). Pointer is copied using `ts_language_copy`, and the caller must keep the
     * backing shared library loaded and ensure the pointer is valid and ABI-compatible.
     *
     * @param id Unique language identifier (e.g. `"go"`, `"cpp"`, `"toml"`).
     * @param languagePtr Non-zero native address of a `const TSLanguage *` struct.
     * @param highlightsQuery Tree-sitter `highlights.scm` query text.
     * @param extensions File extensions to associate with this language (e.g. `listOf("toml")`).
     * @return The registered [Language] handle with a normalized identifier.
     * @throws IllegalArgumentException if [languagePtr] is `0L`.
     */
    fun registerTreeSitterPointer(
        id: String,
        languagePtr: Long,
        highlightsQuery: String,
        extensions: List<String> = emptyList(),
    ): Language {
        val normalized = id.trim().lowercase()
        require(languagePtr != 0L) { "TSLanguage pointer for '$normalized' cannot be 0" }
        NativeLanguageRegistry.registerLanguagePtr(
            id = normalized,
            langPtr = languagePtr,
            highlightsScm = highlightsQuery,
            extensions = extensions.toTypedArray(),
        )
        return Language(normalized)
    }

    /**
     * Replaces the `highlights.scm` query for an existing built-in or dynamically registered
     * Tree-sitter language.
     *
     * @param language Target language whose highlight query should be replaced.
     * @param highlightsQuery Replacement Tree-sitter `highlights.scm` query text.
     */
    fun overrideQuery(language: Language, highlightsQuery: String) {
        NativeLanguageRegistry.overrideHighlightsQuery(language.id, highlightsQuery)
    }

    /**
     * Registers a [LineStyler] for [language], used when no native Tree-sitter grammar
     * is registered for it (and no per-editor styler override is set).
     *
     * @param language Target language. Cannot be blank or [Language.PlainText].
     * @param styler Pure-Kotlin line styler implementation to register.
     * @param extensions Optional file extensions to associate with [language].
     * @throws IllegalArgumentException if [language] is blank or [Language.PlainText].
     */
    fun registerStyler(
        language: Language,
        styler: LineStyler,
        extensions: List<String> = emptyList(),
    ) {
        val key = language.id.trim().lowercase()
        require(key.isNotEmpty() && key != Language.PlainText.id) {
            "Cannot register styler for '$key'"
        }
        kotlinStylers[key] = styler
        for (ext in extensions) {
            registerExtension(ext, language)
        }
    }

    /**
     * Removes any [LineStyler] registered for [language].
     */
    fun unregisterStyler(language: Language) {
        kotlinStylers.remove(language.id.trim().lowercase())
    }

    /**
     * Returns the registered [LineStyler] for [language], or `null` if none exists.
     */
    internal fun stylerFor(language: Language): LineStyler? =
        kotlinStylers[language.id.trim().lowercase()]

    /**
     * Associates a file [extension] with [language].
     */
    fun registerExtension(extension: String, language: Language) {
        NativeLanguageRegistry.registerExtension(extension, language.id)
    }

    /**
     * Removes both any [LineStyler] and native Tree-sitter registration for [language].
     */
    fun unregister(language: Language) {
        val key = language.id.trim().lowercase()
        kotlinStylers.remove(key)
        NativeLanguageRegistry.unregisterLanguage(key)
    }

    /**
     * Returns `true` if a native Tree-sitter grammar is currently registered for [language].
     */
    fun isTreeSitterAvailable(language: Language): Boolean =
        !language.isPlainText && NativeLanguageRegistry.isLanguageRegistered(language.id)

    /**
     * Resolves the language registered for [extension], or [Language.PlainText] if unmapped.
     */
    fun forExtension(extension: String): Language {
        val resolved = NativeLanguageRegistry.resolveExtension(extension) ?: return Language.PlainText
        return Language(resolved)
    }

    /**
     * Resolves a filename such as `"build.gradle.kts"` or `"Main.kt"` by trying progressively
     * shorter dot-separated suffixes (`"gradle.kts"`, then `"kts"`).
     *
     * @param fileName File name or path (only the segment after the last `'/'` is inspected).
     * @return The matching [Language], or [Language.PlainText] if no suffix matches.
     */
    fun forFileName(fileName: String): Language {
        val base = fileName.substringAfterLast('/')
        var idx = base.indexOf('.')
        while (idx in 0 until base.lastIndex) {
            val ext = base.substring(idx + 1)
            val resolved = NativeLanguageRegistry.resolveExtension(ext)
            if (resolved != null) return Language(resolved)
            idx = base.indexOf('.', idx + 1)
        }
        return Language.PlainText
    }

    /**
     * Returns all currently registered languages (both native Tree-sitter and [LineStyler]
     * entries), sorted alphabetically by identifier.
     */
    fun registeredLanguages(): List<Language> {
        val native = NativeLanguageRegistry.listLanguages().map(::Language)
        val kotlinOnly = kotlinStylers.keys
            .filter { key -> native.none { it.id == key } }
            .map(::Language)
        return (native + kotlinOnly).sortedBy { it.id }
    }
}
