mod bindings;
mod diff;
mod merge;
mod search;
mod syntax;

use jni::JavaVM;
use jni::sys::{JNI_ERR, JNI_VERSION_1_6, JavaVM as RawJavaVM, jint};
use std::ffi::c_void;

#[allow(non_snake_case)]
#[unsafe(no_mangle)]
pub unsafe extern "system" fn JNI_OnLoad(vm: *mut RawJavaVM, _reserved: *mut c_void) -> jint {
    if vm.is_null() {
        return JNI_ERR;
    }

    let vm = unsafe { JavaVM::from_raw(vm) };
    let res: jni::errors::Result<()> = vm.with_top_local_frame(|env| {
        unsafe { bindings::rope::register_native_methods(env)? };
        unsafe { bindings::syntax::register_native_methods(env)? };
        Ok(())
    });

    if res.is_ok() { JNI_VERSION_1_6 } else { JNI_ERR }
}
