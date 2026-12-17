package com.phi.usbdeck.dashboard

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun isMediaArtworkData(data: String): Boolean = data.length <= 4 * 1024 * 1024 + 23 &&
    listOf("png", "jpeg", "gif", "bmp").any { data.startsWith("data:image/$it;base64,") }

internal object MediaArtworkCache {
    private val images = object : LruCache<String, ImageBitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    suspend fun load(data: String?): ImageBitmap? = withContext(Dispatchers.Default) {
        if (data == null || !isMediaArtworkData(data)) return@withContext null
        images.get(data)?.let { return@withContext it }
        try {
            val bytes = Base64.decode(data.substringAfter(','), Base64.NO_WRAP)
            if (bytes.size > 3 * 1024 * 1024) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return@withContext null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() ?: return@withContext null
            images.put(data, bitmap)
            bitmap
        } catch (_: IllegalArgumentException) { null }
    }
}

@Composable
internal fun rememberMediaArtwork(data: String?): ImageBitmap? {
    val image = remember(data) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(data) { image.value = MediaArtworkCache.load(data) }
    return image.value
}
