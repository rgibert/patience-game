package io.github.rgibert.patience.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rgibert.patience.BuildConfig
import io.github.rgibert.patience.engine.CardModel
import io.github.rgibert.patience.engine.GameView
import io.github.rgibert.patience.engine.HintModel
import io.github.rgibert.patience.engine.Piles
import io.github.rgibert.patience.telemetry.Telemetry

// ---- Layout -----------------------------------------------------------------------------------

private data class TableLayout(
    val cardW: Dp,
    val cardH: Dp,
    val gap: Dp,
    val left: Dp,
    val top: Dp,
    val tableauTop: Dp,
    val bottom: Dp,
) {
    fun colX(col: Int): Dp = left + (cardW + gap) * col

    /** Top-left of the empty-pile slot for [pile]. */
    fun slot(pile: Int): Pair<Dp, Dp> = when {
        pile == Piles.STOCK -> colX(0) to top
        pile == Piles.WASTE -> colX(1) to top
        Piles.isFoundation(pile) -> colX(3 + pile - Piles.FOUNDATION_START) to top
        else -> colX(pile - Piles.TABLEAU_START) to tableauTop
    }

    companion object {
        const val ASPECT = 1.42f

        fun of(width: Dp, height: Dp): TableLayout {
            val gap = 4.dp
            val byWidth = (width - gap * 8) / 7
            // Leave room for the top row plus a reasonably fanned tableau in landscape.
            val byHeight = (height - gap * 4) / (ASPECT * 3.2f)
            val cardW = min(byWidth, byHeight)
            val cardH = cardW * ASPECT
            val left = (width - (cardW * 7 + gap * 6)) / 2
            return TableLayout(cardW, cardH, gap, left, gap, gap + cardH + gap * 3, height - gap)
        }
    }
}

private data class Placement(val card: CardModel, val pile: Int, val index: Int, val x: Dp, val y: Dp, val z: Float) {
    val draggable: Boolean get() = card.faceUp && pile != Piles.STOCK
}

private fun place(game: GameView, l: TableLayout): List<Placement> {
    val out = ArrayList<Placement>(52)
    for ((pile, cards) in game.piles.withIndex()) {
        val (sx, sy) = l.slot(pile)
        when {
            pile == Piles.WASTE -> {
                // Fan the top three cards in draw-three mode.
                val fan = if (game.drawCount == 3) minOf(3, cards.size) else 1
                val firstFanned = cards.size - fan
                cards.forEachIndexed { i, c ->
                    val dx = if (i > firstFanned) l.cardW * 0.28f * (i - firstFanned) else 0.dp
                    out += Placement(c, pile, i, sx + dx, sy, 100f + i)
                }
            }
            Piles.isTableau(pile) -> {
                val down = l.cardH * 0.11f
                val up = l.cardH * 0.27f
                val natural = cards.dropLast(1).fold(0.dp) { acc, c -> acc + if (c.faceUp) up else down }
                val available = l.bottom - l.tableauTop - l.cardH
                val squeeze = if (natural > available && natural > 0.dp) available / natural else 1f
                var y = sy
                cards.forEachIndexed { i, c ->
                    out += Placement(c, pile, i, sx, y, 300f + i)
                    y += (if (c.faceUp) up else down) * squeeze
                }
            }
            else -> cards.forEachIndexed { i, c ->
                out += Placement(c, pile, i, sx, sy, (if (pile == Piles.STOCK) 0f else 200f) + i)
            }
        }
    }
    return out
}

private data class DragState(val pile: Int, val index: Int, val offset: Offset)

// ---- Screen -----------------------------------------------------------------------------------

@Composable
fun GameScreen(vm: GameViewModel) {
    val game by vm.game.collectAsStateWithLifecycle()
    val elapsed by vm.elapsedSeconds.collectAsStateWithLifecycle()
    val hint by vm.hint.collectAsStateWithLifecycle()
    val autoCompleting by vm.autoCompleting.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var confirmNewGame by remember { mutableStateOf(false) }
    var winDismissed by remember(game.seed) { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        vm.setVisible(true)
        onPauseOrDispose { vm.setVisible(false) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(TableColors.Felt),
    ) {
        StatusBar(game, elapsed)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Table(game, hint, vm)
        }
        ActionBar(
            canUndo = game.canUndo && !autoCompleting,
            canFinish = game.canAutoComplete && !autoCompleting,
            onNew = { if (game.moves > 0 && !game.won) confirmNewGame = true else vm.newGame() },
            onUndo = vm::undo,
            onHint = vm::showHint,
            onFinish = vm::autoComplete,
            onSettings = { showSettings = true },
        )
    }

    if (confirmNewGame) {
        AlertDialog(
            onDismissRequest = { confirmNewGame = false },
            title = { Text("Start a new game?") },
            text = { Text("The current game will count as a loss.") },
            confirmButton = { TextButton(onClick = { confirmNewGame = false; vm.newGame() }) { Text("Deal") } },
            dismissButton = { TextButton(onClick = { confirmNewGame = false }) { Text("Keep playing") } },
        )
    }

    if (game.won && !winDismissed) {
        AlertDialog(
            onDismissRequest = { winDismissed = true },
            title = { Text("You won!") },
            text = {
                Text("Score ${game.score} · ${game.moves} moves · ${formatTime(elapsed)}\n\nBest score: ${stats.best}")
            },
            confirmButton = { TextButton(onClick = { vm.newGame() }) { Text("New game") } },
            dismissButton = { TextButton(onClick = { winDismissed = true }) { Text("Admire") } },
        )
    }

    if (showSettings) {
        SettingsDialog(vm, stats, onDismiss = { showSettings = false })
    }
}

private fun formatTime(seconds: Long) = "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
private fun StatusBar(game: GameView, elapsed: Long) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(TableColors.FeltDark)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val style = MaterialTheme.typography.titleSmall
        Text("Score ${game.score}", color = Color.White, style = style, fontWeight = FontWeight.SemiBold)
        Text("Moves ${game.moves}", color = Color.White, style = style)
        Text(formatTime(elapsed), color = Color.White, style = style)
    }
}

@Composable
private fun ActionBar(
    canUndo: Boolean,
    canFinish: Boolean,
    onNew: () -> Unit,
    onUndo: () -> Unit,
    onHint: () -> Unit,
    onFinish: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(TableColors.FeltDark)
            .navigationBarsPadding()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        BarButton("New", onClick = onNew)
        BarButton("Undo", enabled = canUndo, onClick = onUndo)
        BarButton("Hint", onClick = onHint)
        BarButton("Finish", enabled = canFinish, emphasised = canFinish, onClick = onFinish)
        BarButton("Settings", onClick = onSettings)
    }
}

@Composable
private fun BarButton(label: String, enabled: Boolean = true, emphasised: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(
            label,
            color = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                emphasised -> TableColors.Highlight
                else -> Color.White
            },
            fontWeight = if (emphasised) FontWeight.Bold else FontWeight.Medium,
            fontSize = 15.sp,
        )
    }
}

// ---- Table ------------------------------------------------------------------------------------

@Composable
private fun Table(game: GameView, hint: HintModel?, vm: GameViewModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = TableLayout.of(maxWidth, maxHeight)
        val density = LocalDensity.current
        val placements = remember(game, layout) { place(game, layout) }
        var drag by remember { mutableStateOf<DragState?>(null) }

        fun Dp.px() = with(density) { toPx() }

        val highlightedCards: Set<Int> = remember(hint, game) {
            when (hint) {
                is HintModel.Move -> buildSet {
                    game.piles[hint.from].drop(hint.index).forEach { add(it.id) }
                    game.piles[hint.to].lastOrNull()?.let { add(it.id) }
                }
                HintModel.Draw -> setOfNotNull(game.piles[Piles.STOCK].lastOrNull()?.id)
                else -> emptySet()
            }
        }
        val highlightedSlot: Int? = when (hint) {
            is HintModel.Move -> hint.to.takeIf { game.piles[it].isEmpty() }
            HintModel.Draw -> Piles.STOCK.takeIf { game.piles[it].isEmpty() }
            else -> null
        }

        // Empty-pile outlines.
        for (pile in 0 until Piles.COUNT) {
            if (pile == Piles.WASTE) continue
            val (x, y) = layout.slot(pile)
            val label = when {
                pile == Piles.STOCK -> if (game.piles[Piles.WASTE].isNotEmpty()) "↻" else ""
                Piles.isFoundation(pile) -> "A"
                else -> "K"
            }
            EmptySlot(
                layout.cardW,
                layout.cardH,
                label,
                highlighted = highlightedSlot == pile,
                modifier = Modifier
                    .offset(x, y)
                    .then(if (pile == Piles.STOCK) Modifier.clickable { vm.draw() } else Modifier),
            )
        }

        // Where to drop a dragged stack: the pile whose top card (or slot) it overlaps most.
        fun dropTarget(d: DragState): Int? {
            val lead = placements.firstOrNull { it.pile == d.pile && it.index == d.index } ?: return null
            val size = Size(layout.cardW.px(), layout.cardH.px())
            val dragged = Rect(Offset(lead.x.px(), lead.y.px()) + d.offset, size)
            var best: Int? = null
            var bestArea = 0f
            for (pile in Piles.FOUNDATION_START until Piles.COUNT) {
                if (pile == d.pile) continue
                val top = placements.lastOrNull { it.pile == pile }
                val (x, y) = top?.let { it.x to it.y } ?: layout.slot(pile)
                val r = Rect(Offset(x.px(), y.px()), size).intersect(dragged)
                val area = if (r.isEmpty) 0f else r.width * r.height
                if (area > bestArea) {
                    bestArea = area
                    best = pile
                }
            }
            return best
        }

        val stockOrigin = layout.slot(Piles.STOCK).let { (x, y) -> IntOffset(x.px().toInt(), y.px().toInt()) }

        for (p in placements) {
            androidx.compose.runtime.key(p.card.id) {
                PlacedCard(
                    p = p,
                    layout = layout,
                    origin = stockOrigin,
                    dragOffset = drag?.takeIf { it.pile == p.pile && p.index >= it.index }?.offset,
                    highlighted = p.card.id in highlightedCards,
                    onTap = { tapped ->
                        when {
                            tapped.pile == Piles.STOCK -> vm.draw()
                            tapped.card.faceUp -> vm.tap(tapped.pile, tapped.index)
                        }
                    },
                    onDragStart = { start ->
                        val pileSize = game.piles[start.pile].size
                        val topOnly = start.pile == Piles.WASTE || Piles.isFoundation(start.pile)
                        if (start.draggable && (!topOnly || start.index == pileSize - 1)) {
                            drag = DragState(start.pile, start.index, Offset.Zero)
                        }
                    },
                    onDrag = { delta -> drag = drag?.let { it.copy(offset = it.offset + delta) } },
                    onDragEnd = {
                        drag?.let { d ->
                            val target = dropTarget(d)
                            if (target != null) vm.drop(d.pile, d.index, target)
                        }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                )
            }
        }
    }
}

@Composable
private fun PlacedCard(
    p: Placement,
    layout: TableLayout,
    origin: IntOffset,
    dragOffset: Offset?,
    highlighted: Boolean,
    onTap: (Placement) -> Unit,
    onDragStart: (Placement) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val density = LocalDensity.current
    val target = with(density) { IntOffset(p.x.roundToPx(), p.y.roundToPx()) }
    // Cards start at the stock, so a fresh deal animates out onto the table.
    val anim = remember { Animatable(origin, IntOffset.VectorConverter) }

    LaunchedEffect(target, dragOffset) {
        if (dragOffset != null) {
            anim.snapTo(target + dragOffset.round())
        } else {
            anim.animateTo(target, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    val position = if (dragOffset != null) target + dragOffset.round() else anim.value
    val z = when {
        dragOffset != null -> 1000f + p.index
        anim.isRunning -> 600f + p.z
        else -> p.z
    }

    val current by rememberUpdatedState(p)
    val tap by rememberUpdatedState(onTap)
    val start by rememberUpdatedState(onDragStart)
    val move by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    val cancel by rememberUpdatedState(onDragCancel)

    val modifier = Modifier
        .offset { position }
        .zIndex(z)
        .pointerInput(p.card.id) { detectTapGestures(onTap = { tap(current) }) }
        .pointerInput(p.card.id) {
            detectDragGestures(
                onDragStart = { start(current) },
                onDragEnd = { end() },
                onDragCancel = { cancel() },
                onDrag = { change, amount ->
                    change.consume()
                    move(amount)
                },
            )
        }

    if (p.card.faceUp) {
        CardFace(p.card, layout.cardW, layout.cardH, highlighted, modifier)
    } else {
        CardBack(layout.cardW, layout.cardH, highlighted, modifier)
    }
}

// ---- Settings ---------------------------------------------------------------------------------

@Composable
private fun SettingsDialog(vm: GameViewModel, stats: Stats, onDismiss: () -> Unit) {
    var drawCount by remember { mutableStateOf(vm.settings.drawCount) }
    var telemetry by remember { mutableStateOf(vm.settings.telemetryEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column {
                Text("Draw from the stock", style = MaterialTheme.typography.titleSmall)
                listOf(1 to "One card (easier)", 3 to "Three cards (classic)").forEach { (n, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = drawCount == n, onClick = { drawCount = n }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = drawCount == n, onClick = { drawCount = n })
                        Text(label)
                    }
                }
                Text(
                    "Applies to the next deal.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                )

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Crash & performance reports", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (Telemetry.available) {
                                "Sends anonymous error and performance data to Sentry. Turning it on takes effect next launch."
                            } else {
                                "Not configured in this build."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = telemetry && Telemetry.available,
                        enabled = Telemetry.available,
                        onCheckedChange = {
                            telemetry = it
                            vm.setTelemetryEnabled(it)
                        },
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                val pct = if (stats.played > 0) stats.won * 100 / stats.played else 0
                Text("Statistics", style = MaterialTheme.typography.titleSmall)
                Text("Played ${stats.played} · Won ${stats.won} ($pct%) · Best score ${stats.best}")
                Spacer(Modifier.height(12.dp))
                Text(
                    "Version ${BuildConfig.APP_VERSION}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.settings.drawCount = drawCount
                onDismiss()
            }) { Text("Done") }
        },
        dismissButton = {
            TextButton(onClick = {
                onDismiss()
                vm.newGame(drawCount)
            }) { Text("Deal now") }
        },
    )
}
