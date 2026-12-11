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
    val Background = Color(0xFF080B16)
    val Panel = Color(0xFF101829)
    val Tile = Color(0xFF0D1526)
    val Border = Color(0xFF26334E)
    val Text = Color(0xFFF4F7FF)
    val SecondaryText = Color(0xFFAAB9D3)
    val Accent = Color(0xFF51E9FF)
    val Blue = Color(0xFF4B7BFF)
    val Purple = Color(0xFFA279FF)
    val MainGradient = listOf(Accent, Blue, Purple)
    val ButtonGradient = listOf(Accent, Blue)
    val Charging = Color(0xFF7DE4AC)
    val Error = Color(0xFFFF8B90)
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
    primaryContainer = Color(0xFF153052),
    onPrimaryContainer = Color(0xFFBAF0FF),
    secondary = DeckStyle.Charging,
    secondaryContainer = Color(0xFF20333A),
    onSecondaryContainer = Color(0xFFE6F4FA),
    background = DeckStyle.Background,
    surface = DeckStyle.Panel,
    surfaceVariant = Color(0xFF1C2941),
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
