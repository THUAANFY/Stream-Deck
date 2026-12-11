package com.phi.usbdeck.controls

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import com.phi.usbdeck.ui.theme.DeckStyle

internal data class ButtonArtwork(
    val image: ImageBitmap?,
    val accent: Color,
    val gradient: List<Color>,
    val face: List<Color>,
    val pressedFace: List<Color>,
    val disconnectedFace: List<Color>
)

private fun createArtwork(image: ImageBitmap?, dominant: Int?): ButtonArtwork {
    val accent = dominant ?: DeckStyle.Accent.toArgb()
    fun face(strength: Float) = buttonFaceGradient(accent, DeckStyle.Panel.toArgb(), DeckStyle.Background.toArgb(), strength)
        .map { Color(it) }
    return ButtonArtwork(image, Color(accent), iconGradientStops(dominant).map { Color(it) },
        face(0.14f), face(0.20f), face(0.075f))
}

private val fallbackArtwork by lazy { createArtwork(null, null) }

/** Process-wide, content-addressed and bounded (~3.5 MiB of decoded pixels).
 * All hash/decode/color work stays off the UI thread, including cache misses on page changes. */
internal object ButtonArtworkCache {
    private val cache = LruCache<String, ButtonArtwork>(96)
    private val lock = Mutex()

    suspend fun load(data: String?): ButtonArtwork = withContext(Dispatchers.Default) {
        if (data == null || data.length > MAX_ICON_DATA_CHARS) return@withContext fallbackArtwork
        val key = MessageDigest.getInstance("SHA-256").digest(data.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        lock.withLock {
            cache.get(key) ?: run {
                val bitmap = decodeBitmap(data)
                val result = if (bitmap == null) fallbackArtwork else {
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    createArtwork(bitmap.asImageBitmap(), findIconAccent(pixels))
                }
                cache.put(key, result)
                result
            }
        }
    }
}

@Composable
internal fun rememberButtonArtwork(data: String?): ButtonArtwork {
    val result = remember(data) { mutableStateOf(fallbackArtwork) }
    LaunchedEffect(data) { result.value = ButtonArtworkCache.load(data) }
    return result.value
}

fun decodeButtonImage(data: String?): ImageBitmap? = decodeBitmap(data)?.asImageBitmap()

private fun decodeBitmap(data: String?): Bitmap? {
    if (data == null || data.length > MAX_ICON_DATA_CHARS || !data.startsWith("data:image/png;base64,")) return null
    return try {
        val bytes = Base64.decode(data.substringAfter(','), Base64.NO_WRAP)
        if (bytes.size > 48 * 1024 || bytes.size < 24 || !bytes.take(8).toByteArray().contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..96 || bounds.outHeight !in 1..96) return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: IllegalArgumentException) { null }
}
