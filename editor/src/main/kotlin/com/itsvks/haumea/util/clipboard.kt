package com.itsvks.haumea.util

import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard

internal suspend fun Clipboard.setText(text: String, label: CharSequence? = null) {
    setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
}

internal suspend fun Clipboard.getText(): String? {
    val clipData = getClipEntry()?.clipData ?: return null
    if (clipData.itemCount == 0) return null
    return clipData.getItemAt(0)?.text?.toString()
}
