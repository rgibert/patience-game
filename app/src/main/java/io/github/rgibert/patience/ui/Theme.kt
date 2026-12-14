package io.github.rgibert.patience.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object TableColors {
    val Felt = Color(0xFF0B5D3B)
    val FeltDark = Color(0xFF07462C)
    val SlotOutline = Color(0x55FFFFFF)
    val CardFace = Color(0xFFFDFDF8)
    val CardEdge = Color(0xFF9E9E9E)
    val Red = Color(0xFFC62828)
    val Black = Color(0xFF1B1B1B)
    val BackPrimary = Color(0xFF1E4FA3)
    val BackSecondary = Color(0xFF173E82)
    val Highlight = Color(0xFFFFD54F)
}

private val colors = darkColorScheme(
    primary = Color(0xFFFFD54F),
    onPrimary = Color(0xFF1B1B1B),
    secondary = Color(0xFF8BC34A),
    background = TableColors.Felt,
    surface = Color(0xFF14382A),
    onSurface = Color(0xFFF1F1F1),
    surfaceContainer = TableColors.FeltDark,
)

@Composable
fun PatienceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
