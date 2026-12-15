package com.phi.usbdeck.dashboard

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.phi.usbdeck.ui.theme.DeckStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

const val SPECTRUM_BAND_COUNT = 20
internal const val SPECTRUM_STALE_AFTER_MS = 120L
private val SpectrumLogTen = ln(10f)
data class SpectrumTiming(val sequence: Long, val producerId: Long, val capturedUtcMs: Double,
    val producedUtcMs: Double, val sentUtcMs: Double, val onsets: Long, val onsetUtcMs: Double,
    val clockOffsetMs: Double? = null, val dispatchMs: Long = 0)
data class SpectrumFrame(val bands: List<Float>, val receivedAt: Long, val timing: SpectrumTiming? = null)

/** Separate from UsbUiState: spectrum frames invalidate only this Canvas, never the Media UI. */
class SpectrumSignal {
    var frame by mutableStateOf(SpectrumFrame(List(SPECTRUM_BAND_COUNT) { 0f }, 0))
        private set
    fun update(bands: List<Float>, at: Long = SystemClock.elapsedRealtime(), timing: SpectrumTiming? = null) {
        require(bands.size == SPECTRUM_BAND_COUNT && bands.all { it.isFinite() && it in 0f..1f })
        frame = SpectrumFrame(bands.toList(), at, timing)
    }
    fun rest() { frame = SpectrumFrame(List(SPECTRUM_BAND_COUNT) { 0f }, 0) }
}

internal fun spectrumFrameIsFresh(frame: SpectrumFrame?, now: Long): Boolean =
    frame != null && frame.receivedAt > 0 && now - frame.receivedAt in 0 until SPECTRUM_STALE_AFTER_MS

/** Durations describe 90% travel, not exponential time constants. One envelope for all bands. */
internal fun spectrumStep(value: Float, target: Float, elapsedSeconds: Float): Float {
    val travel90Seconds = if (target > value) 0.008f else 0.10f
    // Do not cap elapsed time: after a missed display frame we must catch up to real time.
    val next = target + (value - target) * exp(-SpectrumLogTen * elapsedSeconds.coerceAtLeast(0f) / travel90Seconds)
    return if (abs(next - target) < 0.002f) target else next
}

@Composable
fun AudioSpectrum(signal: SpectrumSignal?, active: Boolean, modifier: Modifier = Modifier) {
    val levels = remember { mutableStateOf(FloatArray(SPECTRUM_BAND_COUNT)) }
    val traceFrame = remember { mutableStateOf<SpectrumFrame?>(null) }
    val traced = remember { longArrayOf(-1, -1, -1) }
    LaunchedEffect(signal, active) {
        if (!active || signal == null) {
            levels.value = FloatArray(SPECTRUM_BAND_COUNT)
            traceFrame.value = null
            return@LaunchedEffect
        }
        var lastTime = 0L
        while (isActive) {
            if (levels.value.all { it == 0f }) {
                snapshotFlow { signal.frame }.first { frame ->
                    spectrumFrameIsFresh(frame, SystemClock.elapsedRealtime()) && frame.bands.any { it > 0f }
                }
                lastTime = 0L
            }
            withFrameNanos { now ->
                val delta = if (lastTime == 0L) 1f / 60 else (now - lastTime) / 1_000_000_000f
                lastTime = now
                val sample = signal.frame
                val fresh = spectrumFrameIsFresh(sample, SystemClock.elapsedRealtime())
                val next = FloatArray(SPECTRUM_BAND_COUNT) { index ->
                    spectrumStep(levels.value[index], if (fresh) sample.bands[index] else 0f, delta)
                }
                if (!next.contentEquals(levels.value)) levels.value = next
                traceFrame.value = sample.takeIf { it.timing != null }
            }
        }
    }
    Canvas(modifier.testTag("audio-spectrum").semantics { contentDescription = "Phổ âm thanh đầu ra Windows" }) {
        val gap = (size.width * 0.012f).coerceIn(1f, 4f)
        val width = ((size.width - gap * (SPECTRUM_BAND_COUNT - 1)) / SPECTRUM_BAND_COUNT).coerceAtLeast(0f)
        val baseline = size.height
        levels.value.forEachIndexed { index, level ->
            val height = (level * baseline).coerceAtLeast(1f).coerceAtMost(baseline)
            if (height > 0f && width > 0f) drawRoundRect(
                brush = Brush.verticalGradient(listOf(DeckStyle.AccentLight, DeckStyle.Accent, DeckStyle.AccentDeep),
                    startY = baseline - height, endY = baseline),
                topLeft = Offset(index * (width + gap), baseline - height), size = Size(width, height),
                cornerRadius = CornerRadius(1.5f, 1.5f), alpha = if (level == 0f) 0.28f else 0.9f
            )
        }
        val sample = traceFrame.value
        val timing = sample?.timing
        if (timing != null) {
            if (traced[1] != timing.producerId) { traced[0] = -1; traced[1] = timing.producerId; traced[2] = 0 }
            val bassPeak = levels.value.take(8).maxOrNull() ?: 0f
            val hit = timing.onsets > traced[2] && bassPeak > 0.1f
            if ((timing.sequence != traced[0] && timing.sequence % 10 == 1L) || hit) {
                val now = SystemClock.elapsedRealtime()
                val estimatedAge = timing.clockOffsetMs?.let { now - (timing.capturedUtcMs + it) }
                val onsetAge = timing.clockOffsetMs?.takeIf { hit && timing.onsetUtcMs > 0 }?.let { now - (timing.onsetUtcMs + it) }
                android.util.Log.d("UsbDeckSpectrumTiming", "stage=draw seq=${timing.sequence} producer=${timing.producerId} " +
                    "at=$now receiveToDrawMs=${now - sample.receivedAt} dispatchMs=${timing.dispatchMs} " +
                    "captureToDrawEstimateMs=$estimatedAge onsetToDrawEstimateMs=$onsetAge onsets=${timing.onsets} bassPeak=$bassPeak")
                if (hit) traced[2] = timing.onsets
            }
            traced[0] = timing.sequence
        }
    }
}
