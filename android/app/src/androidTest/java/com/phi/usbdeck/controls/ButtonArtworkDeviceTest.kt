package com.phi.usbdeck.controls

import androidx.compose.ui.graphics.toPixelMap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ButtonArtworkDeviceTest {
    @Test fun originalPixelsSurviveAndReplacingIconUsesItsOwnCachedArtwork() = runBlocking {
        // Reuse real existing thumbnails; do not generate image fixtures.
        val arguments = InstrumentationRegistry.getArguments()
        val first = arguments.getString("buttonIcon")
        val second = arguments.getString("secondIcon")
        assumeTrue("Requires two existing PNG thumbnails", first != null && second != null && first != second)
        val firstArtwork = ButtonArtworkCache.load(first)
        val secondArtwork = ButtonArtworkCache.load(second)
        assertNotSame(firstArtwork, secondArtwork)
        for ((data, artwork) in listOf(first to firstArtwork, second to secondArtwork)) {
            assertNotNull(artwork.image)
            val original = decodeButtonImage(data)!!.toPixelMap()
            val displayed = artwork.image!!.toPixelMap()
            assertEquals(original.width, displayed.width)
            assertEquals(original.height, displayed.height)
            for (y in 0 until original.height) for (x in 0 until original.width) {
                assertEquals(original[x, y], displayed[x, y])
            }
            assertSame(artwork, ButtonArtworkCache.load(String(data!!.toCharArray())))
        }
        assertSame(firstArtwork, ButtonArtworkCache.load(first))
    }
}
