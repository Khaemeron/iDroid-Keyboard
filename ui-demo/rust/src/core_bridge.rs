// SPDX-License-Identifier: GPL-3.0-only
//! JNI entry points for NativeCore.java. A panic or JNI error gives an empty answer.

use crate::{arrange, correct, kana, memory};
use jni::objects::{JClass, JFloatArray, JObjectArray, JString};
use jni::sys::{jboolean, jchar, jlong, jobjectArray, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn text(env: &mut JNIEnv, value: &JString) -> jni::errors::Result<String> {
    Ok(env.get_string(value)?.into())
}

fn list(env: &mut JNIEnv, array: &JObjectArray) -> jni::errors::Result<Vec<String>> {
    let count = env.get_array_length(array)?;
    let mut out = Vec::with_capacity(count as usize);
    for i in 0..count {
        let item = JString::from(env.get_object_array_element(array, i)?);
        out.push(text(env, &item)?);
        env.delete_local_ref(item)?;
    }
    Ok(out)
}

/// Runs the work and returns its string, or null for no answer.
fn string(
    env: &mut JNIEnv,
    work: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<Option<String>>,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let value = work(env).ok()??;
        Some(env.new_string(value).ok()?.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(std::ptr::null_mut())
}

fn strings(
    env: &mut JNIEnv,
    work: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<Vec<String>>,
) -> jobjectArray {
    catch_unwind(AssertUnwindSafe(|| {
        let values = work(env).unwrap_or_default();
        let class = env.find_class("java/lang/String").ok()?;
        let array = env
            .new_object_array(values.len() as i32, class, JString::default())
            .ok()?;
        for (i, value) in values.iter().enumerate() {
            let item = env.new_string(value).ok()?;
            env.set_object_array_element(&array, i as i32, &item).ok()?;
            env.delete_local_ref(item).ok()?;
        }
        Some(array.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(std::ptr::null_mut())
}

macro_rules! entry {
    ($name:ident($env:ident $(, $arg:ident: $type:ty)*) -> $ret:ty $body:block) => {
        #[no_mangle]
        pub extern "system" fn $name(mut $env: JNIEnv, _class: JClass $(, $arg: $type)*) -> $ret $body
    };
}

entry!(Java_hu_keyboard_proof_NativeCore_arrange(env, rows: JString, side: JString, mode: JString,
    split: jboolean, landscape: jboolean, address: jboolean) -> jstring {
    string(&mut env, |env| {
        // Rows are separated by U+001E and labels by U+001F.
        let rows: Vec<Vec<String>> = text(env, &rows)?
            .split('\u{1e}')
            .map(|r| r.split('\u{1f}').filter(|s| !s.is_empty()).map(str::to_owned).collect())
            .collect();
        if rows.len() < 3 {
            return Ok(None);
        }
        let (side, mode) = (text(env, &side)?, text(env, &mode)?);
        let slots = if split != 0 {
            arrange::split(&rows, &side, &mode, landscape != 0, address != 0)
        } else {
            arrange::landscape(&rows, &side, &mode, address != 0)
        };
        Ok(Some(slots.iter().map(|s| format!(
            "{}\u{1f}{}\u{1f}{}\u{1f}{}\u{1f}{}\u{1e}",
            s.label, s.rect[0], s.rect[1], s.rect[2], s.rect[3])).collect()))
    })
});

// Takes {done, pending, spare} and returns {done, pending, spare, shown, result}.
entry!(Java_hu_keyboard_proof_NativeCore_kana(env, state: JObjectArray, key: jchar) -> jobjectArray {
    strings(&mut env, |env| {
        let state = list(env, &state)?;
        let [done, pending, spare] = &state[..] else { return Ok(Vec::new()) };
        let mut k = kana::Kana {
            done: done.clone(), pending: pending.clone(), spare: spare == "1" };
        // Zero means delete.
        match char::from_u32(key as u32) {
            Some('\0') | None => k.delete(),
            Some(c) => k.type_key(c),
        }
        let (shown, result) = (k.shown(), k.result());
        let spare = if k.spare { "1" } else { "0" }.to_owned();
        Ok(vec![k.done, k.pending, spare, shown, result])
    })
});

entry!(Java_hu_keyboard_proof_NativeCore_katakana(env, value: JString) -> jstring {
    string(&mut env, |env| Ok(Some(kana::katakana(&text(env, &value)?))))
});

entry!(Java_hu_keyboard_proof_NativeCore_learn(env, stored: JString, word: JString) -> jstring {
    string(&mut env, |env| Ok(Some(memory::learn(&text(env, &stored)?, &text(env, &word)?))))
});

entry!(Java_hu_keyboard_proof_NativeCore_learned(env, stored: JString) -> jobjectArray {
    strings(&mut env, |env| Ok(memory::learned(&text(env, &stored)?)))
});

entry!(Java_hu_keyboard_proof_NativeCore_addClip(env, stored: JString, value: JString, now: jlong)
    -> jstring {
    string(&mut env, |env| {
        Ok(Some(memory::add_clip(&text(env, &stored)?, &text(env, &value)?, now)))
    })
});

entry!(Java_hu_keyboard_proof_NativeCore_pruneClips(env, stored: JString, now: jlong) -> jstring {
    string(&mut env, |env| Ok(Some(memory::prune_clips(&text(env, &stored)?, now))))
});

entry!(Java_hu_keyboard_proof_NativeCore_clipTexts(env, stored: JString, now: jlong)
    -> jobjectArray {
    strings(&mut env, |env| Ok(memory::clip_texts(&text(env, &stored)?, now)))
});

entry!(Java_hu_keyboard_proof_NativeCore_best(env, original: JString, known: jboolean,
    texts: JObjectArray, confidence: JFloatArray, flags: JFloatArray, strong: jboolean)
    -> jstring {
    string(&mut env, |env| {
        let original = text(env, &original)?;
        let texts = list(env, &texts)?;
        let mut scores = vec![0.0; texts.len()];
        let mut known_flags = vec![0.0; texts.len()];
        env.get_float_array_region(&confidence, 0, &mut scores)?;
        env.get_float_array_region(&flags, 0, &mut known_flags)?;
        let candidates: Vec<correct::Candidate> = texts.into_iter().zip(scores).zip(known_flags)
            .map(|((text, confidence), k)| correct::Candidate { text, confidence, known: k > 0.5 })
            .collect();
        Ok(correct::best(&original, known != 0, &candidates, strong != 0))
    })
});

// Kind: 0 accents only, 1 apostrophe only, 2 one edit, 3 two misses.
entry!(Java_hu_keyboard_proof_NativeCore_compare(env, kind: jni::sys::jint, a: JString,
    b: JString) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| -> Option<bool> {
        let (a, b) = (text(&mut env, &a).ok()?, text(&mut env, &b).ok()?);
        Some(match kind {
            0 => correct::accents_only(&a, &b),
            1 => correct::apostrophe_only(&a, &b),
            2 => correct::one_edit(&a, &b),
            _ => correct::two_misses(&a, &b),
        })
    }))
    .ok()
    .flatten()
    .unwrap_or(false) as jboolean
});

entry!(Java_hu_keyboard_proof_NativeCore_matchCase(env, original: JString, value: JString)
    -> jstring {
    string(&mut env, |env| {
        Ok(Some(correct::match_case(&text(env, &original)?, &text(env, &value)?)))
    })
});

entry!(Java_hu_keyboard_proof_NativeCore_lastWord(env, value: JString) -> jstring {
    string(&mut env, |env| Ok(Some(correct::last_word(&text(env, &value)?).to_owned())))
});
