package io.github.rgibert.patience.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rgibert.patience.engine.GameEngine
import io.github.rgibert.patience.engine.GameView
import io.github.rgibert.patience.engine.HintModel
import io.github.rgibert.patience.telemetry.Telemetry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

data class Stats(val played: Int, val won: Int, val best: Int)

class GameViewModel(app: Application) : AndroidViewModel(app) {
    val settings = Settings(app)

    private var engine: GameEngine
    private var winRecorded: Boolean

    private val _game: MutableStateFlow<GameView>
    val game: StateFlow<GameView>

    private val _elapsed = MutableStateFlow(0L)
    val elapsedSeconds: StateFlow<Long> = _elapsed.asStateFlow()

    private val _hint = MutableStateFlow<HintModel?>(null)
    val hint: StateFlow<HintModel?> = _hint.asStateFlow()

    private val _autoCompleting = MutableStateFlow(false)
    val autoCompleting: StateFlow<Boolean> = _autoCompleting.asStateFlow()

    private val _stats = MutableStateFlow(readStats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private var hintJob: Job? = null
    private var timerJob: Job? = null
    private var autoJob: Job? = null

    init {
        val restored = Telemetry.trace("game.restore", "game.load") { GameEngine.load(settings.savedGame) }
        if (restored != null) {
            engine = restored
            winRecorded = settings.savedWinRecorded
            _elapsed.value = settings.savedElapsed
        } else {
            engine = deal(settings.drawCount)
            winRecorded = false
        }
        _game = MutableStateFlow(engine.view())
        game = _game.asStateFlow()
    }

    private fun deal(drawCount: Int): GameEngine = Telemetry.trace("game.deal", "game.new") {
        settings.gamesPlayed += 1
        _stats.value = readStats()
        GameEngine.newGame(Random.nextLong(), drawCount)
    }

    private fun readStats() = Stats(settings.gamesPlayed, settings.gamesWon, settings.bestScore)

    // ---- Timer ----------------------------------------------------------------------------

    /** Called by the UI when the screen is resumed / paused, so the clock only runs while visible. */
    fun setVisible(visible: Boolean) {
        timerJob?.cancel()
        if (!visible) return
        timerJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000)
                val g = _game.value
                if (g.moves > 0 && !g.won) _elapsed.value += 1
            }
        }
    }

    // ---- Actions --------------------------------------------------------------------------

    private inline fun act(name: String, data: Map<String, Any> = emptyMap(), block: () -> Boolean): Boolean {
        if (_autoCompleting.value) return false
        clearHint()
        val ok = block()
        Telemetry.breadcrumb(name, data + ("ok" to ok))
        if (ok) refresh()
        return ok
    }

    fun draw() = act("draw") { engine.draw() }

    fun undo() = act("undo") { engine.undo() }

    /** Tap on a card: move it (and anything on top) wherever fits best. */
    fun tap(pile: Int, index: Int) = act("tap", mapOf("pile" to pile, "index" to index)) {
        engine.autoMove(pile, index)
    }

    /** Drag and drop. Returns whether the move was legal. */
    fun drop(from: Int, index: Int, to: Int) =
        act("drop", mapOf("from" to from, "index" to index, "to" to to)) { engine.move(from, index, to) }

    fun showHint() {
        if (_autoCompleting.value) return
        val h = engine.hint()
        Telemetry.breadcrumb("hint", mapOf("hint" to h.toString()))
        _hint.value = h
        hintJob?.cancel()
        hintJob = viewModelScope.launch {
            delay(2_500)
            _hint.value = null
        }
    }

    private fun clearHint() {
        hintJob?.cancel()
        _hint.value = null
    }

    fun autoComplete() {
        if (_autoCompleting.value || !_game.value.canAutoComplete) return
        clearHint()
        Telemetry.breadcrumb("auto_complete")
        _autoCompleting.value = true
        autoJob = viewModelScope.launch {
            try {
                Telemetry.trace("game.auto_complete", "game.auto") {
                    var steps = 0
                    while (isActive && steps < 200 && engine.autoCompleteStep()) {
                        steps++
                        refresh()
                        delay(90)
                    }
                }
            } finally {
                _autoCompleting.value = false
                refresh()
            }
        }
    }

    fun newGame(drawCount: Int = settings.drawCount) {
        autoJob?.cancel()
        clearHint()
        settings.drawCount = drawCount
        val old = engine
        engine = deal(drawCount)
        old.close()
        winRecorded = false
        _elapsed.value = 0
        Telemetry.breadcrumb("new_game", mapOf("draw" to drawCount))
        refresh()
        persist()
    }

    fun setTelemetryEnabled(enabled: Boolean) {
        settings.telemetryEnabled = enabled
        if (!enabled) Telemetry.shutdown()
        // Turning it back on takes effect on the next launch.
    }

    private fun refresh() {
        val v = engine.view()
        _game.value = v
        if (v.won && !winRecorded) {
            winRecorded = true
            settings.gamesWon += 1
            if (v.score > settings.bestScore) settings.bestScore = v.score
            _stats.value = readStats()
            Telemetry.breadcrumb("won", mapOf("score" to v.score, "moves" to v.moves, "seconds" to _elapsed.value))
            persist()
        }
    }

    fun persist() {
        Telemetry.trace("game.save", "game.persist") {
            settings.saveGame(engine.save(), _elapsed.value, winRecorded)
        }
    }

    override fun onCleared() {
        persist()
        engine.close()
    }
}
