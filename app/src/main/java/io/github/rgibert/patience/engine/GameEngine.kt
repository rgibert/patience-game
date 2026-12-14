package io.github.rgibert.patience.engine

/**
 * Owns one native game. Not thread-safe: use it from a single thread (the main thread).
 * Call [close] when done; the native memory is not garbage collected.
 */
class GameEngine private constructor(private var handle: Long) : AutoCloseable {

    private fun h(): Long {
        check(handle != 0L) { "GameEngine used after close()" }
        return handle
    }

    fun view(): GameView = GameView.parse(NativeEngine.state(h()))
    fun save(): String = NativeEngine.save(h())
    fun hint(): HintModel = HintModel.parse(NativeEngine.hint(h()))
    fun draw(): Boolean = NativeEngine.draw(h())
    fun undo(): Boolean = NativeEngine.undo(h())
    fun move(from: Int, index: Int, to: Int): Boolean = NativeEngine.move(h(), from, index, to)
    fun autoMove(from: Int, index: Int): Boolean = NativeEngine.autoMove(h(), from, index)
    fun autoCompleteStep(): Boolean = NativeEngine.autoCompleteStep(h())

    override fun close() {
        if (handle != 0L) {
            NativeEngine.free(handle)
            handle = 0L
        }
    }

    companion object {
        fun newGame(seed: Long, drawCount: Int) = GameEngine(NativeEngine.newGame(seed, drawCount))

        /** Restores a saved game, or returns null if the save is missing or corrupt. */
        fun load(json: String?): GameEngine? {
            if (json.isNullOrBlank()) return null
            val handle = NativeEngine.load(json)
            return if (handle == 0L) null else GameEngine(handle)
        }
    }
}
