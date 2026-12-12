package com.phi.usbdeck.dashboard

import com.phi.usbdeck.ComputerMedia
import com.phi.usbdeck.UsbConnectionState
import com.phi.usbdeck.UsbUiState
import org.junit.Assert.*
import org.junit.Test

class MediaControlStateTest {
    private val media = ComputerMedia(true, "Video", "Kênh", "Chrome", "playing", 1,
        "session-a", canPlay = false, canPause = true, canPrevious = true, canNext = false)

    @Test fun capabilitiesDisableOnlyUnsupportedCommands() {
        val state = UsbUiState(connection = UsbConnectionState.CONNECTED, media = media)
        assertTrue(state.canControlMedia("pause"))
        assertTrue(state.canControlMedia("previous"))
        assertFalse(state.canControlMedia("next"))
        assertFalse(state.canControlMedia("play"))
        assertFalse(state.canControlMedia("unknown"))
    }

    @Test fun metadataErrorsPreserveOnlyAdvertisedControls() {
        val state = UsbUiState(connection = UsbConnectionState.CONNECTED,
            media = media.copy(status = "error"), mediaError = "Lỗi metadata")
        assertTrue(state.canControlMedia("pause"))
        assertFalse(state.canControlMedia("next"))
    }

    @Test fun pendingCenterButtonBlocksBothPlayAndPauseWithoutBlockingPrevious() {
        val state = UsbUiState(connection = UsbConnectionState.CONNECTED,
            media = media.copy(canPlay = true), pendingMediaControls = setOf("play_pause"))
        assertFalse(state.canControlMedia("play"))
        assertFalse(state.canControlMedia("pause"))
        assertTrue(state.canControlMedia("previous"))
    }

    @Test fun disconnectedMissingSessionAndErrorsDisableAllControls() {
        for (state in listOf(UsbUiState(media = media),
            UsbUiState(connection = UsbConnectionState.LOST, media = media),
            UsbUiState(connection = UsbConnectionState.CONNECTED, media = media.copy(sessionId = null)),
            UsbUiState(connection = UsbConnectionState.CONNECTED, media = media.copy(hasSession = false)),
            UsbUiState(connection = UsbConnectionState.CONNECTED, media = media, mediaError = "Lỗi"))) {
            for (action in listOf("play", "pause", "previous", "next")) assertFalse(state.canControlMedia(action))
        }
    }
}
