package io.github.rgibert.patience.engine

/**
 * Raw JNI bindings to the Rust engine in `engine/src/jni_bridge.rs`.
 * Use [GameEngine] instead of calling these directly.
 */
internal object NativeEngine {
    init {
        System.loadLibrary("patience_engine")
    }

    @JvmStatic external fun newGame(seed: Long, drawCount: Int): Long
    @JvmStatic external fun load(json: String): Long
    @JvmStatic external fun free(handle: Long)
    @JvmStatic external fun state(handle: Long): String
    @JvmStatic external fun save(handle: Long): String
    @JvmStatic external fun hint(handle: Long): String
    @JvmStatic external fun draw(handle: Long): Boolean
    @JvmStatic external fun undo(handle: Long): Boolean
    @JvmStatic external fun move(handle: Long, from: Int, index: Int, to: Int): Boolean
    @JvmStatic external fun autoMove(handle: Long, from: Int, index: Int): Boolean
    @JvmStatic external fun autoCompleteStep(handle: Long): Boolean
}
