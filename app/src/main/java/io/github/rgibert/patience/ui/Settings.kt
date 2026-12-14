package io.github.rgibert.patience.ui

import android.content.Context
import androidx.core.content.edit

/** Small wrapper around SharedPreferences for settings, stats and the saved game. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("patience", Context.MODE_PRIVATE)

    var drawCount: Int
        get() = prefs.getInt(KEY_DRAW, 1)
        set(v) = prefs.edit { putInt(KEY_DRAW, v) }

    /** Whether the player allows Sentry crash and performance reporting. */
    var telemetryEnabled: Boolean
        get() = prefs.getBoolean(KEY_TELEMETRY, true)
        set(v) = prefs.edit { putBoolean(KEY_TELEMETRY, v) }

    var gamesPlayed: Int
        get() = prefs.getInt(KEY_PLAYED, 0)
        set(v) = prefs.edit { putInt(KEY_PLAYED, v) }

    var gamesWon: Int
        get() = prefs.getInt(KEY_WON, 0)
        set(v) = prefs.edit { putInt(KEY_WON, v) }

    var bestScore: Int
        get() = prefs.getInt(KEY_BEST, 0)
        set(v) = prefs.edit { putInt(KEY_BEST, v) }

    val savedGame: String? get() = prefs.getString(KEY_SAVE, null)
    val savedElapsed: Long get() = prefs.getLong(KEY_ELAPSED, 0L)
    val savedWinRecorded: Boolean get() = prefs.getBoolean(KEY_WIN_RECORDED, false)

    fun saveGame(json: String, elapsedSeconds: Long, winRecorded: Boolean) = prefs.edit {
        putString(KEY_SAVE, json)
        putLong(KEY_ELAPSED, elapsedSeconds)
        putBoolean(KEY_WIN_RECORDED, winRecorded)
    }

    private companion object {
        const val KEY_DRAW = "draw_count"
        const val KEY_TELEMETRY = "telemetry_enabled"
        const val KEY_PLAYED = "games_played"
        const val KEY_WON = "games_won"
        const val KEY_BEST = "best_score"
        const val KEY_SAVE = "saved_game"
        const val KEY_ELAPSED = "saved_elapsed"
        const val KEY_WIN_RECORDED = "saved_win_recorded"
    }
}
