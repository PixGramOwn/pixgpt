package com.example.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PixGramColorScheme = darkColorScheme(
    primary = PixGramBTN,
    onPrimary = PixGramTEXT_WHITE,
    secondary = PixGramBADGE,
    background = PixGramBG,
    onBackground = PixGramTEXT_WHITE,
    surface = PixGramCARD,
    onSurface = PixGramTEXT_WHITE,
    surfaceVariant = IOSCellHighlight,
    onSurfaceVariant = PixGramTEXT_DIM,
    // Dialogs / menus / bottom sheets pick these roles — iOS "elevated" gray instead of M3 purple tint.
    surfaceContainerLowest = Color(0xFF070707),
    surfaceContainerLow = Color(0xFF0D0D0F),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1E1E21),
    surfaceContainerHighest = Color(0xFF28282B),
    outline = IOSSeparator,
    outlineVariant = IOSSeparator,
    error = PixGramBE
)

// iOS corner language: soft, generously rounded.
private val IOSShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val IOSSelectionColors = TextSelectionColors(
    handleColor = PixGramBF,
    backgroundColor = PixGramBF.copy(alpha = 0.35f)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Force dark theme
    dynamicColor: Boolean = false, // Disable dynamic color overrides
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PixGramColorScheme,
        typography = Typography,
        shapes = IOSShapes
    ) {
        // No Material ripple anywhere: every clickable gets the iOS press highlight instead.
        // Weak phones (or "Yengil rejim" switched on in Settings) get a lighter UI: no blur-like
        // gradients, no shadows, no parallax dim, shorter transitions. See LocalLowEndDevice.
        val lite = rememberLiteMode()
        CompositionLocalProvider(
            LocalIndication provides IOSIndication,
            LocalTextSelectionColors provides IOSSelectionColors,
            LocalLowEndDevice provides lite,
            content = content
        )
    }
}
