package com.phi.usbdeck.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconAccentTest {
    @Test fun redLogoGradientKeepsItsIdentityAndHasABrighterStartAndVioletRedEnd() {
        val accent = extractIconAccent(IntArray(100) { 0xFFFF0000.toInt() })
        val stops = iconGradientStops(accent)
        assertEquals(3, stops.size)
        assertEquals(accent, stops[1])
        assertTrue(red(stops[0]) >= red(stops[1]) && green(stops[0]) > green(stops[1]))
        assertTrue(red(stops[2]) > blue(stops[2]) && blue(stops[2]) > green(stops[2]))
        assertTrue(red(stops[2]) < red(stops[1]))
        assertTrue(stops.all { it ushr 24 == 255 })
    }

    @Test fun neutralImageUsesTheCyanToBlueFallbackGradient() {
        val accent = extractIconAccent(IntArray(100) { 0xFF808080.toInt() })
        assertEquals(listOf(0xFF51E9FF.toInt(), 0xFF4B7BFF.toInt()), iconGradientStops(accent))
    }

    @Test fun transparentPixelsAndNeutralBackgroundDoNotOverrideRedLogo() {
        val pixels = IntArray(1000) { when {
            it < 600 -> 0x0000FF00 // fully transparent green must not count
            it < 850 -> 0xFFFFFFFF.toInt()
            it < 950 -> 0xFF191919.toInt()
            else -> 0xFFFF0000.toInt()
        } }
        val color = extractIconAccent(pixels)
        assertTrue(red(color) > 225 && green(color) < 70 && blue(color) < 70)
    }

    @Test fun saturatedBlueWinsOverGrayAndPaleBackground() {
        val pixels = IntArray(800) { when {
            it < 500 -> 0xFFE5EFF7.toInt()
            it < 700 -> 0xFF808080.toInt()
            else -> 0xFF0078FF.toInt()
        } }
        val color = extractIconAccent(pixels)
        assertTrue(blue(color) > 225 && blue(color) > red(color) * 2 && green(color) > 60)
    }

    @Test fun dominantHueIsKeptForMulticolorIconInsteadOfAveragingIntoGray() {
        val color = extractIconAccent(IntArray(100) { if (it < 65) 0xFFFF0000.toInt() else 0xFF00FFFF.toInt() })
        assertTrue(red(color) > 225 && green(color) < 70 && blue(color) < 70)
    }

    @Test fun monochromeMissingAndLowSaturationUseReadableFallback() {
        for (pixels in listOf(intArrayOf(), IntArray(100) { 0x00000000 },
            IntArray(100) { 0xFFFFFFFF.toInt() }, IntArray(100) { 0xFF000000.toInt() },
            IntArray(100) { 0xFF808080.toInt() }, IntArray(100) { 0xFF9BA4AD.toInt() })) {
            assertEquals(DEFAULT_ICON_ACCENT, extractIconAccent(pixels))
        }
    }

    @Test fun darkSaturatedColorIsLiftedAndInputPixelsAreUnchanged() {
        val original = IntArray(100) { 0xFF102080.toInt() }
        val color = extractIconAccent(original)
        assertTrue(blue(color) >= 229 && blue(color) > red(color) * 2)
        assertTrue(original.all { it == 0xFF102080.toInt() })
        assertEquals(color, extractIconAccent(original))
    }

    private fun red(color: Int) = color shr 16 and 255
    private fun green(color: Int) = color shr 8 and 255
    private fun blue(color: Int) = color and 255
}
