//! Patience (Klondike solitaire) engine.
//!
//! The rules live in [`game`]; [`api`] is a small handle-based facade that the JNI layer in
//! [`jni_bridge`] exposes to the Android app (`io.github.rgibert.patience.engine.NativeEngine`).

pub mod api;
pub mod game;
mod jni_bridge;

pub use game::{Card, Game, Hint, Move};
