package com.itsvks.haumea.native

internal object NativeLanguageRegistry {

    @JvmStatic
    external fun registerLanguage(
        id: String,
        soPath: String,
        symbolName: String,
        highlightsScm: String,
        extensions: Array<String>,
    )

    @JvmStatic
    external fun registerLanguagePtr(
        id: String,
        langPtr: Long,
        highlightsScm: String,
        extensions: Array<String>,
    )

    @JvmStatic
    external fun overrideHighlightsQuery(id: String, highlightsScm: String)

    @JvmStatic
    external fun overrideInjectionsQuery(id: String, injectionsScm: String)

    @JvmStatic
    external fun overrideIndentsQuery(id: String, indentsScm: String)

    @JvmStatic
    external fun registerExtension(ext: String, langId: String)

    @JvmStatic
    external fun unregisterLanguage(id: String)

    @JvmStatic
    external fun isLanguageRegistered(id: String): Boolean

    @JvmStatic
    external fun resolveExtension(ext: String): String?

    @JvmStatic
    external fun listLanguages(): Array<String>
}
