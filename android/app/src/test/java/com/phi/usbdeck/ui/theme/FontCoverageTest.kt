package com.phi.usbdeck.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontCoverageTest {
    @Test fun suppliedDisplayFontCoversDashboardHeadingsAndVietnameseLetters() {
        for (heading in listOf("USB Deck", "Điều khiển nhanh", "Tháng 12, 2026", "Âm lượng", "Đã đầy")) {
            assertTrue("Missing heading glyph: $heading", lcValorSupports(heading))
        }
        assertTrue(lcValorSupports((0x1EA0..0x1EF9).map(Int::toChar).joinToString("")))
    }

    @Test fun unsupportedCharactersTriggerWholeHeadingFallback() {
        assertFalse(lcValorSupports("USB Deck 中文"))
        assertFalse(lcValorSupports("USB Deck 🎛️"))
    }
}
