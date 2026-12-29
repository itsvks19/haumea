package com.itsvks.haumea.text

import kotlinx.serialization.Serializable

/**
 * Base paragraph direction used when laying out lines in `CodeEditor`.
 */
@Serializable
enum class TextDirection {
    /**
     * Always Left-to-Right (recommended for source code with embedded RTL strings/comments).
     */
    Ltr,

    /**
     * Auto-detects direction per line from the first strong BiDi character (best for prose).
     */
    Content,

    /**
     * Always Right-to-Left base direction.
     */
    Rtl,
}

