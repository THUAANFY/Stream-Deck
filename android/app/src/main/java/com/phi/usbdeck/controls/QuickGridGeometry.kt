package com.phi.usbdeck.controls

const val QUICK_GRID_COLUMNS = 8
const val QUICK_GRID_ROWS = 3
const val MAX_VISIBLE_BUTTONS = QUICK_GRID_COLUMNS * QUICK_GRID_ROWS

internal data class QuickGridGeometry(val sidePx: Int, val gapPx: Int) {
    val widthPx get() = sidePx * QUICK_GRID_COLUMNS + gapPx * (QUICK_GRID_COLUMNS - 1)
    val heightPx get() = sidePx * QUICK_GRID_ROWS + gapPx * (QUICK_GRID_ROWS - 1)
}

/** Integer pixels keep every key exactly square and prevent rounding across the last row. */
internal fun quickGridGeometry(widthPx: Int, heightPx: Int, requestedGapPx: Int): QuickGridGeometry {
    require(widthPx >= 0 && heightPx >= 0 && requestedGapPx >= 0)
    val gap = minOf(requestedGapPx,
        ((widthPx - QUICK_GRID_COLUMNS) / (QUICK_GRID_COLUMNS - 1)).coerceAtLeast(0),
        ((heightPx - QUICK_GRID_ROWS) / (QUICK_GRID_ROWS - 1)).coerceAtLeast(0))
    val side = minOf((widthPx - gap * (QUICK_GRID_COLUMNS - 1)) / QUICK_GRID_COLUMNS,
        (heightPx - gap * (QUICK_GRID_ROWS - 1)) / QUICK_GRID_ROWS).coerceAtLeast(0)
    return QuickGridGeometry(side, if (side == 0) 0 else gap)
}
