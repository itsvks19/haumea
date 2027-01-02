# Haumea

*Pronounced **how-MAY-uh**.*

A code editor library for Android, written in Jetpack Compose and Rust.

It stays smooth on a real phone, even with large files.

## Screenshots

<p align="center">
  <img src="docs/screenshots/editor.png" width="30%" alt="Editor">
  <img src="docs/screenshots/diff.png" width="30%" alt="Diff view">
  <img src="docs/screenshots/merge.png" width="30%" alt="Merge view">
  <img src="docs/screenshots/completion.png" width="30%" alt="Auto Completion">
  <img src="docs/screenshots/multi-cursor.png" width="30%" alt="Multi cursor">
  <img src="docs/screenshots/minimap.png" width="30%" alt="Minimap">
</p>

## Features

**Editing**

- Undo and redo, multiple cursors, column selection, Vim mode
- Line operations, comment toggling, case conversion
- Smart indent, auto-close pairs, bracket matching, snippets
- Find and replace with regex, whole word and search in selection

**Languages**

- Tree-sitter highlighting for Kotlin, Rust, Java, JavaScript, Python and JSON
- Custom languages and line stylers
- Semantic tokens and rainbow brackets

**View**

- Word wrap, absolute and fold-aware relative line numbers, indent guides, whitespace markers
- Code folding, sticky lines, minimap, breadcrumbs
- Dark and light themes, pinch to zoom, animated cursor

**LSP-style UI**

- Completion, inline ghost text, hover and signature help
- Diagnostics, code actions, code lenses, inlay hints
- Document symbols, links, colors and highlights

**Diff and VCS**

- Side-by-side and unified diff, 3-way merge with conflict resolution
- Gutter change markers with inline hunk preview, stage and revert

**And more**

- Hardware keyboard shortcuts, touch gestures, custom key interceptors
- TalkBack and RTL text
- Streaming file I/O and serializable editor state

## Installation

```kotlin
dependencies {
    implementation("io.github.itsvks19:haumea:0.2.0")
}
```

Requires `minSdk 28` and only supports 64-bit devices.

## Usage

```kotlin
val state = remember {
    EditorState(
        initialText = """
            fun main() {
                println("Hello, Haumea!")
            }
        """.trimIndent(),
        language = Language.Kotlin,
        settings = EditorSettings(indentSize = 4, rainbowBrackets = true),
    )
}

DisposableEffect(state) { onDispose { state.close() } }

CodeEditor(
    state = state,
    modifier = Modifier.fillMaxSize(),
    colors = EditorColors.dark(),
)
```

Call `state.close()` when you're done, as above. The state holds native memory.

The `:app` module has more examples, including diff, merge and diagnostics.

## Building

You need Java 21 and stable Rust with the `aarch64-linux-android` and `x86_64-linux-android` targets.

```bash
./gradlew :app:assembleDebug
./gradlew :editor:testDebugUnitTest
cargo test --manifest-path editor/Cargo.toml
```

## License

Licensed under the [Apache License 2.0](LICENSE).

