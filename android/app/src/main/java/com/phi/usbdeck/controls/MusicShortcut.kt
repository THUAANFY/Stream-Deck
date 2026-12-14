package com.phi.usbdeck.controls

/** Display metadata only. URLs and execution stay on Windows. */
data class MusicShortcut(val id: String, val label: String, val source: String,
    val order: Int, val imageData: String? = null)

fun validateMusicLibrary(items: List<MusicShortcut>): List<MusicShortcut> {
    validateLayout(items.map { QuickButton(it.id, it.label, "music", it.order, "link", it.imageData) })
    require(items.all { it.source.isNotBlank() && it.source.length <= 253 &&
        it.source.none { character -> character.isISOControl() } }) { "Nguồn nhạc không hợp lệ." }
    return items.sortedBy { it.order }
}
