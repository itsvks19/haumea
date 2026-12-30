use super::{EditorDocument, FAST_STR_MAX_BYTES, JniResult, RopeSnapshot, byte_of, doc, require_doc, require_ptr, require_rope_snapshot};
use crate::syntax::{self, SyntaxEngine, point_at_byte};
use crop::Rope;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JByteArray, JClass, JIntArray, JObjectArray, JString};
use jni::sys::{jboolean, jbyteArray, jint, jlong, jstring};
use jni::{EnvUnowned, NativeMethod, jni_sig_jstr, jni_str};
use std::ffi::c_void;
use tree_sitter::InputEdit;

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_create")]
pub extern "system" fn create_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    text: JString<'local>,
    lang_id: JString<'local>,
    parse_now: jboolean,
) -> jlong {
    env.with_env(|env| -> JniResult<jlong> {
        let s = text.try_to_string(env)?;
        let lang = lang_id.try_to_string(env)?;
        let rope = Rope::from(s);
        let mut syntax = SyntaxEngine::new(&lang);
        if parse_now && syntax.has_native_grammar() {
            syntax.parse_full(&rope);
        }
        Ok(Box::into_raw(Box::new(EditorDocument { rope, syntax })) as jlong)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_free")]
pub extern "system" fn free_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong) {
    env.with_env(|_env| -> JniResult<()> {
        if ptr != 0 {
            drop(unsafe { Box::from_raw(ptr as *mut EditorDocument) });
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

// structurally shared Rope + Tree-sitter snapshot for undo/redo and background parsing
extern "system" fn rope_snapshot_critical(ptr: jlong) -> jlong {
    if ptr == 0 {
        return 0;
    }
    let d = unsafe { doc(ptr) };
    Box::into_raw(Box::new(RopeSnapshot {
        rope: d.rope.clone(),
        tree: d.syntax.owned_tree.clone(),
    })) as jlong
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_freeSnapshot")]
pub extern "system" fn free_snapshot_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>, snap_ptr: jlong) {
    if snap_ptr != 0 {
        drop(unsafe { Box::from_raw(snap_ptr as *mut RopeSnapshot) });
    }
}

/// Reads up to `max_bytes` of valid UTF-8 bytes starting at `byte_offset` from a Rope snapshot.
/// Returns an empty `ByteArray` once `byte_offset >= byte_len`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_snapshotByteChunk")]
pub extern "system" fn snapshot_byte_chunk_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    byte_offset: jlong,
    max_bytes: jint,
) -> jbyteArray {
    env.with_env(|env| -> JniResult<jbyteArray> {
        let r = unsafe { require_rope_snapshot(env, snap_ptr)? };
        if max_bytes <= 0 {
            return Ok(env.new_byte_array(0)?.into_raw());
        }
        let total = r.byte_len();
        let start = (byte_offset.max(0) as usize).min(total);
        if start >= total {
            return Ok(env.new_byte_array(0)?.into_raw());
        }
        let cap = (max_bytes as usize).min(total - start);
        let mut buf = Vec::with_capacity(cap);
        for chunk in r.byte_slice(start..total).chunks() {
            let remaining = cap - buf.len();
            if remaining == 0 {
                break;
            }
            if chunk.len() <= remaining {
                buf.extend_from_slice(chunk.as_bytes());
            } else if !buf.is_empty() {
                // stop on the previous chunk boundary (guaranteed valid UTF-8)
                break;
            } else {
                // single chunk larger than max_bytes: snap to a valid UTF-8 char boundary
                let mut cut = remaining;
                while cut > 0 && !chunk.is_char_boundary(cut) {
                    cut -= 1;
                }
                if cut == 0 {
                    cut = chunk.ceil_char_boundary(remaining);
                }
                buf.extend_from_slice(&chunk.as_bytes()[..cut]);
                break;
            }
        }
        let arr = env.new_byte_array(buf.len())?;
        if !buf.is_empty() {
            let signed = unsafe { std::slice::from_raw_parts(buf.as_ptr().cast::<i8>(), buf.len()) };
            arr.set_region(env, 0, signed)?;
        }
        Ok(arr.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

struct StreamRopeLoader {
    builder: crop::RopeBuilder,
    pending: Vec<u8>,
    scratch: Vec<u8>,
}

impl StreamRopeLoader {
    fn new() -> Self {
        Self {
            builder: crop::RopeBuilder::new(),
            pending: Vec::new(),
            scratch: Vec::new(),
        }
    }

    /// Appends arbitrary byte chunks into the RopeBuilder, buffering incomplete trailing
    /// UTF-8 sequences (1..3 bytes) across chunk boundaries and replacing invalid bytes
    fn push_bytes(&mut self, incoming: &[u8]) {
        if incoming.is_empty() {
            return;
        }
        let owned: Vec<u8>;
        let mut slice: &[u8] = if self.pending.is_empty() {
            incoming
        } else {
            let mut combined = Vec::with_capacity(self.pending.len() + incoming.len());
            combined.extend_from_slice(&self.pending);
            combined.extend_from_slice(incoming);
            self.pending.clear();
            owned = combined;
            &owned
        };

        while !slice.is_empty() {
            match std::str::from_utf8(slice) {
                Ok(valid) => {
                    self.builder.append(valid);
                    break;
                }
                Err(err) => {
                    let valid_up_to = err.valid_up_to();
                    if valid_up_to > 0 {
                        let valid = unsafe { std::str::from_utf8_unchecked(&slice[..valid_up_to]) };
                        self.builder.append(valid);
                    }
                    match err.error_len() {
                        None => {
                            // incomplete multi-byte UTF-8 character at chunk end: hold for next chunk
                            self.pending.extend_from_slice(&slice[valid_up_to..]);
                            break;
                        }
                        Some(bad_len) => {
                            self.builder.append("\u{FFFD}");
                            slice = &slice[valid_up_to + bad_len..];
                        }
                    }
                }
            }
        }
    }

    fn finish(mut self, lang: &str, parse_now: bool) -> EditorDocument {
        if !self.pending.is_empty() {
            self.builder.append("\u{FFFD}");
            self.pending.clear();
        }
        let rope = self.builder.build();
        let mut syntax = SyntaxEngine::new(lang);
        if parse_now && syntax.has_native_grammar() {
            syntax.parse_full(&rope);
        }
        EditorDocument { rope, syntax }
    }
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_ropeBuilderCreate")]
pub extern "system" fn rope_builder_create_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>) -> jlong {
    Box::into_raw(Box::new(StreamRopeLoader::new())) as jlong
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_ropeBuilderPushBytes")]
pub extern "system" fn rope_builder_push_bytes_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    builder_ptr: jlong,
    bytes: JByteArray<'local>,
    len: jint,
) {
    env.with_env(|env| -> JniResult<()> {
        let builder_ptr = require_ptr(env, builder_ptr, "RopeBuilder")?;
        if len <= 0 {
            return Ok(());
        }
        let n = len as usize;
        let loader = unsafe { &mut *(builder_ptr as *mut StreamRopeLoader) };
        if loader.scratch.len() < n {
            loader.scratch.resize(n, 0);
        }
        let signed = unsafe { std::slice::from_raw_parts_mut(loader.scratch.as_mut_ptr().cast::<i8>(), n) };
        bytes.get_region(env, 0, signed)?;
        let temp = std::mem::take(&mut loader.scratch);
        loader.push_bytes(&temp[..n]);
        loader.scratch = temp;
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_ropeBuilderFinish")]
pub extern "system" fn rope_builder_finish_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    builder_ptr: jlong,
    lang_id: JString<'local>,
    parse_now: jboolean,
) -> jlong {
    env.with_env(|env| -> JniResult<jlong> {
        let builder_ptr = require_ptr(env, builder_ptr, "RopeBuilder")?;
        let lang = lang_id.try_to_string(env)?;
        let loader = unsafe { Box::from_raw(builder_ptr as *mut StreamRopeLoader) };
        let doc = loader.finish(&lang, parse_now);
        Ok(Box::into_raw(Box::new(doc)) as jlong)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_ropeBuilderFree")]
pub extern "system" fn rope_builder_free_kt<'local>(_env: EnvUnowned<'local>, _class: JClass<'local>, builder_ptr: jlong) {
    if builder_ptr != 0 {
        drop(unsafe { Box::from_raw(builder_ptr as *mut StreamRopeLoader) });
    }
}

/// Restores `snapshot` (consuming ownership). Returns `true` when the Tree-sitter
/// CST is ready or when no grammar applies.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_restoreSnapshot")]
pub extern "system" fn restore_snapshot_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    snap_ptr: jlong,
    parse_now: jboolean,
) -> jboolean {
    env.with_env(|env| -> JniResult<jboolean> {
        let d = unsafe { require_doc(env, ptr)? };
        let snap_ptr = require_ptr(env, snap_ptr, "BufferSnapshot")?;
        let snap = unsafe { Box::from_raw(snap_ptr as *mut RopeSnapshot) };
        d.rope = snap.rope;
        if !d.syntax.has_native_grammar() {
            d.syntax.owned_tree = None;
            return Ok(true);
        }
        if let Some(tree) = snap.tree
            && tree.compiled.id == d.syntax.language_id
            && tree.parsed_byte_len == d.rope.byte_len()
        {
            d.syntax.owned_tree = Some(tree);
            return Ok(true);
        }
        d.syntax.owned_tree = None;
        if parse_now {
            d.syntax.parse_full(&d.rope);
            return Ok(true);
        }
        Ok(false)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Applies edit to the Rope and (when `parse_now` is true and a tree exists) incrementally
/// updates the Tree-sitter syntax tree.
///
/// Returns packed `(dirtyStartLine << 32) | (dirtyEndLine & 0xFFFFFFFF)` when synchronously updated,
/// or `-1L` when async background parsing is needed.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_replace")]
pub extern "system" fn replace_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    start: jint,
    end: jint,
    text: JString<'local>,
    parse_now: jboolean,
) -> jlong {
    env.with_env(|env| -> JniResult<jlong> {
        let d = unsafe { require_doc(env, ptr)? };
        let s = text.try_to_string(env)?;
        let old_byte_len = d.rope.byte_len();
        let b0 = byte_of(&d.rope, start);
        let b1 = byte_of(&d.rope, end).max(b0);

        let start_pt = point_at_byte(&d.rope, b0);
        let old_end_pt = point_at_byte(&d.rope, b1);
        let new_end_byte = b0 + s.len();

        d.rope.replace(b0..b1, s);

        if !d.syntax.has_native_grammar() {
            let new_end_pt = point_at_byte(&d.rope, new_end_byte);
            let lo = start_pt.row as jlong;
            let hi = new_end_pt.row.max(old_end_pt.row) as jlong;
            return Ok((lo << 32) | (hi & 0xFFFF_FFFF));
        }

        if !parse_now {
            let is_full_replace = b0 == 0 && b1 == old_byte_len;
            if is_full_replace {
                d.syntax.owned_tree = None;
            } else if let Some(ref mut old) = d.syntax.owned_tree {
                // Keep the edited CST so background async parsing runs incrementally
                // instead of falling back to a multi-second full parse.
                let new_end_pt = point_at_byte(&d.rope, new_end_byte);
                old.tree.edit(&InputEdit {
                    start_byte: b0,
                    old_end_byte: b1,
                    new_end_byte,
                    start_position: start_pt,
                    old_end_position: old_end_pt,
                    new_end_position: new_end_pt,
                });
                old.parsed_byte_len = usize::MAX;
            }
            return Ok(-1);
        }
        if d.syntax.owned_tree.is_none() && d.rope.byte_len() > 65_536 {
            return Ok(-1);
        }

        let new_end_pt = point_at_byte(&d.rope, new_end_byte);
        let Some(dirty) = d.syntax.apply_edit(
            &d.rope,
            InputEdit {
                start_byte: b0,
                old_end_byte: b1,
                new_end_byte,
                start_position: start_pt,
                old_end_position: old_end_pt,
                new_end_position: new_end_pt,
            },
            Some(syntax::SYNC_PARSE_BUDGET),
        ) else {
            return Ok(-1);
        };
        Ok(((dirty.start as jlong) << 32) | ((dirty.end as jlong) & 0xFFFF_FFFF))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Applies multiple non-overlapping edits ordered from **highest** UTF-16 offset to **lowest**
/// and performs a single incremental Tree-sitter parse for the entire batch (when `parse_now`
/// is true and an existing tree is present).
///
/// Returns packed `(dirtyStartLine << 32) | (dirtyEndLine & 0xFFFFFFFF)` when synchronously updated,
/// or `-1L` when async background parsing is needed.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_replaceBatch")]
pub extern "system" fn replace_batch_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    starts: JIntArray<'local>,
    ends: JIntArray<'local>,
    texts: JObjectArray<'local, JString<'local>>,
    parse_now: jboolean,
) -> jlong {
    env.with_env(|env| -> JniResult<jlong> {
        let d = unsafe { require_doc(env, ptr)? };
        let n = starts.len(env)?;
        if n == 0 {
            return Ok(0);
        }
        if ends.len(env)? != n || texts.len(env)? != n {
            return Ok(-1);
        }

        let mut start_buf = vec![0i32; n];
        let mut end_buf = vec![0i32; n];
        starts.get_region(env, 0, &mut start_buf)?;
        ends.get_region(env, 0, &mut end_buf)?;

        let has_grammar = d.syntax.has_native_grammar();
        let want_parse = has_grammar && parse_now && d.syntax.owned_tree.is_some();

        let mut edits = if want_parse { Vec::with_capacity(n) } else { Vec::new() };
        let mut min_row = usize::MAX;
        let mut max_row = 0usize;

        for i in 0..n {
            let elem = texts.get_element(env, i)?;
            let s = elem.try_to_string(env)?;
            let b0 = byte_of(&d.rope, start_buf[i]);
            let b1 = byte_of(&d.rope, end_buf[i]).max(b0);

            let start_pt = point_at_byte(&d.rope, b0);
            let old_end_pt = point_at_byte(&d.rope, b1);
            let new_end_byte = b0 + s.len();

            d.rope.replace(b0..b1, s);

            let new_end_pt = point_at_byte(&d.rope, new_end_byte);
            min_row = min_row.min(start_pt.row);
            max_row = max_row.max(new_end_pt.row.max(old_end_pt.row));

            if want_parse {
                edits.push(InputEdit {
                    start_byte: b0,
                    old_end_byte: b1,
                    new_end_byte,
                    start_position: start_pt,
                    old_end_position: old_end_pt,
                    new_end_position: new_end_pt,
                });
            }
        }

        if !has_grammar {
            let lo = min_row as jlong;
            let hi = max_row as jlong;
            return Ok((lo << 32) | (hi & 0xFFFF_FFFF));
        }

        if !want_parse {
            d.syntax.owned_tree = None;
            return Ok(-1);
        }

        let Some(dirty) = d.syntax.apply_edits(&d.rope, &edits, Some(syntax::SYNC_PARSE_BUDGET)) else {
            return Ok(-1);
        };
        Ok(((dirty.start as jlong) << 32) | ((dirty.end as jlong) & 0xFFFF_FFFF))
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

extern "system" fn rope_len_utf16_critical(ptr: jlong) -> jint {
    if ptr == 0 {
        return 0;
    }
    unsafe { doc(ptr) }.rope.utf16_len() as jint
}

extern "system" fn rope_line_count_critical(ptr: jlong) -> jint {
    if ptr == 0 {
        return 1;
    }
    unsafe { doc(ptr) }.rope.line_len().max(1) as jint
}

extern "system" fn rope_line_fast<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, i: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let total = r.line_len();
        if total == 0 {
            return Ok(env.new_string("")?.into_raw());
        }
        let line = r.line((i.max(0) as usize).min(total - 1));
        if line.byte_len() > FAST_STR_MAX_BYTES {
            return Ok(std::ptr::null_mut());
        }
        Ok(env.new_string(line.to_string())?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_line")]
pub extern "system" fn line_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, i: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let total = r.line_len();
        let s = if total == 0 {
            String::new()
        } else {
            r.line((i.max(0) as usize).min(total - 1)).to_string()
        };
        Ok(env.new_string(s)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_lines")]
pub extern "system" fn lines_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, start: jint, end: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let total = r.line_len();
        let s = (start.max(0) as usize).min(total);
        let e = (end.max(0) as usize).min(total).max(s);
        let mut out = String::new();
        for i in s..e {
            if i > s {
                out.push('\n');
            }
            for chunk in r.line(i).chunks() {
                out.push_str(chunk);
            }
        }
        Ok(env.new_string(out)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

fn sample_rope_lines_joined(r: &Rope, step: jint, max_lines: jint) -> String {
    let total = r.line_len();
    if total == 0 || max_lines <= 0 {
        return String::new();
    }
    let step_u = step.max(1) as usize;
    let cap = max_lines as usize;
    let mut out = String::new();
    let mut line = 0usize;
    let mut count = 0usize;
    while line < total && count < cap {
        if count > 0 {
            out.push('\n');
        }
        let slice = r.line(line);
        let mut pushed = 0usize;
        for chunk in slice.chunks() {
            let take = chunk.len().min(384usize.saturating_sub(pushed));
            if take == 0 {
                break;
            }
            let safe = if take < chunk.len() { chunk.floor_char_boundary(take) } else { take };
            out.push_str(&chunk[..safe]);
            pushed += safe;
        }
        line += step_u;
        count += 1;
    }
    out
}

/// Samples up to `max_lines` evenly stepped lines (`0, step, 2*step, ...`) joined by `'\n'`
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_sampleMinimapLines")]
pub extern "system" fn sample_minimap_lines_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    step: jint,
    max_lines: jint,
) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let out = sample_rope_lines_joined(r, step, max_lines);
        Ok(env.new_string(out)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Thread-safe variant of `sampleMinimapLines` operating on an immutable `BufferSnapshot`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_sampleMinimapLinesSnapshot")]
pub extern "system" fn sample_minimap_lines_snapshot_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    step: jint,
    max_lines: jint,
) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = unsafe { require_rope_snapshot(env, snap_ptr)? };
        let out = sample_rope_lines_joined(r, step, max_lines);
        Ok(env.new_string(out)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

extern "system" fn rope_line_start_critical(ptr: jlong, i: jint) -> jint {
    if ptr == 0 {
        return 0;
    }
    let r = &unsafe { doc(ptr) }.rope;
    let i = (i.max(0) as usize).min(r.line_len());
    r.utf16_code_unit_of_byte(r.byte_of_line(i)) as jint
}

extern "system" fn rope_line_of_critical(ptr: jlong, off: jint) -> jint {
    if ptr == 0 {
        return 0;
    }
    let r = &unsafe { doc(ptr) }.rope;
    r.line_of_byte(byte_of(r, off)) as jint
}

extern "system" fn rope_substring_fast<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, start: jint, end: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let b0 = byte_of(r, start);
        let b1 = byte_of(r, end).max(b0);
        if b1 - b0 > FAST_STR_MAX_BYTES {
            return Ok(std::ptr::null_mut());
        }
        let s = r.byte_slice(b0..b1).to_string();
        Ok(env.new_string(s)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Rope_substring")]
pub extern "system" fn substring_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ptr: jlong, start: jint, end: jint) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let r = &unsafe { require_doc(env, ptr)? }.rope;
        let (b0, b1) = (byte_of(r, start), byte_of(r, end));
        let s = r.byte_slice(b0..b1.max(b0)).to_string();
        Ok(env.new_string(s)?.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

pub(crate) unsafe fn register_native_methods(env: &mut jni::Env<'_>) -> JniResult<()> {
    let methods = [
        unsafe { NativeMethod::from_raw_parts(jni_str!("snapshot"), jni_sig_jstr!("(J)J"), rope_snapshot_critical as *mut c_void) },
        unsafe { NativeMethod::from_raw_parts(jni_str!("lenUtf16"), jni_sig_jstr!("(J)I"), rope_len_utf16_critical as *mut c_void) },
        unsafe { NativeMethod::from_raw_parts(jni_str!("lineCount"), jni_sig_jstr!("(J)I"), rope_line_count_critical as *mut c_void) },
        unsafe { NativeMethod::from_raw_parts(jni_str!("lineStart"), jni_sig_jstr!("(JI)I"), rope_line_start_critical as *mut c_void) },
        unsafe { NativeMethod::from_raw_parts(jni_str!("lineOf"), jni_sig_jstr!("(JI)I"), rope_line_of_critical as *mut c_void) },
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("lineFast"),
                jni_sig_jstr!("(JI)Ljava/lang/String;"),
                rope_line_fast as *mut c_void,
            )
        },
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("substringFast"),
                jni_sig_jstr!("(JII)Ljava/lang/String;"),
                rope_substring_fast as *mut c_void,
            )
        },
    ];
    unsafe { env.register_native_methods(jni_str!("com/itsvks/haumea/native/Rope"), &methods)? };
    Ok(())
}

#[cfg(test)]
mod stream_loader_tests {
    use super::StreamRopeLoader;

    #[test]
    fn handles_split_multibyte_utf8_and_invalid_bytes() {
        let mut loader = StreamRopeLoader::new();
        // 4-byte emoji '😀' pushed one single byte at a time
        for b in "hi 😀 ok".as_bytes() {
            loader.push_bytes(&[*b]);
        }
        let doc = loader.finish("", false);
        assert_eq!(doc.rope.to_string(), "hi 😀 ok");

        // invalid UTF-8 byte replaced cleanly without panicking
        let mut bad = StreamRopeLoader::new();
        bad.push_bytes(b"a\xffb");
        let bad_doc = bad.finish("", false);
        assert_eq!(bad_doc.rope.to_string(), "a\u{FFFD}b");

        // trailing truncated sequence flushed as replacement char
        let mut trunc = StreamRopeLoader::new();
        trunc.push_bytes(&[b'x', 0xF0, 0x9F]);
        let trunc_doc = trunc.finish("", false);
        assert_eq!(trunc_doc.rope.to_string(), "x\u{FFFD}");
    }
}
