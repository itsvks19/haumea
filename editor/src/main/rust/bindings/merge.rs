use super::{JniResult, i32_slice_to_java, require_rope_snapshot};
use crate::merge;
use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::JClass;
use jni::sys::{jboolean, jintArray, jlong};

#[unsafe(export_name = "Java_com_itsvks_haumea_native_Merge_merge3Snapshots")]
pub extern "system" fn merge3_snapshots_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    base_snap_ptr: jlong,
    ours_snap_ptr: jlong,
    theirs_snap_ptr: jlong,
    ignore_whitespace: jboolean,
) -> jintArray {
    env.with_env(|env| -> JniResult<jintArray> {
        let base = unsafe { require_rope_snapshot(env, base_snap_ptr)? };
        let ours = unsafe { require_rope_snapshot(env, ours_snap_ptr)? };
        let theirs = unsafe { require_rope_snapshot(env, theirs_snap_ptr)? };
        let result = merge::merge3_ropes(base, ours, theirs, ignore_whitespace);
        let packed = result.pack();
        i32_slice_to_java(env, &packed)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
