package com.itsvks.haumea.demo

import android.content.Context
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.language.LanguageRegistry
import java.io.File

internal fun registerCustomTomlLanguage(context: Context): Pair<Language, String> {
    val langId = "toml"
    val soName = "libhaumea_demo.so"

    val highlightsQuery = DemoSamples.tomlHighlights(context)
    val extractedSo = File(context.applicationInfo.nativeLibraryDir, soName)

    val candidates = listOfNotNull(
        extractedSo.takeIf { it.exists() }?.absolutePath,
        soName,
    )
    var lastError: Throwable? = null
    for (soPath in candidates) {
        try {
            val lang = LanguageRegistry.registerTreeSitter(
                id = langId,
                libraryPath = soPath,
                symbolName = "tree_sitter_toml_language",
                highlightsQuery = highlightsQuery,
                extensions = listOf("toml"),
            )
            return lang to "TOML (Tree-sitter .so)"
        } catch (t: Throwable) {
            lastError = t
        }
    }
    return Language(langId) to "TOML load failed: ${lastError?.message ?: "not found"}"
}
