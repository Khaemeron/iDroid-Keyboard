// SPDX-License-Identifier: GPL-3.0-only
//! JNI entry points for NativeSwipe.java. A panic or JNI error gives an empty answer, never a crash.

use crate::Lexicon;
use jni::objects::{JClass, JFloatArray, JIntArray, JString};
use jni::sys::{jfloat, jint, jintArray, jlong};
use jni::JNIEnv;
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn ints(env: &mut JNIEnv, array: &JIntArray) -> jni::errors::Result<Vec<i32>> {
    let mut out = vec![0; env.get_array_length(array)? as usize];
    env.get_int_array_region(array, 0, &mut out)?;
    Ok(out)
}

fn floats(env: &mut JNIEnv, array: &JFloatArray) -> jni::errors::Result<Vec<f32>> {
    let mut out = vec![0.0; env.get_array_length(array)? as usize];
    env.get_float_array_region(array, 0, &mut out)?;
    Ok(out)
}

fn answer(env: &mut JNIEnv, found: &[i32]) -> jintArray {
    let Ok(array) = env.new_int_array(found.len() as i32) else {
        return std::ptr::null_mut();
    };
    if env.set_int_array_region(&array, 0, found).is_err() {
        return std::ptr::null_mut();
    }
    array.into_raw()
}

/// The lexicon lives as long as the process, like the Java map of loaded decoders.
#[no_mangle]
pub extern "system" fn Java_hu_keyboard_proof_NativeSwipe_create(
    mut env: JNIEnv,
    _class: JClass,
    words: JString,
    letters: JIntArray,
    counts: JIntArray,
    accented: JIntArray,
    plain: JIntArray,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| -> Option<jlong> {
        let joined: String = env.get_string(&words).ok()?.into();
        let words: Vec<String> = joined.split('\n').map(str::to_owned).collect();
        let letters = ints(&mut env, &letters).ok()?;
        let counts = ints(&mut env, &counts).ok()?;
        if counts.len() != words.len() {
            return None;
        }
        let mut rest = letters.as_slice();
        let mut word_letters = Vec::with_capacity(counts.len());
        for count in counts {
            let (word, after) = rest.split_at_checked(count as usize)?;
            word_letters.push(word.to_vec());
            rest = after;
        }
        let bases: HashMap<i32, i32> = ints(&mut env, &accented)
            .ok()?
            .into_iter()
            .zip(ints(&mut env, &plain).ok()?)
            .collect();
        Some(Box::into_raw(Box::new(Lexicon::new(words, &word_letters, &bases))) as jlong)
    }))
    .ok()
    .flatten()
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_hu_keyboard_proof_NativeSwipe_complete(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    prefix: JString,
    limit: jint,
) -> jintArray {
    let found = catch_unwind(AssertUnwindSafe(|| {
        // SAFETY: the handle came from create() and is never freed.
        let lexicon = unsafe { (handle as *const Lexicon).as_ref() }?;
        let prefix: String = env.get_string(&prefix).ok()?.into();
        Some(lexicon.complete(&prefix, limit.max(0) as usize))
    }))
    .ok()
    .flatten()
    .unwrap_or_default();
    answer(&mut env, &found)
}

#[no_mangle]
pub extern "system" fn Java_hu_keyboard_proof_NativeSwipe_decode(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    trace: JFloatArray,
    codes: JIntArray,
    centers: JFloatArray,
    key_width: jfloat,
    limit: jint,
) -> jintArray {
    let found = catch_unwind(AssertUnwindSafe(|| {
        // SAFETY: the handle came from create() and is never freed.
        let lexicon = unsafe { (handle as *const Lexicon).as_ref() }?;
        let points: Vec<[f32; 2]> = floats(&mut env, &trace)
            .ok()?
            .chunks_exact(2)
            .map(|p| [p[0], p[1]])
            .collect();
        let codes = ints(&mut env, &codes).ok()?;
        let centers = floats(&mut env, &centers).ok()?;
        let keys: HashMap<i32, [f32; 2]> = codes
            .into_iter()
            .zip(centers.chunks_exact(2).map(|p| [p[0], p[1]]))
            .collect();
        Some(lexicon.decode(&points, &keys, key_width, limit.max(0) as usize))
    }))
    .ok()
    .flatten()
    .unwrap_or_default();
    answer(&mut env, &found)
}
