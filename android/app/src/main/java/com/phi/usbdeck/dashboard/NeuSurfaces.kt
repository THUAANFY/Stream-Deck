package com.phi.usbdeck.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.phi.usbdeck.ui.theme.DeckStyle

/** Local to Overview: the quick-button palette and theme remain independent. */
internal object NeuStyle {
    val Face = Color(0xFF1A211C)
    val Light = Color(0xFF455448)
    val Dark = Color(0xFF070B08)
    val Well = Color(0xFF0D130F)
    val Raised = listOf(Color(0xFF29332B), Color(0xFF19211B))
    val Edge = listOf(Light.copy(alpha = 0.60f), Dark.copy(alpha = 0.75f))
}

@Composable
internal fun NeuBoard(modifier: Modifier, compact: Boolean, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(if (compact) 18.dp else 24.dp)
    Surface(modifier, shape = shape, color = NeuStyle.Face, contentColor = DeckStyle.Text,
        shadowElevation = if (compact) 2.dp else 5.dp,
        border = BorderStroke(1.dp, Brush.linearGradient(NeuStyle.Edge))) {
        Box(modifier = Modifier.fillMaxSize().background(Brush.linearGradient(listOf(NeuStyle.Face, Color(0xFF141B16)))),
            content = content)
    }
}

internal fun Modifier.neuWell(radius: Dp = 16.dp): Modifier = drawWithCache {
    val bounds = Rect(Offset.Zero, size)
    val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
    onDrawBehind { drawNeuWell(bounds, corner, 5.dp.toPx()) }
}

/** A flat face with two soft offset shadows; pressing reverses the edge lighting. */
internal fun Modifier.neuMediaFace(pressed: Boolean, enabled: Boolean): Modifier = drawWithCache {
    val radius = size.minDimension / 2
    val bounds = Rect(Offset.Zero, size)
    val contrast = if (enabled) 1f else 0.4f
    val depth = minOf(4.dp.toPx(), radius * 0.16f)
    val offset = if (pressed) depth * 0.15f else depth * 0.65f
    val blur = if (pressed) depth * 0.35f else depth
    val shadowRadius = radius + blur
    val origin = Offset(size.width / 2, size.height / 2)
    val lightCenter = origin - Offset(offset, offset)
    val darkCenter = origin + Offset(offset, offset)
    fun shadow(color: Color, origin: Offset) = Brush.radialGradient(
        0f to color, (radius / shadowRadius).coerceIn(0f, 0.99f) to color,
        1f to Color.Transparent, center = origin, radius = shadowRadius
    )
    val light = shadow(NeuStyle.Light.copy(alpha = contrast * if (pressed) 0.08f else 0.42f), lightCenter)
    val dark = shadow(NeuStyle.Dark.copy(alpha = contrast * if (pressed) 0.14f else 0.8f), darkCenter)
    onDrawBehind {
        drawCircle(light, shadowRadius, lightCenter)
        drawCircle(dark, shadowRadius, darkCenter)
        if (pressed) {
            drawNeuWell(bounds, radius, depth * 0.75f, fill = NeuStyle.Face)
        } else {
            drawCircle(NeuStyle.Face, radius)
            drawCircle(Brush.linearGradient(listOf(
                NeuStyle.Light.copy(alpha = contrast * 0.24f), NeuStyle.Dark.copy(alpha = contrast * 0.4f)
            )), (radius - 0.5.dp.toPx()).coerceAtLeast(0f), style = Stroke(0.75.dp.toPx()))
        }
    }
}

internal fun Modifier.neuShortcutFace(pressed: Boolean, enabled: Boolean): Modifier = drawWithCache {
    val radius = minOf(7.dp.toPx(), size.minDimension * 0.16f)
    val depth = minOf(2.dp.toPx(), size.minDimension * 0.06f)
    val contrast = if (enabled) 1f else 0.4f
    onDrawBehind {
        if (pressed) drawNeuWell(Rect(Offset.Zero, size), radius, depth, NeuStyle.Face)
        else {
            drawRoundRect(NeuStyle.Light.copy(alpha = 0.22f * contrast), Offset(-depth, -depth), size, CornerRadius(radius))
            drawRoundRect(NeuStyle.Dark.copy(alpha = 0.65f * contrast), Offset(depth, depth), size, CornerRadius(radius))
            drawRoundRect(NeuStyle.Face, cornerRadius = CornerRadius(radius))
            drawRoundRect(Brush.linearGradient(listOf(NeuStyle.Light.copy(alpha = 0.2f * contrast),
                NeuStyle.Dark.copy(alpha = 0.45f * contrast))), cornerRadius = CornerRadius(radius), style = Stroke(0.75.dp.toPx()))
        }
    }
}

/** Four short, clipped edge gradients form a recess without stacked blur layers. */
internal fun DrawScope.drawNeuWell(bounds: Rect, radius: Float, depth: Float, fill: Color = NeuStyle.Well) {
    if (bounds.width <= 0 || bounds.height <= 0) return
    val path = Path().apply { addRoundRect(RoundRect(bounds, CornerRadius(radius, radius))) }
    val edge = depth.coerceAtMost(bounds.height / 3).coerceAtMost(bounds.width / 3)
    clipPath(path) {
        drawRect(fill, bounds.topLeft, bounds.size)
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent), bounds.top, bounds.top + edge),
            bounds.topLeft, Size(bounds.width, edge))
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), bounds.left, bounds.left + edge),
            bounds.topLeft, Size(edge, bounds.height))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, NeuStyle.Light.copy(alpha = 0.28f)), bounds.bottom - edge, bounds.bottom),
            Offset(bounds.left, bounds.bottom - edge), Size(bounds.width, edge))
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, NeuStyle.Light.copy(alpha = 0.22f)), bounds.right - edge, bounds.right),
            Offset(bounds.right - edge, bounds.top), Size(edge, bounds.height))
    }
    drawPath(path, Brush.linearGradient(listOf(NeuStyle.Dark, NeuStyle.Light.copy(alpha = 0.35f)),
        bounds.topLeft, bounds.bottomRight), style = Stroke(1.dp.toPx()))
}
