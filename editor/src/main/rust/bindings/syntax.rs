use super::{JniResult, RopeSnapshot, byte_of, doc, i32_slice_to_java, require_doc, require_ptr, require_rope_snapshot};
use crate::syntax::{self, OwnedTree, get_language, parse_rope_with_options};
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jintArray, jlong, jstring};
use jni::{EnvUnowned, NativeMethod, jni_sig_jstr, jni_str};
use std::ffi::c_void;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use tree_sitter::Parser;

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_setLanguage")]
pub extern "system" fn set_language_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    lang_id: JString<'local>,
    parse_now: jboolean,
) -> jboolean {
    env.with_env(|env| -> JniResult<jboolean> {
        let lang = lang_id.try_to_string(env)?;
        let d = unsafe { require_doc(env, ptr)? };
        d.syntax.set_language(&lang);
        if parse_now && d.syntax.has_native_grammar() {
            d.syntax.parse_full(&d.rope);
        }
        Ok(d.syntax.has_native_grammar())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

extern "system" fn syntax_has_grammar_critical(ptr: jlong) -> jboolean {
    if ptr == 0 {
        return false;
    }
    unsafe { doc(ptr) }.syntax.has_native_grammar()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_createCancelToken")]
pub extern "system" fn create_cancel_token_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>) -> jlong {
    Box::into_raw(Box::new(Arc::new(AtomicBool::new(false)))) as jlong
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_cancelToken")]
pub extern "system" fn cancel_token_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>, token_ptr: jlong) {
    if token_ptr != 0 {
        let flag = unsafe { &*(token_ptr as *const Arc<AtomicBool>) };
        flag.store(true, Ordering::Release);
    }
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_freeCancelToken")]
pub extern "system" fn free_cancel_token_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>, token_ptr: jlong) {
    if token_ptr != 0 {
        drop(unsafe { Box::from_raw(token_ptr as *mut Arc<AtomicBool>) });
    }
}

/// Runs Tree-sitter parsing off the main thread against a cloned Rope snapshot.
/// Returns a raw `*mut OwnedTree` (0 if no grammar, cancelled, or failed).
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_parseSnapshot")]
pub extern "system" fn parse_snapshot_kt<'local>(
    env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    lang_id: JString<'local>,
) -> jlong {
    parse_snapshot_cancellable_kt(env, _class, snap_ptr, lang_id, 0)
}

/// Cancellable incremental variant of `parseSnapshot`. Reuses `snap.tree` as `old_tree` when
/// its language/query matches, and aborts promptly when `cancel_token` is triggered.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_parseSnapshotCancellable")]
pub extern "system" fn parse_snapshot_cancellable_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    lang_id: JString<'local>,
    cancel_token: jlong,
) -> jlong {
    env.with_env(|env| -> JniResult<jlong> {
        let snap_ptr = require_ptr(env, snap_ptr, "BufferSnapshot")?;
        let snap = unsafe { &*(snap_ptr as *const RopeSnapshot) };
        let lang = lang_id.try_to_string(env)?;
        let Some(compiled) = get_language(&lang) else {
            return Ok(0);
        };
        let cancel_flag = if cancel_token != 0 {
            Some(unsafe { &*(cancel_token as *const Arc<AtomicBool>) }.as_ref())
        } else {
            None
        };
        let old_tree = snap
            .tree
            .as_ref()
            .filter(|t| Arc::ptr_eq(&t.compiled, &compiled))
            .map(|t| &t.tree);
        let mut parser = Parser::new();
        let Some(owned) = parse_rope_with_options(&mut parser, &snap.rope, &compiled, old_tree, None, cancel_flag) else {
            return Ok(0);
        };
        Ok(Box::into_raw(Box::new(owned)) as jlong)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_foldingRangesForTree")]
pub extern "system" fn folding_ranges_for_tree_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    tree_ptr: jlong,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let r = unsafe { require_rope_snapshot(env, snap_ptr)? };
        let tree_ptr = require_ptr(env, tree_ptr, "SyntaxTree")?;
        let owned = unsafe { &*(tree_ptr as *const OwnedTree) };
        if owned.parsed_byte_len != r.byte_len() {
            return i32_slice_to_java(env, &[]);
        }
        let folds = syntax::folding_ranges_for_tree(r, &owned.tree);
        i32_slice_to_java(env, syntax::fold_ranges_as_i32(&folds))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_foldingRangesSnapshot")]
pub extern "system" fn folding_ranges_snapshot_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let snap_ptr = require_ptr(env, snap_ptr, "BufferSnapshot")?;
        let snap = unsafe { &*(snap_ptr as *const RopeSnapshot) };
        let Some(ref owned) = snap.tree else {
            return i32_slice_to_java(env, &[]);
        };
        if owned.parsed_byte_len != snap.rope.byte_len() {
            return i32_slice_to_java(env, &[]);
        }
        let folds = syntax::folding_ranges_for_tree(&snap.rope, &owned.tree);
        i32_slice_to_java(env, syntax::fold_ranges_as_i32(&folds))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_attachTree")]
pub extern "system" fn attach_tree_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, tree_ptr: jlong) {
    env.with_env(|env| -> JniResult<()> {
        let d = unsafe { require_doc(env, ptr)? };
        let tree_ptr = require_ptr(env, tree_ptr, "SyntaxTree")?;
        let owned = unsafe { Box::from_raw(tree_ptr as *mut OwnedTree) };
        d.syntax.attach_tree(*owned);
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_freeTree")]
pub extern "system" fn free_tree_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, tree_ptr: jlong) {
    env.with_env(|_env| -> JniResult<()> {
        if tree_ptr != 0 {
            drop(unsafe { Box::from_raw(tree_ptr as *mut OwnedTree) });
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Batched syntax highlight query for lines `[start, end)`.
/// Returns a flat `IntArray` of 4-tuples `[line, colStartUtf16, colEndUtf16, styleId, ...]`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_highlightLines")]
pub extern "system" fn highlight_lines_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    start: jint,
    end: jint,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let d = unsafe { require_doc(env, ptr)? };
        let s = start.max(0) as usize;
        let e = end.max(0) as usize;
        let spans = d.syntax.highlight_lines(&d.rope, s, e);
        i32_slice_to_java(env, syntax::highlight_spans_as_i32(&spans))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Returns the smallest enclosing AST node range strictly larger than `[start, end)` in UTF-16
/// offsets, packed as `(startUtf16 << 32) | (endUtf16 & 0xFFFFFFFF)`, or `-1L` when none exists.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_enclosingNodeRange")]
pub extern "system" fn enclosing_node_range_kt<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    start: jint,
    end: jint,
) -> jlong {
    if ptr == 0 {
        return -1;
    }
    let d = unsafe { doc(ptr) };
    let b0 = byte_of(&d.rope, start);
    let b1 = byte_of(&d.rope, end).max(b0);
    let Some((ns, ne)) = d.syntax.enclosing_node_range(&d.rope, b0, b1) else {
        return -1;
    };
    let s_u16 = d.rope.utf16_code_unit_of_byte(ns) as jlong;
    let e_u16 = d.rope.utf16_code_unit_of_byte(ne) as jlong;
    (s_u16 << 32) | (e_u16 & 0xFFFF_FFFF)
}

/// Extracts structural folding ranges from the Tree-sitter CST.
/// Returns a flat `IntArray` of 3-tuples `[startLine, endLine, kind, ...]`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_foldingRanges")]
pub extern "system" fn folding_ranges_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let d = unsafe { require_doc(env, ptr)? };
        let folds = d.syntax.folding_ranges(&d.rope);
        i32_slice_to_java(env, syntax::fold_ranges_as_i32(&folds))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

fn symbols_to_java_tsv<'local>(env: &mut jni::Env<'local>, symbols: &[syntax::DocumentSymbol]) -> JniResult<jstring> {
    if symbols.is_empty() {
        return Ok(env.new_string("")?.into_raw());
    }
    let mut out = String::with_capacity(symbols.len() * 32);
    for (i, sym) in symbols.iter().enumerate() {
        if i > 0 {
            out.push('\n');
        }
        out.push_str(&sym.to_tsv_row());
    }
    Ok(env.new_string(out)?.into_raw())
}

/// Extracts a flat pre-order document outline from the Tree-sitter CST as `\n`-separated TSV rows:
/// `kind\tdepth\tstartLine\tendLine\tselectionLine\tselectionColUtf16\tname`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_documentSymbols")]
pub extern "system" fn document_symbols_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let d = unsafe { require_doc(env, ptr)? };
        let symbols = d.syntax.document_symbols(&d.rope);
        symbols_to_java_tsv(env, &symbols)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Extracts the enclosing symbol breadcrumb path (root -> leaf) at UTF-16 `offset`
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_symbolBreadcrumbs")]
pub extern "system" fn symbol_breadcrumbs_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, offset: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let d = unsafe { require_doc(env, ptr)? };
        let byte_off = byte_of(&d.rope, offset);
        let crumbs = d.syntax.symbol_breadcrumbs(&d.rope, byte_off);
        symbols_to_java_tsv(env, &crumbs)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Computes the Tree-sitter `indents.scm` indentation level at UTF-16 `offset`, or `-1` when
/// unavailable or inside an `@indent.ignore` node (such as a block comment or raw string).
#[unsafe(export_name = "Java_com_itsvks_haumea_native_SyntaxEngine_suggestedIndentLevel")]
pub extern "system" fn suggested_indent_level_kt<'local>(
    _env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    offset: jint,
    include_branch_dedent: jboolean,
) -> jint {
    if ptr == 0 {
        return -1;
    }
    let d = unsafe { doc(ptr) };
    let byte_off = byte_of(&d.rope, offset);
    d.syntax.suggested_indent_level(&d.rope, byte_off, include_branch_dedent).unwrap_or(-1)
}

pub(crate) unsafe fn register_native_methods(env: &mut jni::Env<'_>) -> JniResult<()> {
    let methods =
        [unsafe { NativeMethod::from_raw_parts(jni_str!("hasGrammar"), jni_sig_jstr!("(J)Z"), syntax_has_grammar_critical as *mut c_void) }];
    unsafe { env.register_native_methods(jni_str!("com/itsvks/haumea/native/SyntaxEngine"), &methods)? };
    Ok(())
}
