package com.phi.usbdeck.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickGridGeometryTest {
    @Test fun widthLimitedGridHasEightEqualSquaresAndThreeRows() {
        val grid = quickGridGeometry(640, 280, 10)
        assertEquals(71, grid.sidePx)
        assertEquals(638, grid.widthPx)
        assertEquals(233, grid.heightPx)
    }

    @Test fun shortLandscapeUsesHeightAndNeverCutsTheLastRow() {
        val grid = quickGridGeometry(1200, 200, 6)
        assertEquals(62, grid.sidePx)
        assertEquals(198, grid.heightPx)
        assertTrue(grid.widthPx < 1200)
    }

    @Test fun pixelRoundingFitsBothAxesAtManyDisplaySizes() {
        for (width in 8..2400 step 31) for (height in 3..900 step 23) {
            val grid = quickGridGeometry(width, height, 16)
            assertTrue(grid.widthPx <= width && grid.heightPx <= height)
            assertTrue(grid.sidePx > 0)
            assertEquals(24, MAX_VISIBLE_BUTTONS)
        }
        assertEquals(QuickGridGeometry(0, 0), quickGridGeometry(0, 0, 16))
    }
}
