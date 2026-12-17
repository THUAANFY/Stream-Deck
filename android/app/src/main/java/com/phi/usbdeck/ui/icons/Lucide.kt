package com.phi.usbdeck.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Lucide 0.468.0 official vectors, converted to Compose paths (no raster assets).
 * Source: https://github.com/lucide-icons/lucide/tree/0.468.0/icons
 * ISC / Feather MIT notices: assets/licenses/lucide.txt.
 */
object Lucide {
    val Mic by lazy { vector("mic", "M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z", "M19 10v2a7 7 0 0 1-14 0v-2", "M12 19v3") }
    val MicOff by lazy { vector("mic-off", "m2 2 20 20", "M9 9v3a3 3 0 0 0 5.12 2.12", "M15 9.34V5a3 3 0 0 0-5.94-.6", "M17 16.95A7 7 0 0 1 5 12v-2", "M19 10v2a7 7 0 0 1-.11 1.23", "M12 19v3") }
    val Video by lazy { vector("video", "m16 13 5.22 3.48a.5.5 0 0 0 .78-.42V7.87a.5.5 0 0 0-.75-.43L16 10.5", "M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2Z") }
    val VideoOff by lazy { vector("video-off", "M10.66 6H14a2 2 0 0 1 2 2v2.5l5.25-3.06a.5.5 0 0 1 .75.43v8.2", "M16 16v.01", "M6 6H4a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h10a2 2 0 0 0 1.42-.59", "m2 2 20 20") }
    val Monitor by lazy { vector("monitor", "M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2Z", "M8 21h8", "M12 17v4") }
    val SkipBack by lazy { vector("skip-back", "M19 20 9 12l10-8v16Z", "M5 19V5") }
    val Play by lazy { vector("play", "M6 3 20 12 6 21Z") }
    val Pause by lazy {
        vector("pause", "M7 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z",
            "M15 4h2a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1Z")
    }
    val SkipForward by lazy { vector("skip-forward", "M5 4l10 8-10 8V4Z", "M19 5v14") }
    val Sun by lazy {
        vector("sun", "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8", "M12 2v2", "M12 20v2",
            "m4.93 4.93 1.42 1.42", "m17.65 17.65 1.42 1.42", "M2 12h2", "M20 12h2",
            "m6.35 17.65-1.42 1.42", "m19.07 4.93-1.42 1.42")
    }
    val Music2 by lazy {
        vector("music-2", "M9 18V5l12-2v13", "M9 9l12-2",
            "M6 15a3 3 0 1 0 0 6a3 3 0 1 0 0-6", "M18 13a3 3 0 1 0 0 6a3 3 0 1 0 0-6")
    }
    val Plus by lazy {
        vector("plus", "M5 12h14", "M12 5v14")
    }
    val ExternalLink by lazy {
        vector("external-link", "M15 3h6v6", "M10 14 21 3",
            "M21 14v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5")
    }
    val Clock by lazy {
        vector("clock",
            "M2 12 a10 10 0 1 0 20 0 a10 10 0 1 0 -20 0",
            "M12 6 12 12 16 14"
        )
    }
    val Battery by lazy {
        vector("battery",
            "M4 7 h12 a2 2 0 0 1 2 2 v6 a2 2 0 0 1 -2 2 h-12 a2 2 0 0 1 -2 -2 v-6 a2 2 0 0 1 2 -2 Z",
            "M22 11 L22 13"
        )
    }
    val BatteryCharging by lazy {
        vector("battery-charging",
            "M15 7h1a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-2",
            "M6 7H4a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2h1",
            "m11 7-3 5h4l-3 5",
            "M22 11 L22 13"
        )
    }
    val Zap by lazy {
        vector("zap",
            "M4 14a1 1 0 0 1-.78-1.63l9.9-10.2a.5.5 0 0 1 .86.46l-1.92 6.02A1 1 0 0 0 13 10h7a1 1 0 0 1 .78 1.63l-9.9 10.2a.5.5 0 0 1-.86-.46l1.92-6.02A1 1 0 0 0 11 14z"
        )
    }
    val Volume2 by lazy {
        vector("volume-2",
            "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",
            "M16 9a5 5 0 0 1 0 6",
            "M19.364 18.364a9 9 0 0 0 0-12.728"
        )
    }
    val VolumeX by lazy {
        vector("volume-x",
            "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",
            "M22 9 L16 15",
            "M16 9 L22 15"
        )
    }
    val CalendarDays by lazy {
        vector("calendar-days",
            "M8 2v4",
            "M16 2v4",
            "M5 4 h14 a2 2 0 0 1 2 2 v14 a2 2 0 0 1 -2 2 h-14 a2 2 0 0 1 -2 -2 v-14 a2 2 0 0 1 2 -2 Z",
            "M3 10h18",
            "M8 14h.01",
            "M12 14h.01",
            "M16 14h.01",
            "M8 18h.01",
            "M12 18h.01",
            "M16 18h.01"
        )
    }
    val Usb by lazy {
        vector("usb",
            "M9 7 a1 1 0 1 0 2 0 a1 1 0 1 0 -2 0",
            "M3 20 a1 1 0 1 0 2 0 a1 1 0 1 0 -2 0",
            "M4.7 19.3 19 5",
            "m21 3-3 1 2 2Z",
            "M9.26 7.68 5 12l2 5",
            "m10 14 5 2 3.5-3.5",
            "m18 12 1-1 1 1-1 1Z"
        )
    }
    val ChevronLeft by lazy {
        vector("chevron-left",
            "m15 18-6-6 6-6"
        )
    }
    val ChevronRight by lazy {
        vector("chevron-right",
            "m9 18 6-6-6-6"
        )
    }
    val Globe by lazy {
        vector("globe",
            "M2 12 a10 10 0 1 0 20 0 a10 10 0 1 0 -20 0",
            "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20",
            "M2 12h20"
        )
    }
    val AppWindow by lazy {
        vector("app-window",
            "M4 4 h16 a2 2 0 0 1 2 2 v12 a2 2 0 0 1 -2 2 h-16 a2 2 0 0 1 -2 -2 v-12 a2 2 0 0 1 2 -2 Z",
            "M10 4v4",
            "M2 8h20",
            "M6 4v4"
        )
    }
    val FolderOpen by lazy {
        vector("folder-open",
            "m6 14 1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"
        )
    }
    val Keyboard by lazy {
        vector("keyboard",
            "M10 8h.01",
            "M12 12h.01",
            "M14 8h.01",
            "M16 12h.01",
            "M18 8h.01",
            "M6 8h.01",
            "M7 16h10",
            "M8 12h.01",
            "M4 4 h16 a2 2 0 0 1 2 2 v12 a2 2 0 0 1 -2 2 h-16 a2 2 0 0 1 -2 -2 v-12 a2 2 0 0 1 2 -2 Z"
        )
    }
    val LayoutGrid by lazy {
        vector("layout-grid",
            "M4 3 h5 a1 1 0 0 1 1 1 v5 a1 1 0 0 1 -1 1 h-5 a1 1 0 0 1 -1 -1 v-5 a1 1 0 0 1 1 -1 Z",
            "M15 3 h5 a1 1 0 0 1 1 1 v5 a1 1 0 0 1 -1 1 h-5 a1 1 0 0 1 -1 -1 v-5 a1 1 0 0 1 1 -1 Z",
            "M15 14 h5 a1 1 0 0 1 1 1 v5 a1 1 0 0 1 -1 1 h-5 a1 1 0 0 1 -1 -1 v-5 a1 1 0 0 1 1 -1 Z",
            "M4 14 h5 a1 1 0 0 1 1 1 v5 a1 1 0 0 1 -1 1 h-5 a1 1 0 0 1 -1 -1 v-5 a1 1 0 0 1 1 -1 Z"
        )
    }

    val Activity by lazy { vector("activity", "M22 12h-2.48a2 2 0 0 0-1.93 1.46l-2.35 8.36a.25.25 0 0 1-.48 0L9.24 2.18a.25.25 0 0 0-.48 0l-2.35 8.36A2 2 0 0 1 4.49 12H2") }
    val Cpu by lazy { vector("cpu", "M12 20v2 M12 2v2 M17 20v2 M17 2v2 M2 12h2 M2 17h2 M2 7h2 M20 12h2 M20 17h2 M20 7h2 M7 20v2 M7 2v2",
        "M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2Z", "M9 8h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1Z") }
    val MemoryStick by lazy { vector("memory-stick", "M12 12v-2 M12 18v-2 M16 12v-2 M16 18v-2 M2 11h1.5 M20 18v-2 M20.5 11H22 M4 18v-2 M8 12v-2 M8 18v-2",
        "M4 6h16a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2Z") }
    val HardDrive by lazy { vector("hard-drive", "M10 16h.01 M6 16h.01 M21.946 12.013H2.054", "M2.212 11.577a2 2 0 0 0-.212.896V18a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-5.527a2 2 0 0 0-.212-.896L18.55 5.11A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z") }

    private fun vector(name: String, vararg paths: String): ImageVector {
        val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { data ->
            builder.addPath(PathParser().parsePathString(data).toNodes(), fill = null,
                stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        return builder.build()
    }
}
