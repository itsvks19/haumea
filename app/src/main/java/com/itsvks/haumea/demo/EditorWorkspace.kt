package com.itsvks.haumea.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.itsvks.haumea.demo.ui.theme.JetBrainsMonoFontFamily
import com.itsvks.haumea.demo.ui.theme.Theme
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.EditorSettings
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.style.RenderWhitespace
import com.itsvks.haumea.style.cursor.CursorBlinking
import com.itsvks.haumea.style.cursor.CursorOptions

class EditorTab(
    val id: String,
    val title: String,
    val state: EditorState,
    savedRevision: Int = 0,
    baselineText: String? = null,
) {
    var savedRevision by mutableIntStateOf(savedRevision)
        private set

    var vcsBaselineText: String? = baselineText
        private set

    val isDirty: Boolean get() = state.revision != savedRevision

    fun markSaved() {
        savedRevision = state.revision
    }

    fun commitVcsBaseline() {
        val snap = state.text
        vcsBaselineText = snap
        state.setVcsBaselineText(snap)
        markSaved()
    }
}

class EditorWorkspace(
    initialSettings: EditorSettings = EditorSettings(
        fontFamily = JetBrainsMonoFontFamily,
        renderWhitespace = RenderWhitespace.None,
        cursorOptions = CursorOptions(blinking = CursorBlinking.Phase),
    ),
) {
    val tabs = mutableStateListOf<EditorTab>()

    var activeTabId by mutableStateOf<String?>(null)
        private set

    var settings by mutableStateOf(initialSettings)
        private set

    var isDarkTheme
        get() = Theme.isDarkMode
        set(value) {
            Theme.isDarkMode = value
        }

    private var untitledCounter = 1

    val activeTab: EditorTab?
        get() = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    fun addTab(
        id: String,
        title: String,
        state: EditorState,
        select: Boolean = true,
        baselineText: String? = state.text,
    ): EditorTab {
        val existing = tabs.firstOrNull { it.id == id }

        if (existing != null) {
            state.close()
            if (select) activeTabId = existing.id
            return existing
        }

        state.updateSettings(settings)

        if (baselineText != null) {
            state.setVcsBaselineText(baselineText)
        }

        val tab = EditorTab(
            id = id,
            title = title,
            state = state,
            savedRevision = state.revision,
            baselineText = baselineText,
        )
        tabs.add(tab)

        if (select || activeTabId == null) activeTabId = tab.id
        return tab
    }

    fun selectTab(id: String) {
        if (tabs.any { it.id == id }) {
            activeTabId = id
        }
    }

    fun closeTab(id: String): Boolean {
        if (tabs.size <= 1) return false

        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return false

        val removed = tabs.removeAt(idx)
        removed.state.close()

        if (activeTabId == id) {
            activeTabId = tabs.getOrNull((idx - 1).coerceAtLeast(0))?.id
        }
        return true
    }

    fun newUntitledTab(): EditorTab {
        val n = untitledCounter++
        val id = "untitled-$n"
        val title = "untitled_$n.kt"

        val state = EditorState(
            initialText = "// Scratch file #$n\nfun scratch$n() {\n    println(\"Hello from tab $n\")\n}\n",
            language = Language.Kotlin,
            settings = settings,
        )
        return addTab(id = id, title = title, state = state, select = true)
    }

    fun reloadTabContent(
        id: String,
        newText: String,
        language: Language? = null,
        afterReload: EditorState.() -> Unit = {},
    ) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        val state = tab.state
        val textChanged = state.text != newText
        val languageChanged = language != null && state.language != language
        if (!textChanged && !languageChanged) return

        if (languageChanged) {
            state.setLanguage(language)
        }
        if (textChanged) {
            state.setText(newText)
        }
        state.afterReload()
        tab.commitVcsBaseline()
    }

    fun updateSettings(transform: (EditorSettings) -> EditorSettings) {
        val next = transform(settings)
        if (next == settings) return
        settings = next
        tabs.forEach { it.state.updateSettings(next) }
    }

    fun closeAll() {
        tabs.forEach { it.state.close() }
        tabs.clear()
        activeTabId = null
    }
}
