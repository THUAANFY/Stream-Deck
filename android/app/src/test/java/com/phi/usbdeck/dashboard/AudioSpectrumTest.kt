package com.phi.usbdeck.dashboard

import org.junit.Assert.*
import org.junit.Test

class AudioSpectrumTest {
    @Test fun attackReachesTheNewBeatWithinOneDisplayFrameAndRestDoesNotAnimate() {
        assertTrue(spectrumStep(0f, 1f, 1f / 60) > 0.99f)
        assertTrue(spectrumStep(0f, 1f, 1f / 120) > 0.90f)
        assertEquals(0f, spectrumStep(0f, 0f, 0.016f), 0f)
        assertEquals(0.5f, spectrumStep(0.5f, 0.5f, 0.1f), 0f)
        assertEquals(1f, spectrumStep(1f, 0f, 0f), 0f)
    }
    @Test fun releaseDropsNinetyPercentInOneHundredMsAtDifferentFrameRates() {
        for (fps in listOf(30, 60, 90, 120)) {
            var level = 1f
            repeat(fps / 10) { level = spectrumStep(level, 0f, 1f / fps) }
            assertEquals("90% drop at $fps fps", 0.1f, level, 0.00001f)
        }
        val firstHalf = 1f - spectrumStep(1f, 0f, 0.05f)
        val secondHalf = spectrumStep(1f, 0f, 0.05f) - spectrumStep(1f, 0f, 0.10f)
        assertTrue(firstHalf > secondHalf) // Fast at the top, gentle near the floor.
        assertEquals(0.28f, spectrumStep(1f, 0.2f, 0.10f), 0.00001f)
        assertEquals(0f, spectrumStep(1f, 0f, 0.5f), 0f) // No slow catch-up after a stalled frame.
    }
    @Test fun rapidKicksRemainSeparateAndRetargetWithoutRestartingAnAnimation() {
        var level = 1f
        repeat(12) { level = spectrumStep(level, 0f, 1f / 120) }
        assertTrue(level <= 0.101f)
        level = spectrumStep(level, 0.9f, 1f / 60)
        assertTrue(level > 0.89f) // The next kick uses the latest target, not the preceding decay.
        repeat(36) { level = spectrumStep(level, 0f, 1f / 120) }
        assertEquals(0f, level, 0f)
    }
    @Test fun stalledOrClearedInputHasNoTargetToHold() {
        val frame = SpectrumFrame(List(20) { 0.8f }, 1000)
        assertTrue(spectrumFrameIsFresh(frame, 1119))
        assertFalse(spectrumFrameIsFresh(frame, 1120))
        assertFalse(spectrumFrameIsFresh(frame, 999))
        assertFalse(spectrumFrameIsFresh(null, 1000))
        assertFalse(spectrumFrameIsFresh(SpectrumFrame(List(20) { 0f }, 0), 0))
    }
    @Test fun signalAcceptsOnlyTwentyFiniteLevelsAndRestClearsIt() {
        val signal = SpectrumSignal()
        signal.update(List(20) { 0.4f }, 123)
        assertEquals(123L, signal.frame.receivedAt)
        for (invalid in listOf(List(19) { 0f }, List(20) { Float.NaN }, List(20) { 1.1f }))
            assertTrue(runCatching { signal.update(invalid, 123) }.isFailure)
        signal.rest()
        assertTrue(signal.frame.bands.all { it == 0f })
    }
}
