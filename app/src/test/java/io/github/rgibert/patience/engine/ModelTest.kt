package io.github.rgibert.patience.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the Kotlin side reads the JSON the Rust engine (engine/src/api.rs) produces. */
class ModelTest {
    private fun pile(vararg cards: String) = cards.joinToString(",", "[", "]")
    private fun card(s: Int, r: Int, u: Boolean) = """{"s":$s,"r":$r,"u":$u}"""

    @Test
    fun parsesGameView() {
        val piles = List(13) { pile() }.toMutableList()
        piles[Piles.TABLEAU_START] = pile(card(0, 13, false), card(2, 12, true))
        piles[Piles.WASTE] = pile(card(1, 1, true))
        val json = """
            {"seed":42,"draw_count":3,"score":15,"moves":7,"won":false,
             "can_undo":true,"can_auto_complete":false,"piles":[${piles.joinToString(",")}]}
        """.trimIndent()

        val v = GameView.parse(json)

        assertEquals(42L, v.seed)
        assertEquals(3, v.drawCount)
        assertEquals(15, v.score)
        assertEquals(7, v.moves)
        assertTrue(v.canUndo)
        assertFalse(v.won)
        assertEquals(13, v.piles.size)
        assertEquals(listOf(CardModel(0, 13, false), CardModel(2, 12, true)), v.piles[Piles.TABLEAU_START])
        assertEquals(CardModel(1, 1, true), v.piles[Piles.WASTE].single())
    }

    @Test
    fun parsesHints() {
        assertEquals(HintModel.Move(6, 2, 9), HintModel.parse("""{"type":"move","from":6,"index":2,"to":9}"""))
        assertEquals(HintModel.Draw, HintModel.parse("""{"type":"draw"}"""))
        assertEquals(HintModel.None, HintModel.parse("""{"type":"none"}"""))
    }

    @Test
    fun cardIdentityAndLabels() {
        val ids = (0..3).flatMap { s -> (1..13).map { r -> CardModel(s, r, true).id } }
        assertEquals((0 until 52).toList(), ids)
        assertEquals("10", CardModel(2, 10, true).rankLabel)
        assertEquals("♥", CardModel(2, 10, true).suitSymbol)
        assertTrue(CardModel(1, 5, true).isRed)
        assertFalse(CardModel(3, 5, true).isRed)
    }

    @Test
    fun pileRanges() {
        assertTrue((2..5).all(Piles::isFoundation))
        assertTrue((6..12).all(Piles::isTableau))
        assertFalse(Piles.isTableau(Piles.WASTE))
    }
}
