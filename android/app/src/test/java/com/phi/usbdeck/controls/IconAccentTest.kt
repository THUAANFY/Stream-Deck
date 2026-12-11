package com.phi.usbdeck.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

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

    @Test fun neutralImageUsesTheThemeGreenFallbackGradient() {
        val accent = findIconAccent(IntArray(100) { 0xFF808080.toInt() })
        assertNull(accent)
        assertEquals(listOf(0xFF16B87A.toInt(), 0xFF4DE888.toInt(), 0xFFB3F45B.toInt()), iconGradientStops(accent))
    }

    @Test fun actualGreenLogoIsNotMistakenForMissingColor() {
        val stops = iconGradientStops(DEFAULT_ICON_ACCENT)
        assertEquals(DEFAULT_ICON_ACCENT, stops[1])
        assertNotEquals(iconGradientStops(null), stops)
        assertTrue(stops.all { green(it) > red(it) && green(it) > blue(it) })
    }

    @Test fun blueGradientStaysBlueIncludingItsDeepCorner() {
        val accent = findIconAccent(IntArray(100) { 0xFF0078FF.toInt() })!!
        assertTrue(iconGradientStops(accent).all { blue(it) > green(it) && blue(it) > red(it) })
    }

    @Test fun faceKeepsLogoHueAndDimsWithoutLosingItWhenDisconnected() {
        for (accent in listOf(0xFFFF1919.toInt(), 0xFF1978FF.toInt())) {
            val normal = buttonFaceGradient(accent, panel, background, 0.14f)
            val pressed = buttonFaceGradient(accent, panel, background, 0.20f)
            val disconnected = buttonFaceGradient(accent, panel, background, 0.075f)
            fun chroma(color: Int) = if (red(accent) > blue(accent)) red(color) - blue(color) else blue(color) - red(color)
            for (index in normal.indices) {
                assertTrue(chroma(disconnected[index]) > 0)
                assertTrue(chroma(pressed[index]) > chroma(normal[index]))
                assertTrue(chroma(normal[index]) > chroma(disconnected[index]))
                assertTrue(luminance(pressed[index]) > luminance(normal[index]))
                assertTrue(luminance(normal[index]) > luminance(disconnected[index]))
            }
            assertTrue(chroma(normal.first()) > chroma(normal.last()))
        }
    }

    @Test fun lightLabelsHaveReadableContrastOnAllFaceStatesAndHues() {
        val accents = listOf(0xFFFF1919.toInt(), 0xFF1978FF.toInt(), 0xFFFFFF19.toInt(),
            0xFF19FFFF.toInt(), 0xFFFF19FF.toInt(), DEFAULT_ICON_ACCENT)
        for (accent in accents) for (strength in listOf(0.075f, 0.14f, 0.20f)) {
            for (face in buttonFaceGradient(accent, panel, background, strength)) {
                val contrast = (luminance(0xFFF0F4EF.toInt()) + 0.05) / (luminance(face) + 0.05)
                assertTrue("Label contrast: $contrast", contrast >= 4.5)
            }
        }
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
    private val panel = 0xFF141915.toInt()
    private val background = 0xFF0B0E0C.toInt()
    private fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(red(color)) + 0.7152 * linear(green(color)) + 0.0722 * linear(blue(color))
    }
}
