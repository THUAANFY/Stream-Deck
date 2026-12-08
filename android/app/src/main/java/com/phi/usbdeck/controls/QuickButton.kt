package com.phi.usbdeck.controls

const val MAX_LAYOUT_CHARS = 5 * 1024 * 1024
const val MAX_ICON_DATA_CHARS = 65558 // 48 KiB PNG, base64 + data URL prefix.
data class QuickButton(
    val id: String, val label: String, val icon: String, val order: Int,
    val actionType: String = "application", val imageData: String? = null
)

fun validateLayout(buttons: List<QuickButton>): List<QuickButton> {
    require(buttons.size <= 64) { "Quá nhiều nút." }
    require(buttons.map { it.id }.distinct().size == buttons.size) { "ID nút bị trùng." }
    val sorted = buttons.sortedBy { it.order }
    sorted.forEachIndexed { index, button ->
        require(button.id.isNotBlank() && button.id.length <= 128 &&
            button.label.isNotBlank() && button.label.length <= 60 &&
            button.icon.isNotBlank() && button.icon.length <= 32 && button.order == index &&
            button.actionType.isNotBlank() && button.actionType.length <= 32 &&
            (button.imageData == null || (button.imageData.length <= MAX_ICON_DATA_CHARS && button.imageData.startsWith("data:image/png;base64,")))
        ) { "Dữ liệu nút không hợp lệ." }
    }
    return sorted
}
