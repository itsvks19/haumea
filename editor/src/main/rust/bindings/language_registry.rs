use super::JniResult;
use crate::syntax::{self, get_language};
use jni::EnvUnowned;
use jni::errors::ThrowRuntimeExAndDefault;
use jni::jni_str;
use jni::objects::{JClass, JObjectArray, JString};
use jni::strings::JNIString;
use jni::sys::{jboolean, jlong, jobjectArray, jstring};

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_registerLanguage")]
pub extern "system" fn register_language_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    id: JString<'local>,
    so_path: JString<'local>,
    symbol_name: JString<'local>,
    highlights_scm: JString<'local>,
    extensions: JObjectArray<'local, JString<'local>>,
) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        let so_path = so_path.try_to_string(env)?;
        let symbol_name = symbol_name.try_to_string(env)?;
        let highlights_scm = highlights_scm.try_to_string(env)?;
        let len = extensions.len(env)?;
        let mut exts = Vec::with_capacity(len);
        for i in 0..len {
            let elem = extensions.get_element(env, i)?;
            exts.push(elem.try_to_string(env)?);
        }
        if let Err(msg) = syntax::register_external_language(&id, &so_path, &symbol_name, &highlights_scm, &exts) {
            let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_registerLanguagePtr")]
pub extern "system" fn register_language_ptr_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    id: JString<'local>,
    lang_ptr: jlong,
    highlights_scm: JString<'local>,
    extensions: JObjectArray<'local, JString<'local>>,
) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        let highlights_scm = highlights_scm.try_to_string(env)?;
        let len = extensions.len(env)?;
        let mut exts = Vec::with_capacity(len);
        for i in 0..len {
            let elem = extensions.get_element(env, i)?;
            exts.push(elem.try_to_string(env)?);
        }
        let raw_ptr = lang_ptr as usize as *const tree_sitter::ffi::TSLanguage;
        if let Err(msg) = unsafe { syntax::register_external_language_ptr(&id, raw_ptr, &highlights_scm, &exts) } {
            let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_overrideHighlightsQuery")]
pub extern "system" fn override_highlights_query_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    id: JString<'local>,
    highlights_scm: JString<'local>,
) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        let highlights_scm = highlights_scm.try_to_string(env)?;
        if let Err(msg) = syntax::override_highlights_query(&id, &highlights_scm) {
            let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_overrideInjectionsQuery")]
pub extern "system" fn override_injections_query_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    id: JString<'local>,
    injections_scm: JString<'local>,
) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        let injections_scm = injections_scm.try_to_string(env)?;
        if let Err(msg) = syntax::override_injections_query(&id, &injections_scm) {
            let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_overrideIndentsQuery")]
pub extern "system" fn override_indents_query_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    id: JString<'local>,
    indents_scm: JString<'local>,
) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        let indents_scm = indents_scm.try_to_string(env)?;
        if let Err(msg) = syntax::override_indents_query(&id, &indents_scm) {
            let _ = env.throw_new(jni_str!("java/lang/IllegalArgumentException"), JNIString::new(msg));
        }
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_registerExtension")]
pub extern "system" fn register_extension_kt<'local>(
    mut env: EnvUnowned<'local>,
    _class: JClass<'local>,
    ext: JString<'local>,
    lang_id: JString<'local>,
) {
    env.with_env(|env| -> JniResult<()> {
        let ext = ext.try_to_string(env)?;
        let lang_id = lang_id.try_to_string(env)?;
        syntax::register_extension(&ext, &lang_id);
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_unregisterLanguage")]
pub extern "system" fn unregister_language_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, id: JString<'local>) {
    env.with_env(|env| -> JniResult<()> {
        let id = id.try_to_string(env)?;
        syntax::unregister_language(&id);
        Ok(())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_isLanguageRegistered")]
pub extern "system" fn is_language_registered_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, id: JString<'local>) -> jboolean {
    env.with_env(|env| -> JniResult<jboolean> {
        let id = id.try_to_string(env)?;
        Ok(get_language(&id).is_some())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_resolveExtension")]
pub extern "system" fn resolve_extension_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>, ext: JString<'local>) -> jstring {
    env.with_env(|env| -> JniResult<jstring> {
        let ext = ext.try_to_string(env)?;
        match syntax::resolve_extension(&ext) {
            Some(id) => Ok(env.new_string(id)?.into_raw()),
            None => Ok(std::ptr::null_mut()),
        }
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}

#[unsafe(export_name = "Java_com_itsvks_haumea_native_NativeLanguageRegistry_listLanguages")]
pub extern "system" fn list_languages_kt<'local>(mut env: EnvUnowned<'local>, _class: JClass<'local>) -> jobjectArray {
    env.with_env(|env| -> JniResult<jobjectArray> {
        let langs = syntax::list_languages();
        let initial = JString::from_str(env, "")?;
        let arr = env.new_object_array(i32::try_from(langs.len()).unwrap_or(i32::MAX), jni_str!("java/lang/String"), &initial)?;
        for (i, lang) in langs.iter().enumerate() {
            let s = env.new_string(lang)?;
            arr.set_element(env, i, &s)?;
        }
        Ok(arr.into_raw())
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
