package com.phi.usbdeck.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.R

object DeckFonts {
    val Heading = FontFamily(Font(R.font.lc_valor_display_regular, FontWeight.Normal))
    val Content = FontFamily(Font(R.font.faculty_glyphic_vn_regular, FontWeight.Normal))

    fun headingFor(text: String): FontFamily = if (lcValorSupports(text)) Heading else Content
}

/** Shared dashboard tokens; no per-page palette or cell geometry. */
object DeckStyle {
    val Background = Color(0xFF0B0E0C)
    val Panel = Color(0xFF141915)
    val Tile = Panel
    val Border = Color(0xFF2A352D)
    val Text = Color(0xFFF0F4EF)
    val SecondaryText = Color(0xFFABB8AC)
    val AccentDeep = Color(0xFF16B87A)
    val Accent = Color(0xFF4DE888)
    val AccentLight = Color(0xFFB3F45B)
    val MainGradient = listOf(AccentDeep, Accent, AccentLight)
    val ButtonGradient = MainGradient
    val Charging = Accent
    val Error = Text
    val Radius = 16.dp
    val CellRadius = 12.dp
    val BorderWidth = 1.dp
    val NeonWidth = 1.25.dp
    val Gap = 8.dp
    val CompactGap = 4.dp
}

private val DarkColorScheme = darkColorScheme(
    primary = DeckStyle.Accent,
    onPrimary = DeckStyle.Background,
    primaryContainer = Color(0xFF193524),
    onPrimaryContainer = DeckStyle.Text,
    secondary = DeckStyle.AccentLight,
    secondaryContainer = Color(0xFF1D2B20),
    onSecondaryContainer = DeckStyle.Text,
    tertiary = DeckStyle.AccentDeep,
    background = DeckStyle.Background,
    surface = DeckStyle.Panel,
    surfaceVariant = DeckStyle.Border,
    outline = DeckStyle.Border,
    error = DeckStyle.Error,
    onBackground = DeckStyle.Text,
    onSurface = DeckStyle.Text,
    onSurfaceVariant = DeckStyle.SecondaryText
)

private fun contentStyle(size: Int) = TextStyle(fontFamily = DeckFonts.Content, fontWeight = FontWeight.Normal,
    fontSynthesis = FontSynthesis.None, fontSize = size.sp, lineHeight = (size * 1.35f).sp,
    fontFeatureSettings = "tnum")

private fun headingStyle(size: Int) = contentStyle(size).copy(fontFamily = DeckFonts.Heading)

private val DeckTypography = Typography(
    // The large display is the clock; it is content rather than a heading.
    displayLarge = contentStyle(96).copy(letterSpacing = (-2).sp),
    displayMedium = headingStyle(45), displaySmall = headingStyle(36),
    headlineLarge = contentStyle(36), headlineMedium = headingStyle(28), headlineSmall = headingStyle(24),
    titleLarge = headingStyle(22), titleMedium = headingStyle(16), titleSmall = headingStyle(14),
    bodyLarge = contentStyle(16), bodyMedium = contentStyle(14), bodySmall = contentStyle(12),
    labelLarge = contentStyle(12), labelMedium = contentStyle(11), labelSmall = contentStyle(10)
)

@Composable
fun USBDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColorScheme, typography = DeckTypography, content = content)
}
