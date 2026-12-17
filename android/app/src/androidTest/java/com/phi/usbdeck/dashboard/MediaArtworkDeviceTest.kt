package com.phi.usbdeck.dashboard

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

internal fun mediaArtworkFixture(name: String): String? {
    val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "media-artwork-fixture.json")
    return if (file.exists()) JSONObject(file.readText()).optString(name).takeIf { it.isNotEmpty() } else null
}

@RunWith(AndroidJUnit4::class)
class MediaArtworkDeviceTest {
    @Test fun realSourcePixelsSurviveDecodingAndInvalidImagesStayOptional() = runBlocking {
        org.junit.Assume.assumeTrue("Requires existing real image fixtures",
            listOf("mediaThumbnail", "squareThumbnail", "originalThumbnail").all { mediaArtworkFixture(it) != null })
        for (name in listOf("mediaThumbnail", "squareThumbnail", "originalThumbnail")) {
            val data = requireNotNull(mediaArtworkFixture(name))
            val bytes = android.util.Base64.decode(data.substringAfter(','), android.util.Base64.NO_WRAP)
            val dimensions = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, dimensions)
            val decoded = requireNotNull(MediaArtworkCache.load(data))
            assertEquals(dimensions.outWidth, decoded.width)
            assertEquals(dimensions.outHeight, decoded.height)
            if (decoded.width * decoded.height * 4 <= 4 * 1024 * 1024)
                assertSame(decoded, MediaArtworkCache.load(data))
            android.util.Log.i("UsbDeckMediaThumbnail", "DECODE_PIXELS $name encoded=${dimensions.outWidth}x${dimensions.outHeight} bitmap=${decoded.width}x${decoded.height} bytes=${bytes.size}")
        }
        assertNull(MediaArtworkCache.load("data:image/jpeg;base64,broken"))
        assertNull(MediaArtworkCache.load(null))
    }
}
