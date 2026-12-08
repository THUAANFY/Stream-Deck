package com.phi.usbdeck.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class QuickButtonTest {
    @Test fun layoutsWithManyThumbnailsExceedOldLimitAndStayBounded() {
        val image = "data:image/png;base64," + "A".repeat(65536)
        val buttons = List(64) { QuickButton("id-$it", "Nút $it", "browser", it, "link", image) }
        assertEquals(64, validateLayout(buttons).size)
        org.junit.Assert.assertTrue(buttons.sumOf { it.imageData!!.length } > 32768)
        org.junit.Assert.assertTrue(buttons.sumOf { it.imageData!!.length } < MAX_LAYOUT_CHARS)
        assertThrows(IllegalArgumentException::class.java) { validateLayout(listOf(buttons[0].copy(imageData = image + "A"))) }
        assertThrows(IllegalArgumentException::class.java) { validateLayout(listOf(buttons[0].copy(imageData = "file:///C:/icon.png"))) }
    }
    @Test fun emptyLayoutClearsAndOrderIsRespectedWithUnknownIconAllowed() {
        assertEquals(emptyList<QuickButton>(), validateLayout(emptyList()))
        val a = QuickButton("stable-a", "Ứng dụng", "future-icon", 0)
        val b = QuickButton("stable-b", "Thư mục", "folder", 1)
        assertEquals(listOf(a, b), validateLayout(listOf(b, a)))
    }
    @Test fun rejectsDuplicateIdsMissingFieldsAndBrokenOrder() {
        val a = QuickButton("id", "Tên", "app", 0)
        for (buttons in listOf(listOf(a, a.copy(order = 1)), listOf(a.copy(id = " ")),
            listOf(a.copy(order = 1)), listOf(a.copy(label = "")), List(65) { a })) {
            assertThrows(IllegalArgumentException::class.java) { validateLayout(buttons) }
        }
    }
}
