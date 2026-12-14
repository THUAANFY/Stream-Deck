package com.phi.usbdeck.controls

import org.junit.Assert.*
import org.junit.Test

class MusicShortcutTest {
    @Test fun musicOrderAndIdsAreIndependentFromTwentyFourQuickSlots() {
        val items = List(64) { MusicShortcut("music-$it", "Nhạc $it", "Spotify", it) }
        assertEquals(items, validateMusicLibrary(items.reversed()))
        assertTrue(validateMusicLibrary(emptyList()).isEmpty())
        for (invalid in listOf(items + items.first(), items.take(2).map { it.copy(id = "same") },
            listOf(items.first().copy(order = 1)), listOf(items.first().copy(source = "")))) {
            assertTrue(runCatching { validateMusicLibrary(invalid) }.isFailure)
        }
    }
}
