use std::collections::{HashMap, HashSet};
use std::ops::Range;
use std::sync::{Arc, OnceLock, RwLock};

use crop::Rope;
use libloading::Library;
use tree_sitter::{
    InputEdit, LANGUAGE_VERSION, Language, MIN_COMPATIBLE_LANGUAGE_VERSION, Node, Parser, Point,
    Query, QueryCursor, StreamingIterator, TextProvider, Tree,
};
use tree_sitter_language::LanguageFn;

/// Must match `StyleId` in `StyleId.kt`.
/// Docs: https://tree-sitter.github.io/tree-sitter/syntax-highlighting
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(u8)]
pub enum StyleId {
    Plain = 0,
    Keyword = 1,
    String = 2,
    Comment = 3,
    Number = 4,
    Constant = 5,
    Type = 6,
    Function = 7,
    Property = 8,
    Variable = 9,
    Operator = 10,
    Punctuation = 11,
    Attribute = 12,
    Escape = 13,
    Namespace = 14,
}

impl StyleId {
    /// Precedence when two captures cover the exact same range.
    #[inline]
    const fn priority(self) -> u8 {
        match self {
            Self::Plain => 0,
            Self::Variable => 1,
            Self::Punctuation => 2,
            Self::Operator => 3,
            Self::Property => 4,
            Self::Namespace => 5,
            Self::Type => 6,
            Self::Function => 7,
            Self::Constant => 8,
            Self::Number => 9,
            Self::String => 10,
            Self::Attribute => 11,
            Self::Keyword => 12,
            Self::Escape => 13,
            Self::Comment => 14,
        }
    }

    fn from_capture_name(name: &str) -> Self {
        if name.starts_with('_') || name == "none" {
            return Self::Plain;
        }
        let base = name.split('.').next().unwrap_or(name);
        match name {
            "string.escape" | "character.special" => Self::Escape,
            "punctuation.special" => Self::Punctuation,
            "variable.builtin" | "function.builtin" | "type.builtin" => match base {
                "variable" => Self::Constant,
                "function" => Self::Function,
                "type" => Self::Type,
                _ => Self::Constant,
            },
            _ => match base {
                "keyword" | "conditional" | "repeat" | "exception" | "include" | "storageclass" => {
                    Self::Keyword
                }
                "string" | "character" => Self::String,
                "comment" => Self::Comment,
                "number" | "float" => Self::Number,
                "boolean" | "constant" => Self::Constant,
                "type" | "constructor" => Self::Type,
                "function" | "method" => Self::Function,
                "property" | "field" => Self::Property,
                "variable" | "parameter" => Self::Variable,
                "operator" => Self::Operator,
                "punctuation" => Self::Punctuation,
                "attribute" => Self::Attribute,
                "escape" => Self::Escape,
                "namespace" | "module" | "label" | "tag" => Self::Namespace,
                _ => Self::Plain,
            },
        }
    }
}

/// Compiled Tree-sitter language + highlight query.
/// Field order matters: `query` must drop before `_library` so `TSQuery` never outlives `dlopen`.
pub struct CompiledLanguage {
    pub id: String,
    pub language: Language,
    pub query: Query,
    pub capture_styles: Vec<StyleId>,
    _library: Option<Arc<Library>>,
}

// Safety: Tree-sitter's `TSLanguage` and `TSQuery` are immutable thread-safe metadata structs,
// and `libloading::Library` is `Send + Sync`.
unsafe impl Send for CompiledLanguage {}
unsafe impl Sync for CompiledLanguage {}

impl CompiledLanguage {
    fn compile(
        id: String,
        language: Language,
        highlights_scm: &str,
        library: Option<Arc<Library>>,
    ) -> Result<Self, String> {
        let abi = language.abi_version();
        if !(MIN_COMPATIBLE_LANGUAGE_VERSION..=LANGUAGE_VERSION).contains(&abi) {
            return Err(format!(
                "Incompatible Tree-sitter ABI version {abi} for '{id}' (supported: {MIN_COMPATIBLE_LANGUAGE_VERSION}..={LANGUAGE_VERSION})"
            ));
        }
        if !language.is_parseable() {
            return Err(format!("Language '{id}' is not parseable"));
        }
        let query = Query::new(&language, highlights_scm)
            .map_err(|e| format!("Invalid highlight query for '{id}': {e}"))?;
        let capture_styles = query
            .capture_names()
            .iter()
            .map(|name| StyleId::from_capture_name(name))
            .collect();
        Ok(Self {
            id,
            language,
            query,
            capture_styles,
            _library: library,
        })
    }
}

struct BuiltinDef {
    id: &'static str,
    extensions: &'static [&'static str],
    lang_fn: fn() -> Language,
    query: &'static str,
}

const BUILTIN_LANGUAGES: &[BuiltinDef] = &[
    BuiltinDef {
        id: "kotlin",
        extensions: &["kt", "kts"],
        lang_fn: || tree_sitter_kotlin_ng::LANGUAGE.into(),
        query: include_str!("queries/kotlin_highlights.scm"),
    },
    BuiltinDef {
        id: "rust",
        extensions: &["rs"],
        lang_fn: || tree_sitter_rust::LANGUAGE.into(),
        query: tree_sitter_rust::HIGHLIGHTS_QUERY,
    },
    BuiltinDef {
        id: "java",
        extensions: &["java"],
        lang_fn: || tree_sitter_java::LANGUAGE.into(),
        query: tree_sitter_java::HIGHLIGHTS_QUERY,
    },
    BuiltinDef {
        id: "json",
        extensions: &["json", "jsonc"],
        lang_fn: || tree_sitter_json::LANGUAGE.into(),
        query: tree_sitter_json::HIGHLIGHTS_QUERY,
    },
    BuiltinDef {
        id: "javascript",
        extensions: &["js", "mjs", "cjs", "jsx"],
        lang_fn: || tree_sitter_javascript::LANGUAGE.into(),
        query: tree_sitter_javascript::HIGHLIGHT_QUERY,
    },
    BuiltinDef {
        id: "python",
        extensions: &["py", "pyi"],
        lang_fn: || tree_sitter_python::LANGUAGE.into(),
        query: tree_sitter_python::HIGHLIGHTS_QUERY,
    },
];

struct RegistryState {
    languages: HashMap<String, Arc<CompiledLanguage>>,
    extensions: HashMap<String, String>,
    disabled_builtins: HashSet<String>,
}

impl RegistryState {
    fn new() -> Self {
        let mut extensions = HashMap::new();
        for def in BUILTIN_LANGUAGES {
            for &ext in def.extensions {
                extensions.insert(ext.to_string(), def.id.to_string());
            }
        }
        Self {
            languages: HashMap::new(),
            extensions,
            disabled_builtins: HashSet::new(),
        }
    }
}

fn registry() -> &'static RwLock<RegistryState> {
    static REGISTRY: OnceLock<RwLock<RegistryState>> = OnceLock::new();
    REGISTRY.get_or_init(|| RwLock::new(RegistryState::new()))
}

#[inline]
pub fn normalize_id(id: &str) -> String {
    id.trim().to_ascii_lowercase()
}

#[inline]
pub fn normalize_ext(ext: &str) -> String {
    ext.trim().trim_start_matches('.').to_ascii_lowercase()
}

pub fn get_language(id: &str) -> Option<Arc<CompiledLanguage>> {
    let key = normalize_id(id);
    if key.is_empty() || key == "plaintext" {
        return None;
    }

    {
        let guard = registry().read().ok()?;
        if let Some(compiled) = guard.languages.get(&key) {
            return Some(Arc::clone(compiled));
        }
        if guard.disabled_builtins.contains(&key) {
            return None;
        }
    }

    let def = BUILTIN_LANGUAGES.iter().find(|d| d.id == key)?;
    let mut guard = registry().write().ok()?;
    if let Some(compiled) = guard.languages.get(&key) {
        return Some(Arc::clone(compiled));
    }
    if guard.disabled_builtins.contains(&key) {
        return None;
    }
    let compiled = Arc::new(
        CompiledLanguage::compile(key.clone(), (def.lang_fn)(), def.query, None).ok()?,
    );
    guard.languages.insert(key, Arc::clone(&compiled));
    Some(compiled)
}

/// Registers an external Tree-sitter grammar compiled as a shared library (`.so`).
pub fn register_external_language(
    id: &str,
    so_path: &str,
    symbol_name: &str,
    highlights_scm: &str,
    extensions: &[String],
) -> Result<(), String> {
    let key = normalize_id(id);
    if key.is_empty() || key == "plaintext" {
        return Err("Language id cannot be empty or 'plaintext'".to_string());
    }

    let lib = unsafe { Library::new(so_path) }
        .map_err(|e| format!("Failed to load '{so_path}' for '{key}': {e}"))?;
    let sym_cstr = format!("{symbol_name}\0");
    let language: Language = {
        let sym = unsafe {
            lib.get::<unsafe extern "C" fn() -> *const ()>(sym_cstr.as_bytes())
        }
        .map_err(|e| format!("Failed to resolve symbol '{symbol_name}' in '{so_path}': {e}"))?;
        unsafe { LanguageFn::from_raw(*sym) }.into()
    };

    let compiled = Arc::new(CompiledLanguage::compile(
        key.clone(),
        language,
        highlights_scm,
        Some(Arc::new(lib)),
    )?);

    let mut guard = registry()
        .write()
        .map_err(|_| "Language registry lock poisoned".to_string())?;
    guard.disabled_builtins.remove(&key);
    for ext in extensions {
        let norm_ext = normalize_ext(ext);
        if !norm_ext.is_empty() {
            guard.extensions.insert(norm_ext, key.clone());
        }
    }
    guard.languages.insert(key, compiled);
    Ok(())
}

/// Replaces the highlight query for an already-registered (or built-in) language.
pub fn override_highlights_query(id: &str, highlights_scm: &str) -> Result<(), String> {
    let existing = get_language(id)
        .ok_or_else(|| format!("Language '{id}' is not registered"))?;
    let updated = Arc::new(CompiledLanguage::compile(
        existing.id.clone(),
        existing.language.clone(),
        highlights_scm,
        existing._library.clone(),
    )?);

    let mut guard = registry()
        .write()
        .map_err(|_| "Language registry lock poisoned".to_string())?;
    guard.languages.insert(updated.id.clone(), updated);
    Ok(())
}

pub fn register_extension(ext: &str, language_id: &str) {
    let norm_ext = normalize_ext(ext);
    let norm_id = normalize_id(language_id);
    if norm_ext.is_empty() || norm_id.is_empty() {
        return;
    }
    if let Ok(mut guard) = registry().write() {
        guard.extensions.insert(norm_ext, norm_id);
    }
}

pub fn unregister_language(id: &str) {
    let key = normalize_id(id);
    if key.is_empty() {
        return;
    }
    if let Ok(mut guard) = registry().write() {
        guard.languages.remove(&key);
        guard.extensions.retain(|_, v| v != &key);
        if BUILTIN_LANGUAGES.iter().any(|d| d.id == key) {
            guard.disabled_builtins.insert(key);
        }
    }
}

pub fn resolve_extension(ext: &str) -> Option<String> {
    let norm_ext = normalize_ext(ext);
    let guard = registry().read().ok()?;
    guard.extensions.get(&norm_ext).cloned()
}

pub fn list_languages() -> Vec<String> {
    let Ok(guard) = registry().read() else {
        return Vec::new();
    };
    let mut ids: HashSet<String> = guard.languages.keys().cloned().collect();
    for def in BUILTIN_LANGUAGES {
        if !guard.disabled_builtins.contains(def.id) {
            ids.insert(def.id.to_string());
        }
    }
    let mut out: Vec<String> = ids.into_iter().collect();
    out.sort();
    out
}

/// Zero-copy `TextProvider` over `crop::Rope` so Tree-sitter predicates (`#eq?`, `#match?`, `#any-of?`)
/// read directly from rope chunks without copying the document.
struct RopeTextProvider<'a>(&'a Rope);

struct RopeChunkIter<'a> {
    chunks: crop::iter::Chunks<'a>,
}

impl<'a> Iterator for RopeChunkIter<'a> {
    type Item = &'a [u8];

    #[inline]
    fn next(&mut self) -> Option<Self::Item> {
        self.chunks.next().map(str::as_bytes)
    }
}

impl<'a> TextProvider<&'a [u8]> for RopeTextProvider<'a> {
    type I = RopeChunkIter<'a>;

    #[inline]
    fn text(&mut self, node: Node) -> Self::I {
        let range = node.byte_range();
        let end = range.end.min(self.0.byte_len());
        let start = range.start.min(end);
        RopeChunkIter {
            chunks: self.0.byte_slice(start..end).chunks(),
        }
    }
}

#[inline]
pub fn point_at_byte(rope: &Rope, byte: usize) -> Point {
    let b = byte.min(rope.byte_len());
    let row = rope.line_of_byte(b);
    let col = b - rope.byte_of_line(row);
    Point { row, column: col }
}

/// Pairs a `Tree` with the `CompiledLanguage` it was parsed with so dynamically loaded `.so`
/// libraries remain valid for as long as the `Tree` exists.
pub struct OwnedTree {
    pub tree: Tree,
    pub compiled: Arc<CompiledLanguage>,
}

pub fn parse_rope(
    parser: &mut Parser,
    rope: &Rope,
    compiled: &Arc<CompiledLanguage>,
    old_tree: Option<&Tree>,
) -> Option<OwnedTree> {
    parser.set_language(&compiled.language).ok()?;
    let len = rope.byte_len();
    let tree = parser.parse_with_options(
        &mut |byte_offset, _point| {
            if byte_offset >= len {
                &[] as &[u8]
            } else {
                rope.byte_slice(byte_offset..)
                    .chunks()
                    .next()
                    .map_or(&[] as &[u8], str::as_bytes)
            }
        },
        old_tree,
        None,
    )?;
    Some(OwnedTree {
        tree,
        compiled: Arc::clone(compiled),
    })
}

#[derive(Clone, Copy)]
struct LineMeta {
    byte_start: usize,
    byte_end: usize,
    u16_start: usize,
    is_ascii: bool,
}

#[derive(Clone, Copy)]
struct Span {
    start: usize,
    end: usize,
    line: i32,
    style: StyleId,
}

pub struct SyntaxEngine {
    pub language_id: String,
    pub compiled: Option<Arc<CompiledLanguage>>,
    parser: Parser,
    pub owned_tree: Option<OwnedTree>,
    cursor: QueryCursor,
}

impl SyntaxEngine {
    pub fn new(language_id: &str) -> Self {
        let norm = normalize_id(language_id);
        let compiled = get_language(&norm);
        Self {
            language_id: norm,
            compiled,
            parser: Parser::new(),
            owned_tree: None,
            cursor: QueryCursor::new(),
        }
    }

    pub fn set_language(&mut self, language_id: &str) {
        let norm = normalize_id(language_id);
        self.language_id = norm.clone();
        self.compiled = get_language(&norm);
        self.owned_tree = None;
    }

    #[inline]
    pub fn has_native_grammar(&self) -> bool {
        self.compiled.is_some()
    }

    pub fn parse_full(&mut self, rope: &Rope) {
        let Some(ref compiled) = self.compiled else {
            self.owned_tree = None;
            return;
        };
        self.owned_tree = parse_rope(&mut self.parser, rope, compiled, None);
    }

    pub fn attach_tree(&mut self, owned: OwnedTree) {
        if owned.compiled.id == self.language_id {
            self.compiled = Some(Arc::clone(&owned.compiled));
            self.owned_tree = Some(owned);
        }
    }

    /// Incrementally updates the syntax tree after an edit and returns the inclusive dirty line range
    /// `(dirty_start_line, dirty_end_line)` affected by syntax changes (e.g. opening `/*`).
    pub fn apply_edit(&mut self, rope: &Rope, edit: InputEdit) -> (usize, usize) {
        let mut dirty_lo = edit.start_position.row;
        let mut dirty_hi = edit.new_end_position.row;

        let Some(ref compiled) = self.compiled else {
            self.owned_tree = None;
            return (dirty_lo, dirty_hi);
        };

        let Some(mut old_owned) = self.owned_tree.take() else {
            self.parse_full(rope);
            return (0, rope.line_len());
        };

        // If the language definition / query was overridden since last parse, do a clean re-parse.
        if !Arc::ptr_eq(&old_owned.compiled, compiled) {
            self.parse_full(rope);
            return (0, rope.line_len());
        }

        old_owned.tree.edit(&edit);

        let new_owned = parse_rope(&mut self.parser, rope, compiled, Some(&old_owned.tree));
        if let Some(ref nt) = new_owned {
            for r in old_owned.tree.changed_ranges(&nt.tree) {
                dirty_lo = dirty_lo.min(r.start_point.row);
                dirty_hi = dirty_hi.max(r.end_point.row);
            }
        }
        self.owned_tree = new_owned;
        (dirty_lo, dirty_hi)
    }

    /// Queries highlights for lines `[start_line, end_line)` and returns a flat `Vec<i32>` of
    /// 4-tuples: `[line, colStartUtf16, colEndUtf16, styleId, ...]`.
    /// Lock-free on the draw path: reads the `Arc<CompiledLanguage>` cached on `self`.
    pub fn highlight_lines(&mut self, rope: &Rope, start_line: usize, end_line: usize) -> Vec<i32> {
        let Some(ref owned) = self.owned_tree else {
            return Vec::new();
        };
        let compiled = &owned.compiled;
        let tree = &owned.tree;

        let total_lines = rope.line_len().max(1);
        let s_line = start_line.min(total_lines);
        let e_line = end_line.min(total_lines).max(s_line);
        if s_line >= e_line {
            return Vec::new();
        }

        let range_start_byte = rope.byte_of_line(s_line);
        let range_end_byte = if e_line < rope.line_len() {
            rope.byte_of_line(e_line)
        } else {
            rope.byte_len()
        };
        if range_start_byte >= range_end_byte {
            return Vec::new();
        }

        // Precompute per-line offsets once so ASCII lines convert byte -> UTF-16 in O(1).
        let line_count = e_line - s_line;
        let mut lines_meta = Vec::with_capacity(line_count);
        for i in s_line..e_line {
            let b_start = rope.byte_of_line(i);
            let b_len = if i < rope.line_len() {
                rope.line(i).byte_len()
            } else {
                0
            };
            let b_end = b_start + b_len;
            let u16_start = rope.utf16_code_unit_of_byte(b_start);
            let u16_end = rope.utf16_code_unit_of_byte(b_end);
            lines_meta.push(LineMeta {
                byte_start: b_start,
                byte_end: b_end,
                u16_start,
                is_ascii: (b_end - b_start) == (u16_end - u16_start),
            });
        }

        self.cursor.set_byte_range(range_start_byte..range_end_byte);

        let mut spans: Vec<Span> = Vec::with_capacity(line_count * 6);
        let mut captures = self.cursor.captures(
            &compiled.query,
            tree.root_node(),
            RopeTextProvider(rope),
        );

        while let Some((m, capture_idx)) = captures.next() {
            let cap = m.captures()[*capture_idx];
            let style = compiled.capture_styles[cap.index as usize];
            if style == StyleId::Plain {
                continue;
            }

            let r: Range<usize> = cap.node.byte_range();
            let cap_start = r.start.max(range_start_byte);
            let cap_end = r.end.min(range_end_byte);
            if cap_start >= cap_end {
                continue;
            }

            let first_l = rope.line_of_byte(cap_start).max(s_line);
            let last_l = rope
                .line_of_byte(cap_end.saturating_sub(1))
                .min(e_line - 1);

            for l in first_l..=last_l {
                let meta = lines_meta[l - s_line];
                let seg_start = cap_start.max(meta.byte_start);
                let seg_end = cap_end.min(meta.byte_end);
                if seg_start < seg_end {
                    spans.push(Span {
                        start: seg_start,
                        end: seg_end,
                        line: l as i32,
                        style,
                    });
                }
            }
        }

        if spans.is_empty() {
            return Vec::new();
        }

        spans.sort_unstable_by(|a, b| {
            a.line
                .cmp(&b.line)
                .then_with(|| a.start.cmp(&b.start))
                .then_with(|| b.end.cmp(&a.end))
                .then_with(|| a.style.priority().cmp(&b.style.priority()))
        });

        let mut out = Vec::with_capacity(spans.len() * 4);
        let mut idx = 0;
        while idx < spans.len() {
            let mut best = spans[idx];
            while idx + 1 < spans.len()
                && spans[idx + 1].line == best.line
                && spans[idx + 1].start == best.start
                && spans[idx + 1].end == best.end
            {
                idx += 1;
                best = spans[idx];
            }
            let meta = lines_meta[(best.line as usize) - s_line];
            let col_start = byte_to_u16_col(rope, meta, best.start);
            let col_end = byte_to_u16_col(rope, meta, best.end);
            if col_start < col_end {
                out.push(best.line);
                out.push(col_start);
                out.push(col_end);
                out.push(best.style as i32);
            }
            idx += 1;
        }

        out
    }
}

#[inline]
fn byte_to_u16_col(rope: &Rope, meta: LineMeta, byte: usize) -> i32 {
    if meta.is_ascii {
        (byte - meta.byte_start) as i32
    } else {
        (rope.utf16_code_unit_of_byte(byte) - meta.u16_start) as i32
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn all_builtin_queries_compile_and_resolve() {
        for id in ["kotlin", "rust", "java", "json", "javascript", "python"] {
            assert!(get_language(id).is_some(), "Failed to compile '{id}'");
        }
        assert!(get_language("plaintext").is_none());
        assert_eq!(resolve_extension(".KTS").as_deref(), Some("kotlin"));
        assert_eq!(resolve_extension("rs").as_deref(), Some("rust"));
        assert!(list_languages().contains(&"kotlin".to_string()));
    }

    #[test]
    fn kotlin_incremental_edit_and_unicode_highlights() {
        let code = "fun greet(name: String) {\n    val s = \"🚀\\n$name\"\n}\n";
        let mut rope = Rope::from(code);
        let mut engine = SyntaxEngine::new("kotlin");
        engine.parse_full(&rope);

        let spans = engine.highlight_lines(&rope, 0, 3);
        assert!(!spans.is_empty());

        let has_val_kw = spans
            .as_chunks::<4>()
            .0
            .iter()
            .any(|c| c[0] == 1 && c[1] == 4 && c[2] == 7 && c[3] == StyleId::Keyword as i32);
        assert!(has_val_kw, "Expected 'val' keyword on line 1: {spans:?}");

        let start_b = 0;
        let old_end_b = 0;
        let new_end_b = 2;
        let start_pt = point_at_byte(&rope, start_b);
        let old_end_pt = point_at_byte(&rope, old_end_b);
        rope.replace(0..0, "/*");
        let new_end_pt = point_at_byte(&rope, new_end_b);
        let (dirty_lo, dirty_hi) = engine.apply_edit(
            &rope,
            InputEdit {
                start_byte: start_b,
                old_end_byte: old_end_b,
                new_end_byte: new_end_b,
                start_position: start_pt,
                old_end_position: old_end_pt,
                new_end_position: new_end_pt,
            },
        );
        assert_eq!(dirty_lo, 0);
        assert!(dirty_hi >= 1);
    }

    #[test]
    fn query_override_and_custom_extension() {
        register_extension("gradle.kts", "kotlin");
        assert_eq!(resolve_extension("gradle.kts").as_deref(), Some("kotlin"));

        override_highlights_query("json", "(string) @string").unwrap();
        let mut engine = SyntaxEngine::new("json");
        let rope = Rope::from("{\"k\": 123}");
        engine.parse_full(&rope);
        let spans = engine.highlight_lines(&rope, 0, 1);
        assert_eq!(spans, vec![0, 1, 4, StyleId::String as i32]);

        // Restore default JSON query so other tests aren't affected.
        override_highlights_query("json", tree_sitter_json::HIGHLIGHTS_QUERY).unwrap();
    }
}
