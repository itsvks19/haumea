pub mod diff;
pub mod language_registry;
pub mod merge;
pub mod rope;
pub mod search;
pub mod syntax;

use crate::syntax::{OwnedTree, SyntaxEngine};
use crop::Rope;
use jni::jni_str;
use jni::strings::JNIString;
use jni::sys::{jint, jintArray, jlong};

pub(super) const FAST_STR_MAX_BYTES: usize = 4096;

pub(super) type JniResult<T> = jni::errors::Result<T>;

pub(super) struct EditorDocument {
    pub(super) rope: Rope,
    pub(super) syntax: SyntaxEngine,
}

pub(super) struct RopeSnapshot {
    pub(super) rope: Rope,
    pub(super) tree: Option<OwnedTree>,
}

#[inline]
pub(super) unsafe fn doc<'a>(p: jlong) -> &'a mut EditorDocument {
    unsafe { &mut *(p as *mut EditorDocument) }
}

#[inline]
pub(super) fn throw_use_after_free<T>(env: &mut jni::Env<'_>, handle_name: &str) -> JniResult<T> {
    env.throw_new(
        jni_str!("java/lang/IllegalStateException"),
        JNIString::new(format!("{handle_name} is closed or null (use-after-free)")),
    )?;
    Err(jni::errors::Error::JavaException)
}

#[inline]
pub(super) unsafe fn require_doc<'a>(env: &mut jni::Env<'_>, p: jlong) -> JniResult<&'a mut EditorDocument> {
    if p == 0 {
        return throw_use_after_free(env, "Buffer");
    }
    Ok(unsafe { &mut *(p as *mut EditorDocument) })
}

#[inline]
pub(super) unsafe fn require_rope_snapshot<'a>(env: &mut jni::Env<'_>, ptr: jlong) -> JniResult<&'a Rope> {
    if ptr == 0 {
        return throw_use_after_free(env, "BufferSnapshot");
    }
    Ok(&unsafe { &*(ptr as *const RopeSnapshot) }.rope)
}

#[inline]
pub(super) fn require_ptr(env: &mut jni::Env<'_>, p: jlong, handle_name: &str) -> JniResult<jlong> {
    if p == 0 {
        return throw_use_after_free(env, handle_name);
    }
    Ok(p)
}

#[inline]
pub(super) fn byte_of(r: &Rope, u16_off: jint) -> usize {
    let off = (u16_off.max(0) as usize).min(r.utf16_len());
    r.byte_of_utf16_code_unit(off)
}

#[inline]
pub(super) fn i32_slice_to_java<'local>(env: &mut jni::Env<'local>, flat: &[i32]) -> JniResult<jintArray> {
    let arr = env.new_int_array(flat.len())?;
    if !flat.is_empty() {
        arr.set_region(env, 0, flat)?;
    }
    Ok(arr.into_raw())
}
