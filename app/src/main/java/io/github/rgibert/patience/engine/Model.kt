package io.github.rgibert.patience.engine

import org.json.JSONObject

/** Pile indices shared with the Rust engine. */
object Piles {
    const val STOCK = 0
    const val WASTE = 1
    const val FOUNDATION_START = 2
    const val TABLEAU_START = 6
    const val COUNT = 13

    fun isFoundation(pile: Int) = pile in FOUNDATION_START until TABLEAU_START
    fun isTableau(pile: Int) = pile in TABLEAU_START until COUNT
}

data class CardModel(val suit: Int, val rank: Int, val faceUp: Boolean) {
    /** Stable 0..51 identity, used as the Compose key so cards animate between piles. */
    val id: Int get() = suit * 13 + rank - 1
    val isRed: Boolean get() = suit == 1 || suit == 2
    val suitSymbol: String get() = SUITS[suit]
    val rankLabel: String get() = RANKS[rank - 1]

    companion object {
        private val SUITS = listOf("♣", "♦", "♥", "♠")
        private val RANKS = listOf("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K")
    }
}

data class GameView(
    val seed: Long,
    val drawCount: Int,
    val score: Int,
    val moves: Int,
    val won: Boolean,
    val canUndo: Boolean,
    val canAutoComplete: Boolean,
    val piles: List<List<CardModel>>,
) {
    companion object {
        fun parse(json: String): GameView {
            val o = JSONObject(json)
            val pilesJson = o.getJSONArray("piles")
            val piles = (0 until pilesJson.length()).map { p ->
                val arr = pilesJson.getJSONArray(p)
                (0 until arr.length()).map { i ->
                    val c = arr.getJSONObject(i)
                    CardModel(c.getInt("s"), c.getInt("r"), c.getBoolean("u"))
                }
            }
            return GameView(
                seed = o.getLong("seed"),
                drawCount = o.getInt("draw_count"),
                score = o.getInt("score"),
                moves = o.getInt("moves"),
                won = o.getBoolean("won"),
                canUndo = o.getBoolean("can_undo"),
                canAutoComplete = o.getBoolean("can_auto_complete"),
                piles = piles,
            )
        }
    }
}

sealed interface HintModel {
    data class Move(val from: Int, val index: Int, val to: Int) : HintModel
    data object Draw : HintModel
    data object None : HintModel

    companion object {
        fun parse(json: String): HintModel {
            val o = JSONObject(json)
            return when (o.getString("type")) {
                "move" -> Move(o.getInt("from"), o.getInt("index"), o.getInt("to"))
                "draw" -> Draw
                else -> None
            }
        }
    }
}
