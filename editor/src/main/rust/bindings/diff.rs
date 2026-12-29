use super::{JniResult, i32_slice_to_java, require_rope_snapshot};
use crate::diff;
use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::JClass;
use jni::sys::{jboolean, jintArray, jlong};

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Diff_diffSnapshots")]
pub extern "system" fn diff_snapshots_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    orig_snap_ptr: jlong,
    mod_snap_ptr: jlong,
    ignore_whitespace: jboolean,
    include_inline: jboolean,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let orig = unsafe { require_rope_snapshot(env, orig_snap_ptr)? };
        let modified = unsafe { require_rope_snapshot(env, mod_snap_ptr)? };
        let result = diff::diff_ropes(orig, modified, ignore_whitespace, include_inline);
        let packed = result.pack();
        i32_slice_to_java(env, &packed)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
