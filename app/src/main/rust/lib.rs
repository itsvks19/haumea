//! Minimal external Tree-sitter TOML grammar shared library (`libhaumea_demo.so`).
//!
//! Loaded dynamically at runtime

/// C entry point matching `symbolName = "tree_sitter_toml_language"` in `customLanguage.kt`.
/// Named distinctly from `parser.c`'s `tree_sitter_toml` symbol to avoid shadowing it with
/// self-recursion when statically linking `tree-sitter-toml-ng`.
#[unsafe(no_mangle)]
pub extern "C" fn tree_sitter_toml_language() -> *const () {
    // Safety: tree_sitter_toml_ng::LANGUAGE is a valid static Tree-sitter language constructor.
    unsafe { tree_sitter_toml_ng::LANGUAGE.into_raw()() }
}
