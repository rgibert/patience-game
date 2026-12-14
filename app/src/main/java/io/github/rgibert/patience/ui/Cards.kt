package io.github.rgibert.patience.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.rgibert.patience.engine.CardModel

private fun cardShape(width: Dp) = RoundedCornerShape(width * 0.1f)

@Composable
fun CardFace(card: CardModel, width: Dp, height: Dp, highlighted: Boolean, modifier: Modifier = Modifier) {
    val shape = cardShape(width)
    val density = LocalDensity.current
    val color = if (card.isRed) TableColors.Red else TableColors.Black
    val cornerSize = with(density) { (width * 0.30f).toSp() }
    val centerSize = with(density) { (width * 0.50f).toSp() }
    Box(
        modifier
            .size(width, height)
            .clip(shape)
            .background(TableColors.CardFace)
            .border(
                if (highlighted) 3.dp else 0.75.dp,
                if (highlighted) TableColors.Highlight else TableColors.CardEdge,
                shape,
            ),
    ) {
        // Corner index: readable even when the card is mostly covered.
        Column(Modifier.padding(start = width * 0.07f, top = width * 0.02f)) {
            Text(
                card.rankLabel + card.suitSymbol,
                color = color,
                fontSize = cornerSize,
                fontWeight = FontWeight.Bold,
                lineHeight = cornerSize,
                softWrap = false,
            )
        }
        Text(
            card.suitSymbol,
            color = color,
            fontSize = centerSize,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(top = height * 0.18f),
        )
    }
}

@Composable
fun CardBack(width: Dp, height: Dp, highlighted: Boolean, modifier: Modifier = Modifier) {
    val shape = cardShape(width)
    Box(
        modifier
            .size(width, height)
            .clip(shape)
            .background(Color.White)
            .border(if (highlighted) 3.dp else 0.75.dp, if (highlighted) TableColors.Highlight else TableColors.CardEdge, shape)
            .padding(width * 0.06f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(cardShape(width * 0.8f))
                .background(
                    Brush.linearGradient(
                        0f to TableColors.BackPrimary,
                        0.5f to TableColors.BackSecondary,
                        1f to TableColors.BackPrimary,
                    ),
                ),
        )
    }
}

/** Outline marking an empty pile, with an optional faint label (e.g. "A", "K", "↻"). */
@Composable
fun EmptySlot(width: Dp, height: Dp, label: String, highlighted: Boolean, modifier: Modifier = Modifier) {
    val shape = cardShape(width)
    val density = LocalDensity.current
    Box(
        modifier
            .size(width, height)
            .clip(shape)
            .background(Color(0x22000000))
            .border(if (highlighted) 3.dp else 1.5.dp, if (highlighted) TableColors.Highlight else TableColors.SlotOutline, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = TableColors.SlotOutline, fontSize = with(density) { (width * 0.4f).toSp() })
    }
}
