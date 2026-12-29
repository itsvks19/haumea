package com.itsvks.haumea.demo

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.text.CaseTransform
import com.itsvks.haumea.text.TextEdit
import com.itsvks.haumea.text.TextRange


internal sealed interface DemoCodeActionPayload {
    data class ApplyEdits(
        val edits: List<TextEdit>,
        val message: String,
    ) : DemoCodeActionPayload

    data class RunCommand(
        val message: String,
        val action: (EditorState) -> Unit,
    ) : DemoCodeActionPayload
}

internal fun buildDemoCodeActions(state: EditorState): List<CodeAction> {
    if (state.readOnly || state.lineCount <= 0) return emptyList()

    val pos = state.cursorPosition()
    val lineIdx = pos.line.coerceIn(0, (state.lineCount - 1).coerceAtLeast(0))
    val lineText = state.lineText(lineIdx)
    val indent = lineText.takeWhile { it == ' ' || it == '\t' }
    val trimmed = lineText.trimStart()
    val actions = ArrayList<CodeAction>(6)

    for ((val range, val message, val code) in state.allDiagnostics()) {
        if (lineIdx !in range.startLine..range.endLine) continue
        if (code == "clippy::doc") {
            actions.add(
                CodeAction(
                    title = "Add doc comment (/// ...)",
                    kind = "quickfix",
                    isPreferred = true,
                    data = DemoCodeActionPayload.ApplyEdits(
                        edits = listOf(
                            TextEdit(
                                range = TextRange(lineIdx, 0, lineIdx, 0),
                                newText = "$indent/// TODO: document priority ordering.\n",
                            ),
                        ),
                        message = "Added doc comment @ L${lineIdx + 1}",
                    ),
                ),
            )
            actions.add(
                CodeAction(
                    title = "Suppress with #[allow(clippy::doc)]",
                    kind = "quickfix",
                    data = DemoCodeActionPayload.ApplyEdits(
                        edits = listOf(
                            TextEdit(
                                range = TextRange(lineIdx, 0, lineIdx, 0),
                                newText = "$indent#[allow(clippy::doc)]\n",
                            ),
                        ),
                        message = "Suppressed clippy::doc @ L${lineIdx + 1}",
                    ),
                ),
            )
        } else {
            val allowAttr = code?.let { "#[allow($it)]" } ?: "// TODO: resolve $message"
            actions.add(
                CodeAction(
                    title = "Add quick-fix comment for ${code ?: "diagnostic"}",
                    kind = "quickfix",
                    data = DemoCodeActionPayload.ApplyEdits(
                        edits = listOf(
                            TextEdit(
                                range = TextRange(lineIdx, 0, lineIdx, 0),
                                newText = "$indent$allowAttr\n",
                            ),
                        ),
                        message = "Inserted fix note @ L${lineIdx + 1}",
                    ),
                ),
            )
        }
    }

    when (state.language.id) {
        "rust" -> {
            if (trimmed.startsWith("fn ") && !trimmed.startsWith("pub ")) {
                val col = indent.length
                actions.add(
                    CodeAction(
                        title = "Make function public (pub fn)",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col), "pub ")),
                            message = "Converted fn -> pub fn",
                        ),
                    ),
                )
            } else if (trimmed.startsWith("pub fn ")) {
                val col = indent.length
                actions.add(
                    CodeAction(
                        title = "Make function private (fn)",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col + 4), "")),
                            message = "Converted pub fn -> fn",
                        ),
                    ),
                )
            }
            if (trimmed.startsWith("let mut ")) {
                val col = indent.length + 4
                actions.add(
                    CodeAction(
                        title = "Remove mutability (let)",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col + 4), "")),
                            message = "Converted let mut -> let",
                        ),
                    ),
                )
            } else if (trimmed.startsWith("let ")) {
                val col = indent.length + 4
                actions.add(
                    CodeAction(
                        title = "Make binding mutable (let mut)",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col), "mut ")),
                            message = "Converted let -> let mut",
                        ),
                    ),
                )
            }
        }

        "kotlin" -> {
            if (trimmed.startsWith("val ")) {
                val col = indent.length
                actions.add(
                    CodeAction(
                        title = "Change val to var",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col + 3), "var")),
                            message = "Converted val -> var",
                        ),
                    ),
                )
            } else if (trimmed.startsWith("var ")) {
                val col = indent.length
                actions.add(
                    CodeAction(
                        title = "Change var to val",
                        kind = "refactor.rewrite",
                        data = DemoCodeActionPayload.ApplyEdits(
                            edits = listOf(TextEdit(TextRange(lineIdx, col, lineIdx, col + 3), "val")),
                            message = "Converted var -> val",
                        ),
                    ),
                )
            }
        }
    }

    if (state.hasSelection) {
        val sel = state.selectedText()
        if ('\n' in sel) {
            actions.add(
                CodeAction(
                    title = "Sort selected lines",
                    kind = "source.sort",
                    data = DemoCodeActionPayload.RunCommand("Sorted selected lines") { it.sortLines() },
                ),
            )
            actions.add(
                CodeAction(
                    title = "Join selected lines",
                    kind = "refactor",
                    data = DemoCodeActionPayload.RunCommand("Joined selected lines") { it.joinLines() },
                ),
            )
        } else if (sel.any { it.isLetter() }) {
            actions.add(
                CodeAction(
                    title = "Convert selection to UPPERCASE",
                    kind = "refactor",
                    data = DemoCodeActionPayload.RunCommand("Uppercased selection") {
                        it.transformSelectionCase(CaseTransform.Upper)
                    },
                ),
            )
        }
    } else if (trimmed.isNotEmpty()) {
        actions.add(
            CodeAction(
                title = "Toggle line comment",
                kind = "refactor",
                data = DemoCodeActionPayload.RunCommand("Toggled comment @ L${lineIdx + 1}") {
                    it.toggleLineComment()
                },
            ),
        )
        actions.add(
            CodeAction(
                title = "Duplicate line",
                kind = "refactor",
                data = DemoCodeActionPayload.RunCommand("Duplicated line ${lineIdx + 1}") {
                    it.duplicateLine()
                },
            ),
        )
    }

    return actions
}

internal fun refreshDemoCodeActions(state: EditorState, showPopup: Boolean = false): List<CodeAction> {
    val actions = buildDemoCodeActions(state)
    state.showCodeActions(actions, showPopup = showPopup)
    return actions
}

internal fun applyDemoCodeAction(state: EditorState, action: CodeAction): String {
    return when (val payload = action.data) {
        is DemoCodeActionPayload.ApplyEdits -> {
            state.applyTextEdits(payload.edits)
            refreshDemoCodeActions(state, showPopup = false)
            payload.message
        }

        is DemoCodeActionPayload.RunCommand -> {
            payload.action(state)
            refreshDemoCodeActions(state, showPopup = false)
            payload.message
        }

        else -> "Action: ${action.title}"
    }
}
