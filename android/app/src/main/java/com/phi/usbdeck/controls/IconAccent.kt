package com.phi.usbdeck.controls

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal const val DEFAULT_ICON_ACCENT = 0xFF4DE888.toInt()

/** Static diagonal palette, computed with the thumbnail and cached with its content. */
internal fun iconGradientStops(accent: Int?): List<Int> {
    if (accent == null) return listOf(0xFF16B87A.toInt(), DEFAULT_ICON_ACCENT, 0xFFB3F45B.toInt())
    val r = (accent shr 16 and 255) / 255f
    val g = (accent shr 8 and 255) / 255f
    val b = (accent and 255) / 255f
    val high = maxOf(r, g, b)
    val delta = high - minOf(r, g, b)
    val h = hue(r, g, b, high, delta)
    val saturation = if (high > 0) delta / high else 0f
    val bright = hsvColor(h, saturation * 0.70f, 1f)
    // A small hue shift makes the deep end richer without losing the logo's identity.
    val shift = when {
        h < 60 || h > 300 -> -10f // red -> red-pink
        h in 180f..280f -> 10f // blue -> deeper blue, rather than cyan
        else -> 0f
    }
    val deep = hsvColor((h + shift + 360) % 360, saturation.coerceAtLeast(0.75f), (high * 0.78f).coerceAtLeast(0.65f))
    return listOf(bright, accent, deep)
}

/** Small, bounded histogram on the already downsized image. Transparent and neutral
 * backgrounds don't get a vote; the strongest chromatic cluster wins over RGB averaging. */
internal fun extractIconAccent(pixels: IntArray): Int = findIconAccent(pixels) ?: DEFAULT_ICON_ACCENT

/** Null distinguishes a neutral image from a genuinely green logo. */
internal fun findIconAccent(pixels: IntArray): Int? {
    val weights = DoubleArray(24)
    val reds = DoubleArray(24)
    val greens = DoubleArray(24)
    val blues = DoubleArray(24)
    var visible = 0
    var chromatic = 0
    for (pixel in pixels) {
        val alpha = pixel ushr 24
        if (alpha < 128) continue
        visible++
        val r = (pixel shr 16 and 255) / 255f
        val g = (pixel shr 8 and 255) / 255f
        val b = (pixel and 255) / 255f
        val high = maxOf(r, g, b)
        val low = minOf(r, g, b)
        val delta = high - low
        val saturation = if (high == 0f) 0f else delta / high
        if (saturation < 0.35f || high < 0.20f || (high + low) / 2 > 0.88f) continue
        chromatic++
        val hue = hue(r, g, b, high, delta)
        val bucket = ((hue + 7.5f) / 15).toInt() % 24
        val weight = (alpha / 255.0) * saturation * saturation
        weights[bucket] += weight
        reds[bucket] += r * weight
        greens[bucket] += g * weight
        blues[bucket] += b * weight
    }
    if (chromatic < max(2, (visible * 0.015f).roundToInt())) return null
    val bucket = weights.indices.maxBy { weights[it] }
    val weight = weights[bucket]
    if (weight == 0.0) return null
    val r = (reds[bucket] / weight).toFloat()
    val g = (greens[bucket] / weight).toFloat()
    val b = (blues[bucket] / weight).toFloat()
    val high = maxOf(r, g, b)
    val delta = high - minOf(r, g, b)
    val hue = hue(r, g, b, high, delta)
    // Lift dark logo colors for a readable thin border; never recolor the image itself.
    val saturation = (delta / high).coerceIn(0.60f, 0.90f)
    val value = high.coerceAtLeast(0.90f)
    return hsvColor(hue, saturation, value)
}

/** Opaque charcoal face: more tint in the upper corner, less toward the bottom. */
internal fun buttonFaceGradient(accent: Int, panel: Int, background: Int, strength: Float): List<Int> = listOf(
    mixColor(panel, accent, strength),
    mixColor(panel, accent, strength * 0.50f),
    mixColor(background, accent, strength * 0.16f)
)

private fun mixColor(base: Int, tint: Int, amount: Float): Int {
    val fraction = amount.coerceIn(0f, 1f)
    fun channel(shift: Int): Int {
        val start = base shr shift and 255
        return (start + ((tint shr shift and 255) - start) * fraction).roundToInt().coerceIn(0, 255)
    }
    return (255 shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

private fun hsvColor(hue: Float, saturation: Float, value: Float): Int {
    val c = value * saturation
    val x = c * (1 - abs((hue / 60) % 2 - 1))
    val m = value - c
    val rgb = when (hue.toInt() / 60) {
        0 -> floatArrayOf(c, x, 0f)
        1 -> floatArrayOf(x, c, 0f)
        2 -> floatArrayOf(0f, c, x)
        3 -> floatArrayOf(0f, x, c)
        4 -> floatArrayOf(x, 0f, c)
        else -> floatArrayOf(c, 0f, x)
    }
    return (255 shl 24) or (((rgb[0] + m) * 255).roundToInt().coerceIn(0, 255) shl 16) or
        (((rgb[1] + m) * 255).roundToInt().coerceIn(0, 255) shl 8) or
        ((rgb[2] + m) * 255).roundToInt().coerceIn(0, 255)
}

private fun hue(r: Float, g: Float, b: Float, high: Float, delta: Float): Float {
    if (delta == 0f) return 0f
    val sector = when (high) { r -> (g - b) / delta; g -> (b - r) / delta + 2; else -> (r - g) / delta + 4 }
    return (sector * 60 + 360) % 360
}
