//! JNI entry points for `io.github.rgibert.patience.engine.NativeEngine`.
//!
//! A game lives on the Rust heap; Kotlin holds an opaque `Long` handle and must call
//! `free` exactly once. Every entry point catches panics and turns them into a Java
//! `IllegalStateException`, so a bug in the engine surfaces as a normal (reportable)
//! exception instead of aborting the process.

use crate::api;
use crate::game::{Game, Move};
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn guard<T>(env: &mut JNIEnv, default: T, f: impl FnOnce(&mut JNIEnv) -> T) -> T {
    match catch_unwind(AssertUnwindSafe(|| f(env))) {
        Ok(v) => v,
        Err(e) => {
            let msg = e
                .downcast_ref::<&str>()
                .map(|s| s.to_string())
                .or_else(|| e.downcast_ref::<String>().cloned())
                .unwrap_or_else(|| "unknown panic".into());
            let _ = env.throw_new(
                "java/lang/IllegalStateException",
                format!("patience engine panic: {msg}"),
            );
            default
        }
    }
}

/// # Safety
/// `handle` must be a live pointer produced by `newGame`/`load` and not yet freed.
unsafe fn game<'a>(handle: jlong) -> &'a mut Game {
    assert!(handle != 0, "null game handle");
    &mut *(handle as *mut Game)
}

fn into_handle(g: Game) -> jlong {
    Box::into_raw(Box::new(g)) as jlong
}

fn to_jstring(env: &mut JNIEnv, s: String) -> jstring {
    env.new_string(s)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn b(v: bool) -> jboolean {
    if v {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

fn idx(v: jint) -> usize {
    usize::try_from(v).unwrap_or(usize::MAX)
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_newGame(
    mut env: JNIEnv,
    _class: JClass,
    seed: jlong,
    draw_count: jint,
) -> jlong {
    guard(&mut env, 0, |_| {
        into_handle(Game::new(seed as u64, draw_count as u8))
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_load(
    mut env: JNIEnv,
    _class: JClass,
    json: JString,
) -> jlong {
    guard(&mut env, 0, |env| {
        let s: String = match env.get_string(&json) {
            Ok(s) => s.into(),
            Err(_) => return 0,
        };
        api::load_json(&s).map(into_handle).unwrap_or(0)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_free(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    guard(&mut env, (), |_| {
        if handle != 0 {
            // SAFETY: handle came from Box::into_raw and Kotlin frees it exactly once.
            drop(unsafe { Box::from_raw(handle as *mut Game) });
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_state(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let s = api::view_json(unsafe { game(handle) });
        to_jstring(env, s)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_save(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let s = api::save_json(unsafe { game(handle) });
        to_jstring(env, s)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_hint(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jstring {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let s = api::hint_json(unsafe { game(handle) });
        to_jstring(env, s)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_draw(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jboolean {
    guard(&mut env, JNI_FALSE, |_| b(unsafe { game(handle) }.draw()))
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_undo(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jboolean {
    guard(&mut env, JNI_FALSE, |_| b(unsafe { game(handle) }.undo()))
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_move(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    from: jint,
    index: jint,
    to: jint,
) -> jboolean {
    guard(&mut env, JNI_FALSE, |_| {
        let m = Move {
            from: idx(from),
            index: idx(index),
            to: idx(to),
        };
        b(unsafe { game(handle) }.apply_move(m))
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_autoMove(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    from: jint,
    index: jint,
) -> jboolean {
    guard(&mut env, JNI_FALSE, |_| {
        b(unsafe { game(handle) }.auto_move(idx(from), idx(index)))
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_rgibert_patience_engine_NativeEngine_autoCompleteStep(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jboolean {
    guard(&mut env, JNI_FALSE, |_| {
        b(unsafe { game(handle) }.auto_complete_step())
    })
}
