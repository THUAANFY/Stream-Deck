package com.phi.usbdeck.dashboard

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.phi.usbdeck.ui.theme.DeckFonts

/** Fits bounded dashboard labels without clipping or introducing a nested scroll area. */
@Composable
fun AdaptiveText(
    text: String,
    modifier: Modifier = Modifier,
    maxFontSize: TextUnit = 16.sp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    maxLines: Int = 1,
    textAlign: TextAlign = TextAlign.Start
) {
    val resolvedStyle = remember(text, style) {
        if (style.fontFamily == DeckFonts.Heading) style.copy(fontFamily = DeckFonts.headingFor(text)) else style
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val availableWidth = constraints.maxWidth
        val availableHeight = constraints.maxHeight
        val font = remember(text, availableWidth, availableHeight, maxFontSize, maxLines, density, resolvedStyle) {
            var low = 1f
            var high = maxFontSize.value
            repeat(10) {
                val candidate = (low + high) / 2f
                val measured = measurer.measure(
                    AnnotatedString(text),
                    resolvedStyle.copy(fontSize = candidate.sp, lineHeight = (candidate * 1.35f).sp),
                    maxLines = maxLines, overflow = TextOverflow.Clip,
                    constraints = Constraints(maxWidth = availableWidth, maxHeight = availableHeight)
                )
                if (measured.hasVisualOverflow) high = candidate else low = candidate
            }
            low.sp
        }
        Text(text, Modifier.fillMaxWidth(), style = resolvedStyle, fontSize = font,
            lineHeight = (font.value * 1.35f).sp, color = color,
            maxLines = maxLines, textAlign = textAlign)
    }
}
