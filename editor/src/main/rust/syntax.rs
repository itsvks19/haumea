use std::collections::{HashMap, HashSet};
use std::ops::{ControlFlow, Range};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, OnceLock, RwLock};
use std::time::{Duration, Instant};

use crop::Rope;
use libloading::Library;
use tree_sitter::{
    InputEdit, LANGUAGE_VERSION, Language, MIN_COMPATIBLE_LANGUAGE_VERSION, Node, ParseOptions, Parser, Point, Query, QueryCursor, StreamingIterator,
    TextProvider, Tree,
};
use tree_sitter_language::LanguageFn;

/// Must match `StyleId` in `StyleId.kt`.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(i32)]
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

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum FoldKind {
    Region = 0,
    Comment = 1,
    Imports = 2,
}

/// Must match `DocumentSymbolKind` in `DocumentSymbolKind.kt`
#[allow(dead_code)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum SymbolKind {
    File = 0,
    Module = 1,
    Class = 2,
    Struct = 3,
    Interface = 4,
    Trait = 5,
    Enum = 6,
    Impl = 7,
    Function = 8,
    Method = 9,
    Property = 10,
    Field = 11,
    Constant = 12,
    Variable = 13,
    Constructor = 14,
    Object = 15,
    Namespace = 16,
    Section = 17,
}

impl SymbolKind {
    #[inline]
    const fn is_container(self) -> bool {
        matches!(
            self,
            Self::Class | Self::Struct | Self::Interface | Self::Trait | Self::Enum | Self::Impl | Self::Object | Self::Module | Self::Namespace
        )
    }
}

/// Document outline symbol or breadcrumb entry extracted from the Tree-sitter CST
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DocumentSymbol {
    pub name: String,
    pub kind: SymbolKind,
    pub depth: i32,
    pub start_line: i32,
    pub end_line: i32,
    pub selection_line: i32,
    pub selection_col_utf16: i32,
}

impl DocumentSymbol {
    /// `kind\tdepth\tstartLine\tendLine\tselectionLine\tselectionColUtf16\tname`.
    pub fn to_tsv_row(&self) -> String {
        format!(
            "{}\t{}\t{}\t{}\t{}\t{}\t{}",
            self.kind as i32, self.depth, self.start_line, self.end_line, self.selection_line, self.selection_col_utf16, self.name
        )
    }
}

/// Single highlighted token span on a line (UTF-16 columns)
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(C)]
pub struct HighlightSpan {
    pub line: i32,
    pub column_start: i32,
    pub column_end: i32,
    pub style: StyleId,
}

/// Single structural fold range (0-based inclusive line indices)
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(C)]
pub struct FoldRange {
    pub start_line: i32,
    pub end_line: i32,
    pub kind: FoldKind,
}

/// Inclusive 0-based line range returned by incremental edits.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct LineRange {
    pub start: usize,
    pub end: usize,
}

const _: () = {
    assert!(size_of::<HighlightSpan>() == 4 * size_of::<i32>());
    assert!(align_of::<HighlightSpan>() == align_of::<i32>());
    assert!(size_of::<FoldRange>() == 3 * size_of::<i32>());
    assert!(align_of::<FoldRange>() == align_of::<i32>());
};

#[inline]
pub fn highlight_spans_as_i32(spans: &[HighlightSpan]) -> &[i32] {
    unsafe { std::slice::from_raw_parts(spans.as_ptr().cast::<i32>(), spans.len() * 4) }
}

#[inline]
pub fn fold_ranges_as_i32(ranges: &[FoldRange]) -> &[i32] {
    unsafe { std::slice::from_raw_parts(ranges.as_ptr().cast::<i32>(), ranges.len() * 3) }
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
                "keyword" | "conditional" | "repeat" | "exception" | "include" | "storageclass" => Self::Keyword,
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

// field order matters: queries must drop before `_library` so `TSQuery` never outlives `dlopen`
pub struct CompiledLanguage {
    pub id: String,
    pub language: Language,
    pub query: Query,
    pub capture_styles: Vec<StyleId>,
    pub highlights_scm: String,
    pub injections_query: Option<Query>,
    pub injection_content_capture: Option<u32>,
    pub injection_language_capture: Option<u32>,
    pub injections_scm: Option<String>,
    pub indents_query: Option<Query>,
    pub indent_begin_capture: Option<u32>,
    pub indent_branch_capture: Option<u32>,
    pub indent_dedent_capture: Option<u32>,
    pub indent_ignore_capture: Option<u32>,
    pub indents_scm: Option<String>,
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
        injections_scm: Option<&str>,
        indents_scm: Option<&str>,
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
        let query = Query::new(&language, highlights_scm).map_err(|e| format!("Invalid highlight query for '{id}': {e}"))?;
        let capture_styles = query.capture_names().iter().map(|name| StyleId::from_capture_name(name)).collect();
        let (injections_query, injection_content_capture, injection_language_capture, owned_inj_scm) =
            match injections_scm.filter(|s| !s.trim().is_empty()) {
                Some(scm) => {
                    let iq = Query::new(&language, scm).map_err(|e| format!("Invalid injections query for '{id}': {e}"))?;
                    let content_cap = iq.capture_index_for_name("injection.content");
                    let lang_cap = iq.capture_index_for_name("injection.language");
                    (Some(iq), content_cap, lang_cap, Some(scm.to_string()))
                }
                None => (None, None, None, None),
            };
        let (indents_query, indent_begin_capture, indent_branch_capture, indent_dedent_capture, indent_ignore_capture, owned_ind_scm) =
            match indents_scm.filter(|s| !s.trim().is_empty()) {
                Some(scm) => {
                    let q = Query::new(&language, scm).map_err(|e| format!("Invalid indents query for '{id}': {e}"))?;
                    let begin_cap = q.capture_index_for_name("indent.begin");
                    let branch_cap = q.capture_index_for_name("indent.branch");
                    let dedent_cap = q.capture_index_for_name("indent.dedent");
                    let ignore_cap = q.capture_index_for_name("indent.ignore");
                    (Some(q), begin_cap, branch_cap, dedent_cap, ignore_cap, Some(scm.to_string()))
                }
                None => (None, None, None, None, None, None),
            };
        Ok(Self {
            id,
            language,
            query,
            capture_styles,
            highlights_scm: highlights_scm.to_string(),
            injections_query,
            injection_content_capture,
            injection_language_capture,
            injections_scm: owned_inj_scm,
            indents_query,
            indent_begin_capture,
            indent_branch_capture,
            indent_dedent_capture,
            indent_ignore_capture,
            indents_scm: owned_ind_scm,
            _library: library,
        })
    }
}

struct BuiltinDef {
    id: &'static str,
    extensions: &'static [&'static str],
    lang_fn: fn() -> Language,
    query: &'static str,
    injections: Option<&'static str>,
    indents: Option<&'static str>,
}

const BUILTIN_LANGUAGES: &[BuiltinDef] = &[
    BuiltinDef {
        id: "kotlin",
        extensions: &["kt", "kts"],
        lang_fn: || tree_sitter_kotlin_ng::LANGUAGE.into(),
        query: include_str!("queries/kotlin_highlights.scm"),
        injections: None,
        indents: Some(include_str!("queries/kotlin_indents.scm")),
    },
    BuiltinDef {
        id: "rust",
        extensions: &["rs"],
        lang_fn: || tree_sitter_rust::LANGUAGE.into(),
        query: tree_sitter_rust::HIGHLIGHTS_QUERY,
        injections: Some(tree_sitter_rust::INJECTIONS_QUERY),
        indents: Some(include_str!("queries/rust_indents.scm")),
    },
    BuiltinDef {
        id: "java",
        extensions: &["java"],
        lang_fn: || tree_sitter_java::LANGUAGE.into(),
        query: tree_sitter_java::HIGHLIGHTS_QUERY,
        injections: None,
        indents: Some(include_str!("queries/java_indents.scm")),
    },
    BuiltinDef {
        id: "json",
        extensions: &["json", "jsonc"],
        lang_fn: || tree_sitter_json::LANGUAGE.into(),
        query: tree_sitter_json::HIGHLIGHTS_QUERY,
        injections: None,
        indents: Some(include_str!("queries/json_indents.scm")),
    },
    BuiltinDef {
        id: "javascript",
        extensions: &["js", "mjs", "cjs", "jsx"],
        lang_fn: || tree_sitter_javascript::LANGUAGE.into(),
        query: tree_sitter_javascript::HIGHLIGHT_QUERY,
        injections: Some(tree_sitter_javascript::INJECTIONS_QUERY),
        indents: Some(include_str!("queries/javascript_indents.scm")),
    },
    BuiltinDef {
        id: "python",
        extensions: &["py", "pyi"],
        lang_fn: || tree_sitter_python::LANGUAGE.into(),
        query: tree_sitter_python::HIGHLIGHTS_QUERY,
        injections: None,
        indents: Some(include_str!("queries/python_indents.scm")),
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
    let compiled = Arc::new(CompiledLanguage::compile(key.clone(), (def.lang_fn)(), def.query, def.injections, def.indents, None).ok()?);
    guard.languages.insert(key, Arc::clone(&compiled));
    Some(compiled)
}

/// Registers an external Tree-sitter grammar compiled as a shared library (`.so`).
pub fn register_external_language(id: &str, so_path: &str, symbol_name: &str, highlights_scm: &str, extensions: &[String]) -> Result<(), String> {
    let key = normalize_id(id);
    if key.is_empty() || key == "plaintext" {
        return Err("Language id cannot be empty or 'plaintext'".to_string());
    }

    let lib = unsafe { Library::new(so_path) }.map_err(|e| format!("Failed to load '{so_path}' for '{key}': {e}"))?;
    let sym_cstr = format!("{symbol_name}\0");
    let language: Language = {
        let sym = unsafe { lib.get::<unsafe extern "C" fn() -> *const ()>(sym_cstr.as_bytes()) }
            .map_err(|e| format!("Failed to resolve symbol '{symbol_name}' in '{so_path}': {e}"))?;
        unsafe { LanguageFn::from_raw(*sym) }.into()
    };

    let compiled = Arc::new(CompiledLanguage::compile(
        key.clone(),
        language,
        highlights_scm,
        None,
        None,
        Some(Arc::new(lib)),
    )?);

    let mut guard = registry().write().map_err(|_| "Language registry lock poisoned".to_string())?;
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

/// Registers an external Tree-sitter grammar from a raw `*const TSLanguage` pointer
/// (e.g. from another C/JNI grammar loader).
///
/// The pointer is copied via `ts_language_copy` so dropping the returned `Language`
/// will not prematurely free a caller-owned language handle. The caller remains
/// responsible for keeping the backing shared library loaded and passing a valid pointer.
///
/// # Safety
/// `lang_ptr` must be a non-null, valid pointer to a `TSLanguage` struct compatible with
/// this crate's Tree-sitter runtime ABI.
pub unsafe fn register_external_language_ptr(
    id: &str,
    lang_ptr: *const tree_sitter::ffi::TSLanguage,
    highlights_scm: &str,
    extensions: &[String],
) -> Result<(), String> {
    let key = normalize_id(id);
    if key.is_empty() || key == "plaintext" {
        return Err("Language id cannot be empty or 'plaintext'".to_string());
    }
    if lang_ptr.is_null() {
        return Err(format!("TSLanguage pointer for '{key}' cannot be null"));
    }

    let copied = unsafe { tree_sitter::ffi::ts_language_copy(lang_ptr) };
    if copied.is_null() {
        return Err(format!("ts_language_copy returned null for '{key}'"));
    }
    let language = unsafe { Language::from_raw(copied) };

    let compiled = Arc::new(CompiledLanguage::compile(key.clone(), language, highlights_scm, None, None, None)?);

    let mut guard = registry().write().map_err(|_| "Language registry lock poisoned".to_string())?;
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
    let existing = get_language(id).ok_or_else(|| format!("Language '{id}' is not registered"))?;
    let updated = Arc::new(CompiledLanguage::compile(
        existing.id.clone(),
        existing.language.clone(),
        highlights_scm,
        existing.injections_scm.as_deref(),
        existing.indents_scm.as_deref(),
        existing._library.clone(),
    )?);

    let mut guard = registry().write().map_err(|_| "Language registry lock poisoned".to_string())?;
    guard.languages.insert(updated.id.clone(), updated);
    Ok(())
}

/// Sets or clears the Tree-sitter `injections.scm` query for an already-registered language.
pub fn override_injections_query(id: &str, injections_scm: &str) -> Result<(), String> {
    let existing = get_language(id).ok_or_else(|| format!("Language '{id}' is not registered"))?;
    let inj_opt = if injections_scm.trim().is_empty() { None } else { Some(injections_scm) };
    let updated = Arc::new(CompiledLanguage::compile(
        existing.id.clone(),
        existing.language.clone(),
        &existing.highlights_scm,
        inj_opt,
        existing.indents_scm.as_deref(),
        existing._library.clone(),
    )?);

    let mut guard = registry().write().map_err(|_| "Language registry lock poisoned".to_string())?;
    guard.languages.insert(updated.id.clone(), updated);
    Ok(())
}

/// Sets or clears the Tree-sitter `indents.scm` query for an already-registered language.
pub fn override_indents_query(id: &str, indents_scm: &str) -> Result<(), String> {
    let existing = get_language(id).ok_or_else(|| format!("Language '{id}' is not registered"))?;
    let ind_opt = if indents_scm.trim().is_empty() { None } else { Some(indents_scm) };
    let updated = Arc::new(CompiledLanguage::compile(
        existing.id.clone(),
        existing.language.clone(),
        &existing.highlights_scm,
        existing.injections_scm.as_deref(),
        ind_opt,
        existing._library.clone(),
    )?);

    let mut guard = registry().write().map_err(|_| "Language registry lock poisoned".to_string())?;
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
#[derive(Clone)]
pub struct OwnedTree {
    pub tree: Tree,
    pub compiled: Arc<CompiledLanguage>,
    pub parsed_byte_len: usize,
}

/// Synchronous incremental-parse time budget on the UI thread before falling back to async parse.
/// Normal nested edits usually finish in ~0.1–0.5 ms, 8 ms avoids spurious aborts during GC/CPU
/// spikes or rapid deletes while still protecting against pathological multi-frame stalls.
pub const SYNC_PARSE_BUDGET: Duration = Duration::from_millis(8);

#[derive(Clone, Copy, PartialEq, Eq)]
struct LeafSnapshot {
    kind_id: u16,
    start_byte: usize,
    end_byte: usize,
    parent: Option<(u16, usize, usize)>,
}

#[inline]
fn leaf_containing_edit(tree: &Tree, start_byte: usize, end_byte: usize) -> Option<LeafSnapshot> {
    let node = tree.root_node().named_descendant_for_byte_range(start_byte, end_byte)?;
    if node.child_count() != 0 || node.is_error() || node.has_error() {
        return None;
    }
    if !(start_byte > node.start_byte() && end_byte < node.end_byte()) {
        return None;
    }
    let parent = node.parent().map(|p| (p.kind_id(), p.start_byte(), p.end_byte()));
    Some(LeafSnapshot {
        kind_id: node.kind_id(),
        start_byte: node.start_byte(),
        end_byte: node.end_byte(),
        parent,
    })
}

pub fn parse_rope(parser: &mut Parser, rope: &Rope, compiled: &Arc<CompiledLanguage>, old_tree: Option<&Tree>) -> Option<OwnedTree> {
    parse_rope_with_options(parser, rope, compiled, old_tree, None, None)
}

pub fn parse_rope_with_budget(
    parser: &mut Parser,
    rope: &Rope,
    compiled: &Arc<CompiledLanguage>,
    old_tree: Option<&Tree>,
    budget: Option<Duration>,
) -> Option<OwnedTree> {
    parse_rope_with_options(parser, rope, compiled, old_tree, budget, None)
}

pub fn parse_rope_with_options(
    parser: &mut Parser,
    rope: &Rope,
    compiled: &Arc<CompiledLanguage>,
    old_tree: Option<&Tree>,
    budget: Option<Duration>,
    cancel: Option<&AtomicBool>,
) -> Option<OwnedTree> {
    if cancel.is_some_and(|c| c.load(Ordering::Relaxed)) {
        return None;
    }
    let need_set = parser.language().is_none_or(|l| *l != compiled.language);
    if need_set {
        parser.set_language(&compiled.language).ok()?;
    }
    let len = rope.byte_len();
    let mut read = |byte_offset: usize, _point: Point| {
        if byte_offset >= len {
            &[] as &[u8]
        } else {
            rope.byte_slice(byte_offset..).chunks().next().map_or(&[] as &[u8], str::as_bytes)
        }
    };
    let tree = if budget.is_some() || cancel.is_some() {
        let start = Instant::now();
        let mut checks = 0u32;
        let mut progress = |_state: &tree_sitter::ParseState| {
            checks = checks.wrapping_add(1);
            if cancel.is_some_and(|c| c.load(Ordering::Relaxed)) {
                return ControlFlow::Break(());
            }
            if let Some(max_dur) = budget
                && checks.is_multiple_of(8)
                && start.elapsed() >= max_dur
            {
                ControlFlow::Break(())
            } else {
                ControlFlow::Continue(())
            }
        };
        let opts = ParseOptions::new().progress_callback(&mut progress);
        match parser.parse_with_options(&mut read, old_tree, Some(opts)) {
            Some(t) => t,
            None => {
                // clear paused parse state left behind when progress_callback aborts a parse
                parser.reset();
                return None;
            }
        }
    } else {
        match parser.parse_with_options(&mut read, old_tree, None) {
            Some(t) => t,
            None => {
                parser.reset();
                return None;
            }
        }
    };
    Some(OwnedTree {
        tree,
        compiled: Arc::clone(compiled),
        parsed_byte_len: len,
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
    layer: u8,
    style: StyleId,
}

const MAX_INJECTION_DEPTH: u8 = 2;
const INJECTION_PARSE_BUDGET: Duration = Duration::from_millis(3);

fn resolve_injection_language(raw_name: &str) -> Option<Arc<CompiledLanguage>> {
    let norm = normalize_id(raw_name);
    if norm.is_empty() || norm == "plaintext" {
        return None;
    }
    if let Some(lang) = get_language(&norm) {
        return Some(lang);
    }
    if let Some(ext_id) = resolve_extension(&norm) {
        return get_language(&ext_id);
    }
    None
}

fn node_range_excluding_children(node: Node, include_children: bool) -> Vec<tree_sitter::Range> {
    let outer = node.range();
    if include_children || node.named_child_count() == 0 {
        return vec![outer];
    }
    let mut out = Vec::new();
    let mut cur_byte = outer.start_byte;
    let mut cur_point = outer.start_point;
    let mut cursor = node.walk();
    for child in node.named_children(&mut cursor) {
        let cr = child.range();
        if cr.start_byte > cur_byte {
            out.push(tree_sitter::Range {
                start_byte: cur_byte,
                end_byte: cr.start_byte,
                start_point: cur_point,
                end_point: cr.start_point,
            });
        }
        cur_byte = cur_byte.max(cr.end_byte);
        if cr.end_byte >= cur_byte {
            cur_point = cr.end_point;
        }
    }
    if outer.end_byte > cur_byte {
        out.push(tree_sitter::Range {
            start_byte: cur_byte,
            end_byte: outer.end_byte,
            start_point: cur_point,
            end_point: outer.end_point,
        });
    }
    out
}

fn normalize_included_ranges(mut ranges: Vec<tree_sitter::Range>, rope_len: usize) -> Vec<tree_sitter::Range> {
    ranges.retain(|r| r.start_byte < r.end_byte && r.end_byte <= rope_len);
    ranges.sort_unstable_by_key(|r| (r.start_byte, r.end_byte));
    let mut merged: Vec<tree_sitter::Range> = Vec::with_capacity(ranges.len());
    for r in ranges {
        if let Some(last) = merged.last_mut()
            && r.start_byte <= last.end_byte
        {
            if r.end_byte > last.end_byte {
                last.end_byte = r.end_byte;
                last.end_point = r.end_point;
            }
            continue;
        }
        merged.push(r);
    }
    merged
}

#[allow(clippy::too_many_arguments)]
fn collect_spans_recursive(
    cursor: &mut QueryCursor,
    rope: &Rope,
    tree: &Tree,
    compiled: &CompiledLanguage,
    lines_meta: &[LineMeta],
    s_line: usize,
    e_line: usize,
    range_start_byte: usize,
    range_end_byte: usize,
    layer: u8,
    spans: &mut Vec<Span>,
) {
    let line_count = lines_meta.len();
    cursor.set_byte_range(range_start_byte..range_end_byte);
    let mut captures = cursor.captures(&compiled.query, tree.root_node(), RopeTextProvider(rope));

    let mut hint_line = 0usize;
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

        let start_idx = if hint_line < line_count && cap_start >= lines_meta[hint_line].byte_start && cap_start < lines_meta[hint_line].byte_end {
            hint_line
        } else if hint_line + 1 < line_count && cap_start >= lines_meta[hint_line + 1].byte_start && cap_start < lines_meta[hint_line + 1].byte_end {
            hint_line + 1
        } else {
            let abs_l = rope.line_of_byte(cap_start).clamp(s_line, e_line - 1);
            abs_l - s_line
        };
        hint_line = start_idx;

        let end_byte_inc = cap_end - 1;
        let end_idx = if end_byte_inc < lines_meta[start_idx].byte_end {
            start_idx
        } else {
            let abs_l = rope.line_of_byte(end_byte_inc).clamp(s_line + start_idx, e_line - 1);
            abs_l - s_line
        };

        for (offset, &meta) in lines_meta[start_idx..=end_idx].iter().enumerate() {
            let seg_start = cap_start.max(meta.byte_start);
            let seg_end = cap_end.min(meta.byte_end);
            if seg_start < seg_end {
                spans.push(Span {
                    start: seg_start,
                    end: seg_end,
                    line: (s_line + start_idx + offset) as i32,
                    layer,
                    style,
                });
            }
        }
    }

    if layer >= MAX_INJECTION_DEPTH {
        return;
    }
    let Some(ref inj_query) = compiled.injections_query else {
        return;
    };
    let Some(content_idx) = compiled.injection_content_capture else {
        return;
    };
    let lang_idx = compiled.injection_language_capture;
    let rope_len = rope.byte_len();
    let root_range = tree.root_node().byte_range();

    let mut inj_cursor = QueryCursor::new();
    inj_cursor.set_byte_range(range_start_byte..range_end_byte);
    let mut matches = inj_cursor.matches(inj_query, tree.root_node(), RopeTextProvider(rope));

    let mut combined_groups: HashMap<(usize, String), Vec<tree_sitter::Range>> = HashMap::new();
    let mut standalone_tasks: Vec<(Arc<CompiledLanguage>, Vec<tree_sitter::Range>)> = Vec::new();

    while let Some(m) = matches.next() {
        let mut static_lang: Option<&str> = None;
        let mut include_children = false;
        let mut combined = false;
        for prop in inj_query.property_settings(m.pattern_index) {
            match prop.key.as_ref() {
                "injection.language" => static_lang = prop.value.as_deref(),
                "injection.include-children" => include_children = true,
                "injection.combined" => combined = true,
                _ => {}
            }
        }

        let mut lang_name = static_lang.map(str::to_string);
        if let Some(li) = lang_idx
            && let Some(cap) = m.captures().iter().find(|c| c.index == li)
        {
            let lr = cap.node.byte_range();
            let end = lr.end.min(rope_len);
            let start = lr.start.min(end);
            if end > start {
                lang_name = Some(rope.byte_slice(start..end).to_string());
            }
        }
        let Some(ref target_lang_name) = lang_name else {
            continue;
        };
        let Some(inj_compiled) = resolve_injection_language(target_lang_name) else {
            continue;
        };

        let mut ranges = Vec::new();
        for cap in m.captures() {
            if cap.index == content_idx {
                let cr = cap.node.byte_range();
                if inj_compiled.id == compiled.id && cr.start <= root_range.start && cr.end >= root_range.end {
                    continue;
                }
                ranges.extend(node_range_excluding_children(cap.node, include_children));
            }
        }
        if ranges.is_empty() {
            continue;
        }

        if combined {
            combined_groups
                .entry((m.pattern_index, inj_compiled.id.clone()))
                .or_default()
                .extend(ranges);
        } else {
            standalone_tasks.push((inj_compiled, ranges));
        }
    }

    for ((_, lang_id), ranges) in combined_groups {
        if let Some(inj_compiled) = resolve_injection_language(&lang_id) {
            standalone_tasks.push((inj_compiled, ranges));
        }
    }

    if standalone_tasks.is_empty() {
        return;
    }

    let mut inj_parser = Parser::new();
    let mut sub_cursor = QueryCursor::new();
    for (inj_compiled, raw_ranges) in standalone_tasks {
        let included = normalize_included_ranges(raw_ranges, rope_len);
        if included.is_empty() {
            continue;
        }
        if inj_parser.set_language(&inj_compiled.language).is_err() {
            continue;
        }
        if inj_parser.set_included_ranges(&included).is_err() {
            continue;
        }
        let sub_owned = parse_rope_with_budget(&mut inj_parser, rope, &inj_compiled, None, Some(INJECTION_PARSE_BUDGET));
        let _ = inj_parser.set_included_ranges(&[]);
        let Some(sub_tree) = sub_owned else {
            continue;
        };
        collect_spans_recursive(
            &mut sub_cursor,
            rope,
            &sub_tree.tree,
            &inj_compiled,
            lines_meta,
            s_line,
            e_line,
            range_start_byte,
            range_end_byte,
            layer + 1,
            spans,
        );
    }
}

/// Flattens potentially overlapping spans on a single line so higher-layer injections cleanly
/// override lower-layer outer tokens (e.g., `String`) without producing overlapping output spans
fn flatten_line_spans(line_spans: &[Span], out: &mut Vec<Span>) {
    if line_spans.is_empty() {
        return;
    }
    let has_layers = line_spans.iter().any(|s| s.layer > 0);
    if !has_layers {
        let mut idx = 0;
        while idx < line_spans.len() {
            let mut best = line_spans[idx];
            while idx + 1 < line_spans.len() && line_spans[idx + 1].start == best.start && line_spans[idx + 1].end == best.end {
                idx += 1;
                best = line_spans[idx];
            }
            out.push(best);
            idx += 1;
        }
        return;
    }

    // sweep-line resolution over unique sorted boundaries: O(k log k) per line when injections exist
    let mut bounds: Vec<usize> = Vec::with_capacity(line_spans.len() * 2);
    for s in line_spans {
        bounds.push(s.start);
        bounds.push(s.end);
    }
    bounds.sort_unstable();
    bounds.dedup();
    for pair in bounds.windows(2) {
        let seg_s = pair[0];
        let seg_e = pair[1];
        if seg_s >= seg_e {
            continue;
        }
        let mut winner: Option<Span> = None;
        for &span in line_spans {
            if span.start <= seg_s && span.end >= seg_e {
                winner = match winner {
                    None => Some(span),
                    Some(prev) => {
                        let prev_key = (prev.layer, prev.start, usize::MAX - prev.end, prev.style.priority());
                        let cur_key = (span.layer, span.start, usize::MAX - span.end, span.style.priority());
                        if cur_key >= prev_key { Some(span) } else { Some(prev) }
                    }
                };
            }
        }
        if let Some(mut w) = winner {
            w.start = seg_s;
            w.end = seg_e;
            if let Some(last) = out.last_mut()
                && last.line == w.line
                && last.end == w.start
                && last.style == w.style
            {
                last.end = w.end;
            } else {
                out.push(w);
            }
        }
    }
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
        let normalized = normalize_id(language_id);
        let compiled = get_language(&normalized);
        Self {
            language_id: normalized,
            compiled,
            parser: Parser::new(),
            owned_tree: None,
            cursor: QueryCursor::new(),
        }
    }

    pub fn set_language(&mut self, language_id: &str) {
        let normalized = normalize_id(language_id);
        self.language_id = normalized.clone();
        self.compiled = get_language(&normalized);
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
    /// affected by syntax changes (e.g. opening `/*`), or `None` when parsing exceeded `budget`
    /// (caller should fall back to async full parse)
    pub fn apply_edit(&mut self, rope: &Rope, edit: InputEdit, budget: Option<Duration>) -> Option<LineRange> {
        let mut dirty_lo = edit.start_position.row;
        let mut dirty_hi = edit.new_end_position.row;

        let Some(ref compiled) = self.compiled else {
            self.owned_tree = None;
            return Some(LineRange {
                start: dirty_lo,
                end: dirty_hi,
            });
        };

        let Some(mut old_owned) = self.owned_tree.take() else {
            self.owned_tree = parse_rope_with_budget(&mut self.parser, rope, compiled, None, budget);
            return self.owned_tree.as_ref().map(|_| LineRange {
                start: 0,
                end: rope.line_len(),
            });
        };

        // if the language definition / query was overridden since last parse, do a clean re-parse
        if !Arc::ptr_eq(&old_owned.compiled, compiled) {
            self.parse_full(rope);
            return Some(LineRange {
                start: 0,
                end: rope.line_len(),
            });
        }

        old_owned.tree.edit(&edit);
        let edit_start = Instant::now();

        let single_line = edit.start_position.row == edit.old_end_position.row && edit.start_position.row == edit.new_end_position.row;
        let old_leaf = if single_line {
            leaf_containing_edit(&old_owned.tree, edit.start_byte, edit.new_end_byte)
        } else {
            None
        };

        let Some(nt) = parse_rope_with_budget(&mut self.parser, rope, compiled, Some(&old_owned.tree), budget) else {
            // Preserve the edited tree with a sentinel length so highlights stay gated while
            // the async fallback can perform a fast incremental reparse instead of starting over.
            old_owned.parsed_byte_len = usize::MAX;
            self.owned_tree = Some(old_owned);
            return None;
        };

        // fast path: when a single-line edit stays strictly inside an unchanged leaf token
        // (same kind, byte range, and parent, with no errors), skip Tree-sitter's full dual-tree
        // `changed_ranges()` diff, which otherwise scans all siblings at the root
        let skip_diff = old_leaf.is_some() && leaf_containing_edit(&nt.tree, edit.start_byte, edit.new_end_byte) == old_leaf;
        if !skip_diff {
            if budget.is_some_and(|max_dur| edit_start.elapsed() >= max_dur) {
                dirty_lo = 0;
                dirty_hi = rope.line_len();
            } else {
                for r in old_owned.tree.changed_ranges(&nt.tree) {
                    dirty_lo = dirty_lo.min(r.start_point.row);
                    dirty_hi = dirty_hi.max(r.end_point.row);
                }
            }
        }
        self.owned_tree = Some(nt);
        Some(LineRange {
            start: dirty_lo,
            end: dirty_hi,
        })
    }

    /// Applies multiple non-overlapping `edits` (ordered from highest byte offset to lowest,
    /// matching the order applied to `rope`) to the existing syntax tree and performs a **single**
    /// incremental parse and `changed_ranges()` diff for the entire batch.
    pub fn apply_edits(&mut self, rope: &Rope, edits: &[InputEdit], budget: Option<Duration>) -> Option<LineRange> {
        if edits.is_empty() {
            return Some(LineRange { start: 0, end: 0 });
        }
        if edits.len() == 1 {
            return self.apply_edit(rope, edits[0], budget);
        }

        let mut dirty_lo = usize::MAX;
        let mut dirty_hi = 0usize;
        for edit in edits {
            dirty_lo = dirty_lo.min(edit.start_position.row);
            dirty_hi = dirty_hi.max(edit.new_end_position.row);
        }

        let Some(ref compiled) = self.compiled else {
            self.owned_tree = None;
            return Some(LineRange {
                start: dirty_lo,
                end: dirty_hi,
            });
        };

        let Some(mut old_owned) = self.owned_tree.take() else {
            self.parse_full(rope);
            return Some(LineRange {
                start: 0,
                end: rope.line_len(),
            });
        };

        if !Arc::ptr_eq(&old_owned.compiled, compiled) {
            self.parse_full(rope);
            return Some(LineRange {
                start: 0,
                end: rope.line_len(),
            });
        }

        for edit in edits {
            old_owned.tree.edit(edit);
        }
        let edit_start = Instant::now();

        let Some(nt) = parse_rope_with_budget(&mut self.parser, rope, compiled, Some(&old_owned.tree), budget) else {
            old_owned.parsed_byte_len = usize::MAX;
            self.owned_tree = Some(old_owned);
            return None;
        };

        if budget.is_some_and(|max_dur| edit_start.elapsed() >= max_dur) {
            dirty_lo = 0;
            dirty_hi = rope.line_len();
        } else {
            for r in old_owned.tree.changed_ranges(&nt.tree) {
                dirty_lo = dirty_lo.min(r.start_point.row);
                dirty_hi = dirty_hi.max(r.end_point.row);
            }
        }
        self.owned_tree = Some(nt);
        Some(LineRange {
            start: dirty_lo,
            end: dirty_hi,
        })
    }

    /// Queries highlights for lines `[start_line, end_line)`
    pub fn highlight_lines(&mut self, rope: &Rope, start_line: usize, end_line: usize) -> Vec<HighlightSpan> {
        let Some(ref owned) = self.owned_tree else {
            return Vec::new();
        };
        if owned.parsed_byte_len != rope.byte_len() {
            return Vec::new();
        }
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
        // Guard against pathological single-line minified files (e.g. multi-MB JSON on 1 line).
        const MAX_HIGHLIGHT_RANGE_BYTES: usize = 256 * 1024;
        if range_end_byte - range_start_byte > MAX_HIGHLIGHT_RANGE_BYTES {
            return Vec::new();
        }

        // precompute per-line offsets once so ASCII lines convert byte -> UTF-16 in O(1)
        let line_count = e_line - s_line;
        let mut lines_meta = Vec::with_capacity(line_count);
        let rope_lines = rope.line_len();
        let mut running_byte = range_start_byte;
        let mut running_u16 = rope.utf16_code_unit_of_byte(range_start_byte);
        for i in s_line..e_line {
            let (b_len, is_ascii, u16_len) = if i < rope_lines {
                let slice = rope.line(i);
                let bl = slice.byte_len();
                let ascii = slice.chunks().all(|c| c.is_ascii());
                let ul = if ascii { bl } else { slice.utf16_len() };
                (bl, ascii, ul)
            } else {
                (0, true, 0)
            };
            lines_meta.push(LineMeta {
                byte_start: running_byte,
                byte_end: running_byte + b_len,
                u16_start: running_u16,
                is_ascii,
            });
            // account for the trailing newline byte/UTF-16 unit between consecutive lines
            if i + 1 < rope_lines {
                let next_byte = rope.byte_of_line(i + 1);
                let sep = next_byte.saturating_sub(running_byte + b_len);
                running_byte = next_byte;
                running_u16 += u16_len + sep;
            } else {
                running_byte += b_len;
                running_u16 += u16_len;
            }
        }

        let mut spans: Vec<Span> = Vec::with_capacity(line_count * 6);
        collect_spans_recursive(
            &mut self.cursor,
            rope,
            tree,
            compiled,
            &lines_meta,
            s_line,
            e_line,
            range_start_byte,
            range_end_byte,
            0,
            &mut spans,
        );

        if spans.is_empty() {
            return Vec::new();
        }

        spans.sort_unstable_by(|a, b| {
            a.line
                .cmp(&b.line)
                .then_with(|| a.start.cmp(&b.start))
                .then_with(|| b.end.cmp(&a.end))
                .then_with(|| a.layer.cmp(&b.layer))
                .then_with(|| a.style.priority().cmp(&b.style.priority()))
        });

        let mut flat: Vec<Span> = Vec::with_capacity(spans.len());
        let mut line_start_idx = 0;
        while line_start_idx < spans.len() {
            let line_num = spans[line_start_idx].line;
            let mut line_end_idx = line_start_idx + 1;
            while line_end_idx < spans.len() && spans[line_end_idx].line == line_num {
                line_end_idx += 1;
            }
            flatten_line_spans(&spans[line_start_idx..line_end_idx], &mut flat);
            line_start_idx = line_end_idx;
        }

        let mut out = Vec::with_capacity(flat.len());
        for best in flat {
            let meta = lines_meta[(best.line as usize) - s_line];
            let col_start = byte_to_u16_col(rope, meta, best.start);
            let col_end = byte_to_u16_col(rope, meta, best.end);
            if col_start < col_end {
                out.push(HighlightSpan {
                    line: best.line,
                    column_start: col_start,
                    column_end: col_end,
                    style: best.style,
                });
            }
        }

        out
    }

    /// Computes the AST-derived indentation depth (in indent units) at `byte_offset` using the
    /// active language's `indents.scm` query (`@indent.begin`, `@indent.branch`, `@indent.dedent`,
    /// `@indent.ignore`). Returns `None` when unavailable or inside an ignored node (e.g. comment).
    pub fn suggested_indent_level(&self, rope: &Rope, byte_offset: usize, include_branch_dedent: bool) -> Option<i32> {
        let owned = self.owned_tree.as_ref()?;
        let rope_len = rope.byte_len();
        if owned.parsed_byte_len != rope_len {
            return None;
        }
        let ind_query = owned.compiled.indents_query.as_ref()?;
        let probe = byte_offset.min(rope_len);
        let probe_row = rope.line_of_byte(probe);
        let range_start = probe.saturating_sub(1);
        let range_end = probe.saturating_add(1).min(rope_len);

        let mut cursor = QueryCursor::new();
        cursor.set_byte_range(range_start..range_end);
        let mut captures = cursor.captures(ind_query, owned.tree.root_node(), RopeTextProvider(rope));

        let begin_cap = owned.compiled.indent_begin_capture;
        let branch_cap = owned.compiled.indent_branch_capture;
        let dedent_cap = owned.compiled.indent_dedent_capture;
        let ignore_cap = owned.compiled.indent_ignore_capture;

        let mut seen_begin = HashSet::new();
        let mut seen_branch = HashSet::new();
        while let Some((m, capture_idx)) = captures.next() {
            let cap = m.captures()[*capture_idx];
            let node = cap.node;
            if Some(cap.index) == ignore_cap && node.start_byte() < probe && probe < node.end_byte() {
                return None;
            }
            if Some(cap.index) == begin_cap && node.start_byte() < probe && probe < node.end_byte() {
                seen_begin.insert(node.id());
            } else if include_branch_dedent
                && (Some(cap.index) == branch_cap || Some(cap.index) == dedent_cap)
                && node.start_position().row == probe_row
            {
                seen_branch.insert(node.id());
            }
        }
        Some((seen_begin.len() as i32 - seen_branch.len() as i32).max(0))
    }

    /// Returns the smallest enclosing CST node byte range strictly larger than
    /// `start_byte..end_byte`, or `None` when no tree exists or selection already covers the root.
    pub fn enclosing_node_range(&self, rope: &Rope, start_byte: usize, end_byte: usize) -> Option<(usize, usize)> {
        let owned = self.owned_tree.as_ref()?;
        let max_b = rope.byte_len();
        if owned.parsed_byte_len != max_b {
            return None;
        }
        let s = start_byte.min(max_b);
        let e = end_byte.max(s).min(max_b);
        let root = owned.tree.root_node();
        let mut node = root
            .named_descendant_for_byte_range(s, e)
            .or_else(|| root.descendant_for_byte_range(s, e))?;
        loop {
            let ns = node.start_byte().min(max_b);
            let ne = node.end_byte().min(max_b);
            if ns < s || ne > e {
                return Some((ns, ne));
            }
            node = node.parent()?;
        }
    }

    /// Extracts a flat pre-order document outline from the current Tree-sitter CST
    pub fn document_symbols(&self, rope: &Rope) -> Vec<DocumentSymbol> {
        const MAX_SYMBOLS: usize = 2_000;
        const MAX_DEPTH: i32 = 64;

        let Some(ref owned) = self.owned_tree else {
            return Vec::new();
        };
        if matches!(owned.compiled.id.as_str(), "json" | "plaintext") {
            return Vec::new();
        }
        let rope_len = rope.byte_len();
        if owned.parsed_byte_len != rope_len {
            return Vec::new();
        }
        let mut out = Vec::with_capacity(64);
        let mut cursor = owned.tree.walk();

        // stack entries: (node, depth, inside_container)
        let mut stack: Vec<(Node, i32, bool)> = Vec::with_capacity(64);
        let mut children: Vec<Node> = Vec::with_capacity(32);
        stack.push((owned.tree.root_node(), 0, false));

        while let Some((node, depth, inside_container)) = stack.pop() {
            if out.len() >= MAX_SYMBOLS {
                break;
            }
            let mut next_depth = depth;
            let mut next_container = inside_container;
            if node.is_named()
                && !node.is_error()
                && let Some(sym) = build_document_symbol(rope, rope_len, node, depth, inside_container)
            {
                next_container = sym.kind.is_container();
                next_depth = (depth + 1).min(MAX_DEPTH);
                out.push(sym);
            }
            if next_depth >= MAX_DEPTH {
                continue;
            }
            children.clear();
            for child in node.named_children(&mut cursor) {
                children.push(child);
            }
            for child in children.drain(..).rev() {
                stack.push((child, next_depth, next_container));
            }
        }
        out
    }

    /// Extracts the enclosing symbol breadcrumb path (root -> leaf) at `byte_offset`
    pub fn symbol_breadcrumbs(&self, rope: &Rope, byte_offset: usize) -> Vec<DocumentSymbol> {
        let Some(ref owned) = self.owned_tree else {
            return Vec::new();
        };
        let rope_len = rope.byte_len();
        if owned.parsed_byte_len != rope_len {
            return Vec::new();
        }
        let b = byte_offset.min(rope_len);
        let root = owned.tree.root_node();
        let mut node_opt = root
            .named_descendant_for_byte_range(b, b)
            .or_else(|| root.descendant_for_byte_range(b, b));

        let mut chain: Vec<Node> = Vec::with_capacity(16);
        while let Some(node) = node_opt {
            if node.is_named() && !node.is_error() && classify_symbol_kind(node.kind(), false).is_some() {
                chain.push(node);
            }
            node_opt = node.parent();
        }
        chain.reverse();

        let mut out = Vec::with_capacity(chain.len());
        let mut inside_container = false;
        for node in chain {
            let depth = out.len() as i32;
            if let Some(sym) = build_document_symbol(rope, rope_len, node, depth, inside_container) {
                inside_container = sym.kind.is_container();
                out.push(sym);
            }
        }
        out
    }

    /// Extracts structural folding ranges from the current Tree-sitter CST
    pub fn folding_ranges(&self, rope: &Rope) -> Vec<FoldRange> {
        let Some(ref owned) = self.owned_tree else {
            return Vec::new();
        };
        let rope_len = rope.byte_len();
        if owned.parsed_byte_len != rope_len {
            return Vec::new();
        }
        folding_ranges_for_tree(rope, &owned.tree)
    }
}

pub fn folding_ranges_for_tree(rope: &Rope, tree: &Tree) -> Vec<FoldRange> {
    let rope_len = rope.byte_len();
    let mut raw_ranges: Vec<(usize, usize, FoldKind)> = Vec::with_capacity(128);
    let mut stack: Vec<Node> = Vec::with_capacity(128);
    stack.push(tree.root_node());
    let mut child_buf: Vec<Node> = Vec::with_capacity(32);
    let mut cursor = tree.walk();

    while let Some(node) = stack.pop() {
        let s_row = node.start_position().row;
        let raw_e_row = node.end_position().row;
        let e_row = if node.end_position().column == 0 && raw_e_row > s_row {
            raw_e_row - 1
        } else {
            raw_e_row
        };
        let kind = node.kind();

        if e_row > s_row && node.is_named() && !node.is_error() {
            if is_comment_kind(kind) {
                raw_ranges.push((s_row, e_row, FoldKind::Comment));
            } else if is_foldable_kind(kind) || has_delimited_pair(rope, rope_len, node) {
                raw_ranges.push((s_row, e_row, FoldKind::Region));
            }
        }

            // walk children in order to detect consecutive import and comment runs
            let mut import_run: Option<(usize, usize)> = None;
            let mut comment_run: Option<(usize, usize)> = None;
            child_buf.clear();

            for child in node.children(&mut cursor) {
                let cs = child.start_position().row;
                let raw_ce = child.end_position().row;
                let ce = if child.end_position().column == 0 && raw_ce > cs {
                    raw_ce - 1
                } else {
                    raw_ce
                };
                let ck = child.kind();

                if is_import_kind(ck) {
                    if let Some((rs, re)) = import_run {
                        if cs <= re + 2 {
                            import_run = Some((rs, re.max(ce)));
                        } else {
                            if re > rs {
                                raw_ranges.push((rs, re, FoldKind::Imports));
                            }
                            import_run = Some((cs, ce));
                        }
                    } else {
                        import_run = Some((cs, ce));
                    }
                    if let Some((rs, re)) = comment_run.take()
                        && re > rs
                    {
                        raw_ranges.push((rs, re, FoldKind::Comment));
                    }
                } else if is_line_comment_kind(ck) && cs == ce {
                    if let Some((rs, re)) = comment_run {
                        if cs == re + 1 {
                            comment_run = Some((rs, ce));
                        } else {
                            if re > rs {
                                raw_ranges.push((rs, re, FoldKind::Comment));
                            }
                            comment_run = Some((cs, ce));
                        }
                    } else {
                        comment_run = Some((cs, ce));
                    }
                    if let Some((rs, re)) = import_run.take()
                        && re > rs
                    {
                        raw_ranges.push((rs, re, FoldKind::Imports));
                    }
                } else {
                    if let Some((rs, re)) = import_run.take()
                        && re > rs
                    {
                        raw_ranges.push((rs, re, FoldKind::Imports));
                    }
                    if let Some((rs, re)) = comment_run.take()
                        && re > rs
                    {
                        raw_ranges.push((rs, re, FoldKind::Comment));
                    }
                }

                if child.child_count() > 0 && ce > cs && !is_comment_kind(ck) {
                    child_buf.push(child);
                }
            }

            if let Some((rs, re)) = import_run
                && re > rs
            {
                raw_ranges.push((rs, re, FoldKind::Imports));
            }
            if let Some((rs, re)) = comment_run
                && re > rs
            {
                raw_ranges.push((rs, re, FoldKind::Comment));
            }

            for child in child_buf.drain(..).rev() {
                stack.push(child);
            }
        }

        if raw_ranges.is_empty() {
            return Vec::new();
        }
        // sort by start line asc, end line desc so the first entry per start line wins
        raw_ranges.sort_unstable_by(|a, b| a.0.cmp(&b.0).then_with(|| b.1.cmp(&a.1)));

        let mut out = Vec::with_capacity(raw_ranges.len());
        let mut last_start = usize::MAX;
        for (start, end, kind) in raw_ranges {
            if start == last_start || end <= start {
                continue;
            }
            last_start = start;
            out.push(FoldRange {
                start_line: start as i32,
                end_line: end as i32,
                kind,
            });
        }
    out
}

#[inline]
fn is_comment_kind(kind: &str) -> bool {
    matches!(kind, "block_comment" | "multiline_comment" | "comment" | "line_comment")
}

#[inline]
fn is_line_comment_kind(kind: &str) -> bool {
    matches!(kind, "line_comment" | "comment")
}

#[inline]
fn is_import_kind(kind: &str) -> bool {
    matches!(
        kind,
        "use_declaration"
            | "import_header"
            | "import"
            | "import_list"
            | "import_declaration"
            | "import_statement"
            | "import_from_statement"
            | "preproc_include"
    )
}

#[inline]
fn is_foldable_kind(kind: &str) -> bool {
    matches!(
        kind,
        "block"
            | "declaration_list"
            | "field_declaration_list"
            | "enum_variant_list"
            | "match_block"
            | "statement_block"
            | "class_body"
            | "function_body"
            | "enum_body"
            | "interface_body"
            | "object"
            | "array"
            | "switch_body"
            | "suite"
            | "dictionary"
            | "list"
            | "tuple"
            | "set"
            | "table"
            | "jsx_element"
            | "element"
            | "multiline_string_literal"
            | "raw_string_literal"
            | "token_tree"
            | "match_expression"
            | "struct_expression"
            | "array_expression"
            | "arguments"
            | "parameters"
            | "formal_parameters"
            | "value_arguments"
            | "function_value_parameters"
            | "use_list"
    )
}

#[inline]
fn has_delimited_pair(rope: &Rope, rope_len: usize, node: Node) -> bool {
    if node.child_count() < 2 {
        return false;
    }
    let start = node.start_byte();
    let end = node.end_byte();
    if end <= start + 1 || end > rope_len {
        return false;
    }
    let first = rope
        .byte_slice(start..start + 1)
        .chunks()
        .next()
        .and_then(|s| s.as_bytes().first())
        .copied();
    let expected_last = match first {
        Some(b'{') => b'}',
        Some(b'[') => b']',
        Some(b'(') => b')',
        _ => return false,
    };
    let last = rope.byte_slice(end - 1..end).chunks().next().and_then(|s| s.as_bytes().first()).copied();
    last == Some(expected_last)
}

#[inline]
fn byte_to_u16_col(rope: &Rope, meta: LineMeta, byte: usize) -> i32 {
    if meta.is_ascii {
        (byte - meta.byte_start) as i32
    } else {
        (rope.utf16_code_unit_of_byte(byte) - meta.u16_start) as i32
    }
}

fn classify_symbol_kind(node_kind: &str, inside_container: bool) -> Option<SymbolKind> {
    let base = match node_kind {
        // modules / namespaces / sections
        "mod_item" => SymbolKind::Module,
        "namespace_definition" => SymbolKind::Namespace,
        "table" | "table_array_element" | "atx_heading" | "setext_heading" => SymbolKind::Section,
        // types & containers
        "class_declaration" | "class_definition" | "class_specifier" => SymbolKind::Class,
        "object_declaration" => SymbolKind::Object,
        "struct_item" | "struct_specifier" => SymbolKind::Struct,
        "interface_declaration" => SymbolKind::Interface,
        "trait_item" => SymbolKind::Trait,
        "enum_declaration" | "enum_item" | "enum_specifier" => SymbolKind::Enum,
        "impl_item" => SymbolKind::Impl,
        "type_item" | "type_alias_declaration" | "type_spec" => SymbolKind::Class,
        // functions / methods / constructors
        "function_item" | "function_declaration" | "function_definition" | "macro_definition" => {
            if inside_container {
                SymbolKind::Method
            } else {
                SymbolKind::Function
            }
        }
        "method_declaration" | "method_definition" => SymbolKind::Method,
        "constructor_declaration" | "secondary_constructor" => SymbolKind::Constructor,
        // constants & properties
        "const_item" | "static_item" => SymbolKind::Constant,
        "property_declaration" => SymbolKind::Property,
        _ => return None,
    };
    Some(base)
}

fn build_document_symbol(rope: &Rope, rope_len: usize, node: Node, depth: i32, inside_container: bool) -> Option<DocumentSymbol> {
    let kind = classify_symbol_kind(node.kind(), inside_container)?;
    let (name, sel_node) = extract_symbol_name(rope, rope_len, node, kind)?;
    if name.is_empty() {
        return None;
    }
    let s_row = node.start_position().row as i32;
    let raw_e_row = node.end_position().row as i32;
    let e_row = if node.end_position().column == 0 && raw_e_row > s_row {
        raw_e_row - 1
    } else {
        raw_e_row
    };
    let sel_byte = sel_node.start_byte().min(rope_len);
    let sel_line = rope.line_of_byte(sel_byte) as i32;
    let sel_line_start = rope.byte_of_line(sel_line as usize);
    let sel_col_u16 = (rope
        .utf16_code_unit_of_byte(sel_byte)
        .saturating_sub(rope.utf16_code_unit_of_byte(sel_line_start))) as i32;

    Some(DocumentSymbol {
        name,
        kind,
        depth,
        start_line: s_row,
        end_line: e_row.max(s_row),
        selection_line: sel_line,
        selection_col_utf16: sel_col_u16.max(0),
    })
}

fn extract_symbol_name<'a>(rope: &Rope, rope_len: usize, node: Node<'a>, kind: SymbolKind) -> Option<(String, Node<'a>)> {
    let target = match node.kind() {
        "impl_item" => node.child_by_field_name("type"),
        "secondary_constructor" => return Some(("constructor".to_string(), node)),
        "property_declaration" => node
            .child_by_field_name("name")
            .or_else(|| find_named_child(node, &["variable_declaration"]))
            .and_then(|n| {
                if n.kind() == "variable_declaration" {
                    find_named_child(n, &["simple_identifier", "identifier"]).or(Some(n))
                } else {
                    Some(n)
                }
            }),
        "table" | "table_array_element" => find_named_child(node, &["dotted_key", "bare_key", "quoted_key"]),
        "atx_heading" | "setext_heading" => find_named_child(node, &["inline", "heading_content"]).or(Some(node)),
        _ => node.child_by_field_name("name").or_else(|| {
            find_named_child(
                node,
                &[
                    "type_identifier",
                    "simple_identifier",
                    "identifier",
                    "field_identifier",
                    "scoped_type_identifier",
                    "generic_type",
                ],
            )
        }),
    };
    let name_node = match target {
        Some(n) => n,
        None => {
            if kind == SymbolKind::Section {
                node
            } else {
                return None;
            }
        }
    };
    let s = name_node.start_byte().min(rope_len);
    let e = name_node.end_byte().min(rope_len).min(s.saturating_add(160));
    if e <= s {
        return None;
    }
    let slice = rope.byte_slice(s..e);
    let mut cleaned = String::with_capacity(e - s);
    for chunk in slice.chunks() {
        for ch in chunk.chars() {
            match ch {
                '\n' | '\r' | '\t' => {
                    if !cleaned.ends_with(' ') && !cleaned.is_empty() {
                        cleaned.push(' ');
                    }
                }
                _ => cleaned.push(ch),
            }
        }
    }
    let trimmed = cleaned.trim();
    if trimmed.is_empty() {
        None
    } else {
        Some((trimmed.to_string(), name_node))
    }
}

fn find_named_child<'a>(node: Node<'a>, kinds: &[&str]) -> Option<Node<'a>> {
    let mut cursor = node.walk();
    node.named_children(&mut cursor).find(|child| kinds.contains(&child.kind()))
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

        let has_val_kw = spans.contains(&HighlightSpan {
            line: 1,
            column_start: 4,
            column_end: 7,
            style: StyleId::Keyword,
        });
        assert!(has_val_kw, "Expected 'val' keyword on line 1: {spans:?}");

        let start_b = 0;
        let old_end_b = 0;
        let new_end_b = 2;
        let start_pt = point_at_byte(&rope, start_b);
        let old_end_pt = point_at_byte(&rope, old_end_b);
        rope.replace(0..0, "/*");
        let new_end_pt = point_at_byte(&rope, new_end_b);
        let dirty = engine
            .apply_edit(
                &rope,
                InputEdit {
                    start_byte: start_b,
                    old_end_byte: old_end_b,
                    new_end_byte: new_end_b,
                    start_position: start_pt,
                    old_end_position: old_end_pt,
                    new_end_position: new_end_pt,
                },
                None,
            )
            .unwrap();
        assert_eq!(dirty.start, 0);
        assert!(dirty.end >= 1);
    }

    #[test]
    fn query_override_and_custom_extension() {
        register_extension("gradle.kts", "kotlin");
        assert_eq!(resolve_extension("gradle.kts").as_deref(), Some("kotlin"));

        let lang_ptr = unsafe { tree_sitter_json::LANGUAGE.into_raw()().cast::<tree_sitter::ffi::TSLanguage>() };
        let lang_id = "json_override_test";
        unsafe {
            register_external_language_ptr(lang_id, lang_ptr, tree_sitter_json::HIGHLIGHTS_QUERY, &[]).unwrap();
        }

        override_highlights_query(lang_id, "(string) @string").unwrap();
        let mut engine = SyntaxEngine::new(lang_id);
        let rope = Rope::from("{\"k\": 123}");
        engine.parse_full(&rope);
        let spans = engine.highlight_lines(&rope, 0, 1);
        assert_eq!(
            spans,
            vec![HighlightSpan {
                line: 0,
                column_start: 1,
                column_end: 4,
                style: StyleId::String,
            }]
        );

        unregister_language(lang_id);
    }

    #[test]
    fn rust_folding_ranges_detect_imports_comments_and_blocks() {
        let code = "\
use std::fmt;
use std::io;

/// Doc line 1
/// Doc line 2
pub struct Foo {
    a: i32,
    b: i32,
}

impl Foo {
    pub fn bar(&self) -> i32 {
        match self.a {
            0 => 1,
            _ => self.b,
        }
    }
}
";
        let rope = Rope::from(code);
        let mut engine = SyntaxEngine::new("rust");
        engine.parse_full(&rope);
        let folds = engine.folding_ranges(&rope);
        assert!(
            folds.contains(&FoldRange {
                start_line: 0,
                end_line: 1,
                kind: FoldKind::Imports,
            }),
            "expected imports fold: {folds:?}"
        );
        assert!(
            folds.contains(&FoldRange {
                start_line: 3,
                end_line: 4,
                kind: FoldKind::Comment,
            }),
            "expected comment fold: {folds:?}"
        );
        assert!(
            folds.contains(&FoldRange {
                start_line: 5,
                end_line: 8,
                kind: FoldKind::Region,
            }),
            "expected struct fold: {folds:?}"
        );
        assert!(
            folds.contains(&FoldRange {
                start_line: 10,
                end_line: 17,
                kind: FoldKind::Region,
            }),
            "expected impl fold: {folds:?}"
        );
    }

    #[test]
    fn register_external_language_ptr_copies_and_highlights() {
        let lang_ptr = unsafe { tree_sitter_json::LANGUAGE.into_raw()().cast::<tree_sitter::ffi::TSLanguage>() };
        unsafe {
            register_external_language_ptr("json_ptr_test", lang_ptr, "(string) @string", &["jpt".to_string()]).unwrap();
        }
        assert_eq!(resolve_extension("jpt").as_deref(), Some("json_ptr_test"));
        let mut engine = SyntaxEngine::new("json_ptr_test");
        let rope = Rope::from("{\"k\": 1}");
        engine.parse_full(&rope);
        let spans = engine.highlight_lines(&rope, 0, 1);
        assert_eq!(
            spans,
            vec![HighlightSpan {
                line: 0,
                column_start: 1,
                column_end: 4,
                style: StyleId::String,
            }]
        );
        unregister_language("json_ptr_test");
        assert!(get_language("json_ptr_test").is_none());

        let err = unsafe { register_external_language_ptr("null_lang", std::ptr::null(), "", &[]) };
        assert!(err.is_err());
    }

    #[test]
    fn leaf_fast_path_and_multiline_fallback() {
        // case 1: single-line edit strictly inside a line comment stays on that line
        let mut rope = Rope::from("fun a() {\n    val x = 1 // hello world\n}\n");
        let mut engine = SyntaxEngine::new("kotlin");
        engine.parse_full(&rope);
        let b0 = rope.byte_of_line(1) + 18;
        let sp = point_at_byte(&rope, b0);
        rope.replace(b0..b0, "!");
        let ep = point_at_byte(&rope, b0 + 1);
        let dirty = engine
            .apply_edit(
                &rope,
                InputEdit {
                    start_byte: b0,
                    old_end_byte: b0,
                    new_end_byte: b0 + 1,
                    start_position: sp,
                    old_end_position: sp,
                    new_end_position: ep,
                },
                None,
            )
            .unwrap();
        assert_eq!(dirty, LineRange { start: 1, end: 1 });

        // case 2: opening `/*` affects lines below, must fall back to changed_ranges
        let b1 = rope.byte_of_line(0);
        let sp1 = point_at_byte(&rope, b1);
        rope.replace(b1..b1, "/*");
        let ep1 = point_at_byte(&rope, b1 + 2);
        let dirty2 = engine
            .apply_edit(
                &rope,
                InputEdit {
                    start_byte: b1,
                    old_end_byte: b1,
                    new_end_byte: b1 + 2,
                    start_position: sp1,
                    old_end_position: sp1,
                    new_end_position: ep1,
                },
                None,
            )
            .unwrap();
        assert_eq!(dirty2.start, 0);
        assert!(dirty2.end >= 2, "expected multi-line dirty range, got {dirty2:?}");
    }

    #[test]
    fn apply_edits_matches_full_parse() {
        let src = "fun main() {\n    val foo = 1\n    val foo2 = foo + 2\n}\n";
        let mut rope = Rope::from(src);
        let mut inc = SyntaxEngine::new("kotlin");
        inc.parse_full(&rope);

        // collect all "foo" offsets and apply in descending order
        let mut offsets: Vec<usize> = src.match_indices("foo").map(|(i, _)| i).collect();
        offsets.sort_unstable();
        offsets.reverse();
        assert_eq!(offsets.len(), 3);

        let mut edits = Vec::with_capacity(offsets.len());
        for off in offsets {
            let sp = point_at_byte(&rope, off);
            let old_ep = point_at_byte(&rope, off + 3);
            rope.replace(off..off + 3, "renamed");
            let new_ep = point_at_byte(&rope, off + 7);
            edits.push(InputEdit {
                start_byte: off,
                old_end_byte: off + 3,
                new_end_byte: off + 7,
                start_position: sp,
                old_end_position: old_ep,
                new_end_position: new_ep,
            });
        }

        let dirty = inc.apply_edits(&rope, &edits, None).unwrap();
        assert_eq!(dirty.start, 1);
        assert!(dirty.end >= 2);

        let mut fresh = SyntaxEngine::new("kotlin");
        fresh.parse_full(&rope);
        assert_eq!(
            inc.highlight_lines(&rope, 0, rope.line_len()),
            fresh.highlight_lines(&rope, 0, rope.line_len())
        );
    }

    #[test]
    fn enclosing_node_range_expands_step_by_step() {
        let src = "fun main() {\n    val answer = 42 + 1\n}\n";
        let rope = Rope::from(src);
        let mut engine = SyntaxEngine::new("kotlin");
        engine.parse_full(&rope);

        let start = src.find("42").unwrap();
        let mut range = (start, start);
        let mut steps = Vec::new();
        while let Some(next) = engine.enclosing_node_range(&rope, range.0, range.1) {
            assert!(next.0 <= range.0 && next.1 >= range.1);
            assert!(next.0 < range.0 || next.1 > range.1);
            steps.push(&src[next.0..next.1]);
            range = next;
        }
        assert!(steps.first().unwrap().contains("42"));
        assert!(steps.len() >= 3, "expected multi-step AST expansion, got {steps:?}");
        assert_eq!(range, (0, src.len()));
    }

    #[test]
    fn rust_document_symbols_and_breadcrumbs_track_nesting_and_unicode() {
        let src = "mod core {\n    struct Config {\n        pub count: usize,\n    }\n    impl Config {\n        fn greet(&self) {\n            let s = \"😀\";\n        }\n    }\n}\n";
        let rope = Rope::from(src);
        let mut engine = SyntaxEngine::new("rust");
        engine.parse_full(&rope);

        let symbols = engine.document_symbols(&rope);
        let names: Vec<(&str, SymbolKind, i32)> = symbols.iter().map(|s| (s.name.as_str(), s.kind, s.depth)).collect();
        assert!(names.contains(&("core", SymbolKind::Module, 0)), "got {names:?}");
        assert!(names.contains(&("Config", SymbolKind::Struct, 1)), "got {names:?}");
        assert!(names.contains(&("Config", SymbolKind::Impl, 1)), "got {names:?}");
        assert!(names.contains(&("greet", SymbolKind::Method, 2)), "got {names:?}");

        let caret_in_greet = src.find("😀").unwrap();
        let crumbs = engine.symbol_breadcrumbs(&rope, caret_in_greet);
        let crumb_names: Vec<&str> = crumbs.iter().map(|c| c.name.as_str()).collect();
        assert_eq!(crumb_names, vec!["core", "Config", "greet"]);
        assert_eq!(crumbs.last().unwrap().kind, SymbolKind::Method);
        assert_eq!(crumbs.last().unwrap().selection_line, 5);
    }

    #[test]
    fn kotlin_document_symbols_and_breadcrumbs() {
        let src = "class Editor {\n    val title = \"hi\"\n    fun open() {\n        println(title)\n    }\n}\n";
        let rope = Rope::from(src);
        let mut engine = SyntaxEngine::new("kotlin");
        engine.parse_full(&rope);

        let symbols = engine.document_symbols(&rope);
        assert!(symbols.iter().any(|s| s.name == "Editor" && s.kind == SymbolKind::Class && s.depth == 0));
        assert!(symbols.iter().any(|s| s.name == "open" && s.kind == SymbolKind::Method && s.depth == 1));

        let offset = src.find("println").unwrap();
        let crumb_syms = engine.symbol_breadcrumbs(&rope, offset);
        let crumbs: Vec<&str> = crumb_syms.iter().map(|s| s.name.as_str()).collect();
        assert_eq!(crumbs, vec!["Editor", "open"]);
    }

    #[test]
    fn rust_macro_invocation_injection_highlights_without_overlap() {
        let src = "fn main() {\n    let x = vec![1, 2, 3];\n    println!(\"hi {}\", foo(x));\n}\n";
        let rope = Rope::from(src);
        let mut engine = SyntaxEngine::new("rust");
        engine.parse_full(&rope);
        let spans = engine.highlight_lines(&rope, 0, rope.line_len());
        assert!(!spans.is_empty());

        // verify strictly non-overlapping output per line
        for pair in spans.windows(2) {
            if pair[0].line == pair[1].line {
                assert!(
                    pair[0].column_end <= pair[1].column_start,
                    "overlapping spans: {:?} vs {:?}",
                    pair[0],
                    pair[1]
                );
            }
        }
        // injected rust tokens inside vec![1, 2, 3] should highlight literals (tree-sitter-rust tags integers as @constant)
        assert!(
            spans
                .iter()
                .filter(|s| s.line == 1 && (s.style == StyleId::Constant || s.style == StyleId::Number))
                .count()
                >= 3,
            "expected 3 literal spans inside vec! macro, got {spans:?}"
        );
        // injected rust tokens inside println!(..., foo(x)) should include function call foo
        let foo_col = "    println!(\"hi {}\", foo(x));".find("foo").unwrap() as i32;
        assert!(
            spans
                .iter()
                .any(|s| s.line == 2 && s.column_start == foo_col && s.style == StyleId::Function),
            "expected foo function span inside println! macro, got {spans:?}"
        );
    }

    #[test]
    fn custom_override_injections_query_highlights_embedded_json() {
        let lang_ptr = unsafe { tree_sitter_javascript::LANGUAGE.into_raw()().cast::<tree_sitter::ffi::TSLanguage>() };
        let lang_id = "js_inj_test";
        unsafe {
            register_external_language_ptr(lang_id, lang_ptr, tree_sitter_javascript::HIGHLIGHT_QUERY, &[]).unwrap();
        }
        let inj_query = r#"
            (call_expression
              function: (identifier) @injection.language
              arguments: (arguments (template_string (string_fragment) @injection.content)))
        "#;
        override_injections_query(lang_id, inj_query).unwrap();

        let src = "const cfg = json(`{\"port\": 8080, \"ok\": true}`);\n";
        let rope = Rope::from(src);
        let mut engine = SyntaxEngine::new(lang_id);
        engine.parse_full(&rope);
        let spans = engine.highlight_lines(&rope, 0, 1);

        // strictly non-overlapping after flatten_line_spans
        for pair in spans.windows(2) {
            if pair[0].line == pair[1].line {
                assert!(
                    pair[0].column_end <= pair[1].column_start,
                    "overlapping spans: {:?} vs {:?}",
                    pair[0],
                    pair[1]
                );
            }
        }
        let num_col = src.find("8080").unwrap() as i32;
        let bool_col = src.find("true").unwrap() as i32;
        assert!(
            spans
                .iter()
                .any(|s| s.column_start == num_col && s.column_end == num_col + 4 && s.style == StyleId::Number),
            "expected injected JSON number span at {num_col}, got {spans:?}"
        );
        assert!(
            spans
                .iter()
                .any(|s| s.column_start == bool_col && s.column_end == bool_col + 4 && s.style == StyleId::Constant),
            "expected injected JSON boolean span at {bool_col}, got {spans:?}"
        );

        unregister_language(lang_id);
    }

    #[test]
    fn parser_recovers_cleanly_after_budget_abort_and_sequential_deletes() {
        let src = include_str!("../../../../assets/samples/injections.js");
        let mut rope = Rope::from(src);
        let mut engine = SyntaxEngine::new("javascript");
        engine.parse_full(&rope);

        // force a budget abort (Duration::ZERO) and confirm parser resets cleanly without sticking
        let del_pos = src.find("features").unwrap();
        let sp = point_at_byte(&rope, del_pos);
        let ep = point_at_byte(&rope, del_pos + 1);
        rope.replace(del_pos..del_pos + 1, "");
        let aborted = engine.apply_edit(
            &rope,
            InputEdit {
                start_byte: del_pos,
                old_end_byte: del_pos + 1,
                new_end_byte: del_pos,
                start_position: sp,
                old_end_position: ep,
                new_end_position: sp,
            },
            Some(Duration::ZERO),
        );
        // even if tiny parse finished before first check, next edit must recover and match full parse
        let _ = aborted;
        let next_pos = del_pos.saturating_sub(1);
        let sp2 = point_at_byte(&rope, next_pos);
        let ep2 = point_at_byte(&rope, next_pos + 1);
        rope.replace(next_pos..next_pos + 1, "");
        let recovered = engine.apply_edit(
            &rope,
            InputEdit {
                start_byte: next_pos,
                old_end_byte: next_pos + 1,
                new_end_byte: next_pos,
                start_position: sp2,
                old_end_position: ep2,
                new_end_position: sp2,
            },
            Some(SYNC_PARSE_BUDGET),
        );
        assert!(recovered.is_some(), "expected recovery parse to succeed");

        let mut fresh = SyntaxEngine::new("javascript");
        fresh.parse_full(&rope);
        assert_eq!(
            engine.highlight_lines(&rope, 0, rope.line_len()),
            fresh.highlight_lines(&rope, 0, rope.line_len())
        );

        // rapid sequential deletes across delimiters/newlines must match full parse at every step
        let mut cur_rope = Rope::from(src);
        let mut inc = SyntaxEngine::new("javascript");
        inc.parse_full(&cur_rope);
        let start = src.find("const config").unwrap();
        for _ in 0..80 {
            let b0 = start;
            let b1 = (b0 + 1).min(cur_rope.byte_len());
            if b0 >= b1 {
                break;
            }
            let p0 = point_at_byte(&cur_rope, b0);
            let p1 = point_at_byte(&cur_rope, b1);
            cur_rope.replace(b0..b1, "");
            let dirty = inc.apply_edit(
                &cur_rope,
                InputEdit {
                    start_byte: b0,
                    old_end_byte: b1,
                    new_end_byte: b0,
                    start_position: p0,
                    old_end_position: p1,
                    new_end_position: p0,
                },
                Some(SYNC_PARSE_BUDGET),
            );
            assert!(dirty.is_some());
        }
        let mut expected = SyntaxEngine::new("javascript");
        expected.parse_full(&cur_rope);
        assert_eq!(
            inc.highlight_lines(&cur_rope, 0, cur_rope.line_len()),
            expected.highlight_lines(&cur_rope, 0, cur_rope.line_len())
        );
    }

    #[test]
    fn indents_query_computes_nested_levels_and_ignores_comments() {
        // rust nested block + comment ignore
        let rust_src = "fn main() {\n    if true {\n        let x = 1;\n    }\n    /*\n     * comment\n     */\n}\n";
        let rust_rope = Rope::from(rust_src);
        let mut rust_engine = SyntaxEngine::new("rust");
        rust_engine.parse_full(&rust_rope);

        let inside_if = rust_src.find("let x").unwrap();
        assert_eq!(rust_engine.suggested_indent_level(&rust_rope, inside_if, false), Some(2));
        let top_level_in_fn = rust_src.find("if true").unwrap();
        assert_eq!(rust_engine.suggested_indent_level(&rust_rope, top_level_in_fn, false), Some(1));
        let inside_comment = rust_src.find("comment").unwrap();
        assert_eq!(rust_engine.suggested_indent_level(&rust_rope, inside_comment, false), None);

        // kotlin class + function body
        let kt_src = "class A {\n    fun b() {\n        val z = 1\n    }\n}\n";
        let kt_rope = Rope::from(kt_src);
        let mut kt_engine = SyntaxEngine::new("kotlin");
        kt_engine.parse_full(&kt_rope);
        let inside_b = kt_src.find("val z").unwrap();
        assert!(kt_engine.suggested_indent_level(&kt_rope, inside_b, false).unwrap() >= 2);

        // all built-in languages compile their indents.scm cleanly
        for def in BUILTIN_LANGUAGES {
            let compiled = get_language(def.id).expect(def.id);
            assert!(compiled.indents_query.is_some(), "missing indents_query for {}", def.id);
        }
    }
}
