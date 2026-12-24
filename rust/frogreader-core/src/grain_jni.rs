//! JNI entry point for the background grain.

use super::{call_jni, grain};
use jni::objects::{JByteArray, JObject};
use jni::sys::{jbyteArray, jfloat, jint};
use jni::JNIEnv;
use std::ptr;

#[no_mangle]
pub extern "system" fn Java_com_example_frogreader_engine_RustGrainNative_tile(
    mut env: JNIEnv,
    _receiver: JObject,
    size: jint,
    fine: jfloat,
    coarse: jfloat,
) -> jbyteArray {
    call_jni(&mut env, ptr::null_mut(), |env| {
        let pixels = usize::try_from(size)
            .ok()
            .and_then(|size| grain::tile(size, fine, coarse));
        let Some(pixels) = pixels else {
            return Ok(ptr::null_mut());
        };
        env.byte_array_from_slice(&pixels)
            .map(JByteArray::into_raw)
            .map_err(|e| e.to_string())
    })
}
