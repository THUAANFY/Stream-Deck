package com.phi.usbdeck.dashboard

import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.phi.usbdeck.R
import com.phi.usbdeck.ui.theme.DeckFonts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FontResourcesDeviceTest {
    @Test fun bundledFontsLoadAsRegularAndVietnameseHeadingFallbackIsExplicit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val letters = ((0x1EA0..0x1EF9).map(Int::toChar) + "ĂÂĐÊÔƠƯăâđêôơư0123456789".toList()).distinct()
        for (resource in listOf(R.font.lc_valor_display_regular, R.font.faculty_glyphic_vn_regular)) {
            val typeface = ResourcesCompat.getFont(context, resource)
            assertNotNull(typeface)
            assertEquals(Typeface.NORMAL, typeface!!.style)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.typeface = typeface; textSize = 32f }
            letters.forEach { assertTrue("Missing glyph: $it", paint.hasGlyph(it.toString())) }
        }
        assertEquals(DeckFonts.Heading, DeckFonts.headingFor("Điều khiển nhanh"))
        assertEquals(DeckFonts.Heading, DeckFonts.headingFor("Tháng 12, 2026"))
        assertEquals(DeckFonts.Content, DeckFonts.headingFor("USB Deck 中文"))
    }
}
