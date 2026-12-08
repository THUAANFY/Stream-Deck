package com.phi.usbdeck.controls

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

fun decodeButtonImage(data: String?): ImageBitmap? {
    if (data == null || data.length > MAX_ICON_DATA_CHARS || !data.startsWith("data:image/png;base64,")) return null
    return try {
        val bytes = Base64.decode(data.substringAfter(','), Base64.NO_WRAP)
        if (bytes.size > 48 * 1024 || bytes.size < 24 || !bytes.take(8).toByteArray().contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..96 || bounds.outHeight !in 1..96) return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: IllegalArgumentException) { null }
}
