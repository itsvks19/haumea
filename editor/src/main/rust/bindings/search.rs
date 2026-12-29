use super::{JniResult, i32_slice_to_java, require_doc, require_rope_snapshot};
use crate::search;
use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::jni_str;
use jni::objects::{JClass, JString};
use jni::strings::JNIString;
use jni::sys::{jboolean, jint, jintArray, jlong};

/// Returns packed 6-tuples `[startOff, endOff, startLine, startCol, endLine, endCol, ...]`.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Searcher_findAllSnapshot")]
pub extern "system" fn find_all_snapshot_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    snap_ptr: jlong,
    query: JString<'local>,
    match_case: jboolean,
    whole_word: jboolean,
    use_regex: jboolean,
    max_matches: jint,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let r = unsafe { require_rope_snapshot(env, snap_ptr)? };
        let q = query.try_to_string(env)?;
        match search::find_all(r, &q, match_case, whole_word, use_regex, max_matches.max(0) as usize) {
            Ok(matches) => i32_slice_to_java(env, search::matches_as_i32(&matches)),
            Err(msg) => {
                let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
                Ok(std::ptr::null_mut())
            }
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

/// Returns the number of replacements made, or throws `IllegalArgumentException` on invalid regex.
#[unsafe(export_name = "Java_com_itsvks_haumea_native_Searcher_replaceAll")]
pub extern "system" fn replace_all_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ptr: jlong,
    query: JString<'local>,
    replacement: JString<'local>,
    match_case: jboolean,
    whole_word: jboolean,
    use_regex: jboolean,
    parse_now: jboolean,
) -> jint {
    env.with_env(|env| -> JniResult<jint> {
        let d = unsafe { require_doc(env, ptr)? };
        let q = query.try_to_string(env)?;
        let repl = replacement.try_to_string(env)?;
        match search::replace_all(&d.rope, &q, &repl, match_case, whole_word, use_regex) {
            Ok((new_rope, count)) => {
                if count > 0 {
                    d.rope = new_rope;
                    if parse_now && d.syntax.has_native_grammar() {
                        d.syntax.parse_full(&d.rope);
                    }
                }
                Ok(count as jint)
            }
            Err(msg) => {
                let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
                Ok(0)
            }
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
