package com.phi.usbdeck

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.phi.usbdeck.controls.QuickButton
import com.phi.usbdeck.controls.MAX_LAYOUT_CHARS
import com.phi.usbdeck.controls.validateLayout
import com.phi.usbdeck.controls.MusicShortcut
import com.phi.usbdeck.controls.validateMusicLibrary
import com.phi.usbdeck.dashboard.SpectrumSignal
import com.phi.usbdeck.dashboard.SPECTRUM_BAND_COUNT
import com.phi.usbdeck.dashboard.SpectrumTiming
import com.phi.usbdeck.performance.ComputerPerformance
import com.phi.usbdeck.performance.parsePerformance
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONException
import org.json.JSONObject
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean

enum class UsbConnectionState(val label: String) {
    DISCONNECTED("Chưa kết nối"),
    CONNECTING("Đang kết nối"),
    CONNECTED("Đã kết nối"),
    LOST("Mất kết nối")
}

data class ComputerVolume(val level: Int, val muted: Boolean, val revision: Long)
data class ComputerMicrophone(val available: Boolean, val muted: Boolean?, val reason: String?)
data class ComputerBrightness(val supported: Boolean, val level: Int?, val monitor: String,
    val reason: String?, val revision: Long)
data class ComputerMedia(val hasSession: Boolean, val title: String, val artist: String,
    val source: String, val playback: String, val revision: Long,
    val sessionId: String? = null, val canPlay: Boolean = false, val canPause: Boolean = false,
    val canPrevious: Boolean = false, val canNext: Boolean = false,
    val status: String = if (hasSession) { if (title.isBlank()) "missing_metadata" else "ready" } else "empty",
    val thumbnail: String? = null) {
    fun supports(action: String): Boolean = hasSession && !sessionId.isNullOrBlank() && when (action) {
        "play" -> canPlay
        "pause" -> canPause
        "previous" -> canPrevious
        "next" -> canNext
        else -> false
    }
}

fun mediaControlKey(action: String): String = if (action == "play" || action == "pause") "play_pause" else action
data class ButtonFeedback(val ok: Boolean, val message: String)
data class MediaPlaybackIntent(val requestId: String, val sessionId: String, val playback: String)

data class UsbUiState(
    val connection: UsbConnectionState = UsbConnectionState.DISCONNECTED,
    val isSending: Boolean = false,
    val message: String? = null,
    val volume: ComputerVolume? = null,
    val volumeError: String? = null,
    val volumeMessage: String? = null,
    val draftLevel: Int? = null,
    val draggingVolume: Boolean = false,
    val settlingVolume: Boolean = false,
    val mutePending: Boolean = false,
    val brightness: ComputerBrightness? = null,
    val brightnessError: String? = null,
    val brightnessMessage: String? = null,
    val draftBrightness: Int? = null,
    val draggingBrightness: Boolean = false,
    val settlingBrightness: Boolean = false,
    val media: ComputerMedia? = null,
    val mediaError: String? = null,
    val mediaMessage: String? = null,
    val pendingMediaControls: Set<String> = emptySet(),
    val mediaPlaybackIntent: MediaPlaybackIntent? = null,
    val pendingShortcutIds: Set<String> = emptySet(),
    val shortcutMessage: String? = null,
    val microphone: ComputerMicrophone? = null,
    val pendingDeviceActions: Set<String> = emptySet(),
    val deviceMessage: String? = null,
    val performance: ComputerPerformance? = null,
    val cpuHistory: List<Float> = emptyList(),
    val performanceStale: Boolean = true,
    val performanceError: String? = null,
    val buttons: List<QuickButton> = emptyList(),
    val pendingButtonIds: Set<String> = emptySet(),
    val actionMessage: String? = null,
    val buttonFeedback: Map<String, ButtonFeedback> = emptyMap(),
    val music: List<MusicShortcut> = emptyList(),
    val pendingMusicIds: Set<String> = emptySet(),
    val musicFeedback: Map<String, ButtonFeedback> = emptyMap(),
    val musicMessage: String? = null
) {
    val canConnect: Boolean
        get() = connection == UsbConnectionState.DISCONNECTED || connection == UsbConnectionState.LOST
    val canOpenNotepad: Boolean
        get() = connection == UsbConnectionState.CONNECTED && !isSending
    val canControlVolume: Boolean
        get() = connection == UsbConnectionState.CONNECTED && volume != null && volumeError == null
    val displayedLevel: Int?
        get() = if (draggingVolume || settlingVolume) draftLevel ?: volume?.level else volume?.level
    val canControlBrightness: Boolean
        get() = connection == UsbConnectionState.CONNECTED && brightness?.supported == true &&
            brightness.level != null && brightnessError == null
    val displayedBrightness: Int?
        get() = if (draggingBrightness || settlingBrightness) draftBrightness ?: brightness?.level else brightness?.level
    val displayedMediaPlayback: String?
        get() = mediaPlaybackIntent?.takeIf { connection == UsbConnectionState.CONNECTED &&
            it.sessionId == media?.sessionId }?.playback ?: media?.playback
    fun canControlMedia(action: String): Boolean = connection == UsbConnectionState.CONNECTED &&
        (mediaError == null || media?.status == "error") && media?.supports(action) == true && mediaControlKey(action) !in pendingMediaControls
    fun canControlDevice(action: String): Boolean = connection == UsbConnectionState.CONNECTED &&
        action !in pendingDeviceActions && when (action) {
            "toggle_microphone" -> microphone?.available == true && microphone.muted != null
            else -> false
        }
}

/** UI state and timers run on the main thread; stale socket callbacks are ignored. */
class UsbDeckClient {
    val spectrum = SpectrumSignal()
    var state by mutableStateOf(UsbUiState())
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(3, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private var socket: WebSocket? = null
    private var generation = 0L
    private var disposed = false
    private var pendingRequestId: String? = null
    private var helloTimeout: Runnable? = null
    private var resultTimeout: Runnable? = null
    private enum class VolumePhase { INTERMEDIATE, FINAL, REFRESH, MUTE }
    private data class VolumeRequest(val phase: VolumePhase, val gesture: Long, val timer: Runnable)
    private val volumeRequests = mutableMapOf<String, VolumeRequest>()
    private var volumeGesture = 0L
    private var lastVolumeRevision = -1L
    private var volumeInFlight: String? = null
    private var queuedLevel: Int? = null
    private var lastVolumeSendAt = 0L
    private var flushVolumeTask: Runnable? = null
    private enum class BrightnessPhase { INTERMEDIATE, FINAL, REFRESH }
    private data class BrightnessRequest(val phase: BrightnessPhase, val gesture: Long, val timer: Runnable)
    private val brightnessRequests = mutableMapOf<String, BrightnessRequest>()
    private var brightnessGesture = 0L
    private var lastBrightnessRevision = -1L
    private var lastMediaRevision = -1L
    private var brightnessInFlight: String? = null
    private var queuedBrightness: Int? = null
    private var lastBrightnessSendAt = 0L
    private var flushBrightnessTask: Runnable? = null
    private data class ActionRequest(val buttonId: String, val label: String, val timer: Runnable)
    private val actionRequests = mutableMapOf<String, ActionRequest>()
    private val musicRequests = mutableMapOf<String, ActionRequest>()
    private data class MediaRequest(val control: String, val sessionId: String, val timer: Runnable,
        val expectedPlayback: String?, val startingRevision: Long, var accepted: Boolean = false,
        var confirmed: Boolean = false)
    private val mediaRequests = mutableMapOf<String, MediaRequest>()
    private data class ShortcutRequest(val actionId: String, val timer: Runnable)
    private val shortcutRequests = mutableMapOf<String, ShortcutRequest>()
    private val deviceRequests = mutableMapOf<String, ShortcutRequest>()
    private var lastDeviceRevision = -1L
    private var spectrumVisible = false
    private var performanceVisible = false
    private var performanceSubscribed: Boolean? = null
    private var performanceRequestId: String? = null
    private var performanceTimeout: Runnable? = null
    private var performanceStream: String? = null
    private var performanceSequence = -1L
    private var lastCpuSample: String? = null
    private var spectrumSubscribed: Boolean? = null
    private var spectrumRequestId: String? = null
    private var spectrumTimeout: Runnable? = null
    private var spectrumWatchStartedAt = 0L
    private var spectrumClockOffset: Double? = null
    private data class PendingSpectrum(val token: Long, val socket: WebSocket, val bands: List<Float>, val at: Long, val timing: SpectrumTiming?)
    private val latestSpectrum = AtomicReference<PendingSpectrum?>(null)
    private val spectrumQueued = AtomicBoolean(false)

    fun setPerformanceVisible(visible: Boolean) {
        if (disposed || visible == performanceVisible) return
        performanceVisible = visible
        state = state.copy(performanceStale = true)
        syncPerformanceWatch()
    }

    private fun syncPerformanceWatch() {
        if (disposed || state.connection != UsbConnectionState.CONNECTED || performanceSubscribed == performanceVisible) return
        performanceTimeout?.let(handler::removeCallbacks)
        val id = UUID.randomUUID().toString()
        performanceRequestId = id; performanceSubscribed = performanceVisible
        state = state.copy(performanceError = null, performanceStale = true)
        val payload = JSONObject().put("type", "watch_performance").put("requestId", id).put("enabled", performanceVisible)
        if (socket?.send(payload.toString()) != true) { endConnection("Không gửi được đăng ký hiệu năng. Hãy kết nối USB lại."); return }
        performanceTimeout = Runnable { finishPerformanceWatch(id, false, "Không nhận được phản hồi hiệu năng Windows.") }
            .also { handler.postDelayed(it, 5000) }
    }

    private fun finishPerformanceWatch(id: String, ok: Boolean, error: String? = null) {
        if (id != performanceRequestId) return
        performanceTimeout?.let(handler::removeCallbacks)
        performanceTimeout = null; performanceRequestId = null
        if (!ok) {
            performanceSubscribed = null
            state = state.copy(performanceError = error ?: "Hiệu năng không khả dụng", performanceStale = true)
        }
    }

    private fun receivePerformance(message: JSONObject) {
        if (state.connection != UsbConnectionState.CONNECTED || !performanceVisible || performanceSubscribed != true) return
        try {
            val data = parsePerformance(message)
            if (data.streamId == performanceStream && data.sequence <= performanceSequence) return
            performanceStream = data.streamId; performanceSequence = data.sequence
            val key = "${data.streamId}:${data.cpu.info.sampleId}"
            val addSample = data.cpu.info.status == "ready" && data.cpu.usage != null && key != lastCpuSample
            if (addSample) lastCpuSample = key
            state = state.copy(performance = data, performanceStale = false, performanceError = null,
                cpuHistory = if (addSample) (state.cpuHistory + data.cpu.usage!!).takeLast(30) else state.cpuHistory)
        } catch (_: Exception) {
            state = state.copy(performanceError = "Dữ liệu hiệu năng Windows không hợp lệ", performanceStale = true)
        }
    }

    fun setSpectrumVisible(visible: Boolean) {
        if (disposed || visible == spectrumVisible) return
        spectrumVisible = visible
        if (!visible) spectrum.rest()
        syncSpectrumWatch()
    }

    private fun syncSpectrumWatch() {
        if (disposed || state.connection != UsbConnectionState.CONNECTED || spectrumSubscribed == spectrumVisible) return
        spectrumTimeout?.let(handler::removeCallbacks)
        val id = UUID.randomUUID().toString()
        spectrumRequestId = id
        spectrumSubscribed = spectrumVisible
        spectrumWatchStartedAt = SystemClock.elapsedRealtime()
        val payload = JSONObject().put("type", "watch_spectrum").put("requestId", id).put("enabled", spectrumVisible)
        if (socket?.send(payload.toString()) != true) { spectrumSubscribed = null; spectrum.rest(); return }
        spectrumTimeout = Runnable { finishSpectrumWatch(id, false) }.also { handler.postDelayed(it, 5000) }
    }

    private fun finishSpectrumWatch(id: String, ok: Boolean, serverTime: Double? = null, receivedAt: Long = SystemClock.elapsedRealtime()) {
        if (id != spectrumRequestId) return
        spectrumTimeout?.let(handler::removeCallbacks)
        spectrumTimeout = null; spectrumRequestId = null
        if (ok && serverTime != null && serverTime.isFinite()) {
            val now = receivedAt
            spectrumClockOffset = (spectrumWatchStartedAt + now) / 2.0 - serverTime
            android.util.Log.d("UsbDeckSpectrumTiming", "stage=clock-sync at=$now rttMs=${now - spectrumWatchStartedAt}")
        }
        if (!ok) { spectrumSubscribed = null; spectrum.rest() }
    }

    private fun parseSpectrum(message: JSONObject): List<Float> {
        val bands = message.getJSONArray("bands")
        require(bands.length() == SPECTRUM_BAND_COUNT)
        return (0 until bands.length()).map { index ->
            val value = bands.opt(index)
            require(value is Number && value.toDouble().isFinite() && value.toDouble() in 0.0..1.0)
            value.toFloat()
        }
    }

    private fun enqueueSpectrum(message: JSONObject, token: Long, webSocket: WebSocket) {
        val bands = try { parseSpectrum(message) } catch (_: Exception) { List(SPECTRUM_BAND_COUNT) { 0f } }
        val trace = message.optJSONObject("trace")
        fun number(key: String): Double? = (trace?.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }
        val timing = if (trace != null) {
            val values = listOf("sequence", "processId", "capturedUtcMs", "producedUtcMs", "sentUtcMs", "onsetCount", "onsetUtcMs").map(::number)
            if (values.all { it != null }) SpectrumTiming(values[0]!!.toLong(), values[1]!!.toLong(), values[2]!!,
                values[3]!!, values[4]!!, values[5]!!.toLong(), values[6]!!) else null
        } else null
        latestSpectrum.set(PendingSpectrum(token, webSocket, bands, SystemClock.elapsedRealtime(), timing))
        if (spectrumQueued.compareAndSet(false, true)) handler.post {
            spectrumQueued.set(false)
            val sample = latestSpectrum.getAndSet(null)
            if (sample != null && !disposed && sample.token == generation && sample.socket === socket &&
                state.connection == UsbConnectionState.CONNECTED && spectrumVisible && spectrumSubscribed == true) {
                spectrum.update(sample.bands, sample.at, sample.timing?.copy(clockOffsetMs = spectrumClockOffset,
                    dispatchMs = SystemClock.elapsedRealtime() - sample.at))
            }
        }
    }

    fun connect() {
        if (disposed || !state.canConnect) return
        clearTimers()
        lastVolumeRevision = -1L
        lastBrightnessRevision = -1L
        lastMediaRevision = -1L
        socket?.cancel()
        socket = null
        val token = ++generation
        state = UsbUiState(connection = UsbConnectionState.CONNECTING, buttons = state.buttons, music = state.music,
            performance = state.performance, cpuHistory = state.cpuHistory)
        helloTimeout = Runnable {
            if (token == generation) {
                endConnection("Không nhận được hello. Kiểm tra desktop và ADB reverse rồi kết nối lại.")
            }
        }.also { handler.postDelayed(it, 8000) }

        socket = client.newWebSocket(
            Request.Builder().url("ws://127.0.0.1:8765").build(),
            object : WebSocketListener() {
                private fun onCurrentSocket(webSocket: WebSocket, action: () -> Unit) {
                    handler.post {
                        if (!disposed && token == generation && socket === webSocket) action()
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val receivedAt = SystemClock.elapsedRealtime()
                    val packet = if (text.length <= 2048) try { JSONObject(text) } catch (_: JSONException) { null } else null
                    if (packet?.opt("type") == "spectrum_state") { enqueueSpectrum(packet, token, webSocket); return }
                    onCurrentSocket(webSocket) { handleMessage(text, receivedAt) }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    onCurrentSocket(webSocket) { endConnection("Lỗi: Windows gửi dữ liệu không phải JSON văn bản.") }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                    onCurrentSocket(webSocket) { endConnection("Kết nối đã đóng. Bạn có thể kết nối USB lại.") }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onCurrentSocket(webSocket) { endConnection("Kết nối đã đóng. Bạn có thể kết nối USB lại.") }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onCurrentSocket(webSocket) {
                        endConnection("Lỗi kết nối: ${t.message?.take(100) ?: "WebSocket không khả dụng"}. Kiểm tra cáp, desktop và ADB reverse.")
                    }
                }
            }
        )
    }

    fun openNotepad() {
        if (disposed || !state.canOpenNotepad) return
        val requestId = UUID.randomUUID().toString()
        pendingRequestId = requestId
        state = state.copy(isSending = true, message = "Đang chờ Windows mở Notepad…")
        val payload = JSONObject().put("type", "open_notepad").put("requestId", requestId).toString()
        if (socket?.send(payload) != true) {
            endConnection("Không gửi được lệnh. Hãy kết nối USB lại.")
            return
        }
        resultTimeout = Runnable {
            if (pendingRequestId == requestId) {
                pendingRequestId = null
                state = state.copy(isSending = false, message = "Quá thời gian chờ kết quả. Hãy kiểm tra Notepad trước khi thử lại.")
            }
        }.also { handler.postDelayed(it, 8000) }
    }

    fun runAction(buttonId: String) {
        if (disposed || state.connection != UsbConnectionState.CONNECTED || buttonId in state.pendingButtonIds) return
        val button = state.buttons.find { it.id == buttonId } ?: return
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishAction(id, false, "Quá thời gian chờ. Kiểm tra Windows trước khi thử lại.") }
        actionRequests[id] = ActionRequest(buttonId, button.label, timer)
        state = state.copy(pendingButtonIds = state.pendingButtonIds + buttonId,
            buttonFeedback = state.buttonFeedback - buttonId, actionMessage = "Đang chạy ${button.label}…")
        val payload = JSONObject().put("type", "run_action").put("requestId", id).put("buttonId", buttonId)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được lệnh. Hãy kết nối USB lại.")
            return
        }
        handler.postDelayed(timer, 8000)
    }

    private fun finishAction(id: String, ok: Boolean, error: String?) {
        val request = actionRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        state = state.copy(
            pendingButtonIds = state.pendingButtonIds - request.buttonId,
            buttonFeedback = state.buttonFeedback + (request.buttonId to ButtonFeedback(ok, error ?: if (ok) "Đã thực hiện" else "Thao tác thất bại")),
            actionMessage = if (ok) "Đã thực hiện: ${request.label}" else "${request.label}: ${error ?: "Thao tác thất bại."}"
        )
    }

    private fun receiveLayout(message: JSONObject) {
        val buttons = try {
            val array = message.getJSONArray("buttons")
            require(array.length() <= 64)
            validateLayout((0 until array.length()).map { index ->
                val entry = array.getJSONObject(index)
                val id = entry.opt("id")
                val label = entry.opt("label")
                val icon = entry.opt("icon")
                val order = entry.opt("order")
                val actionType = if (entry.has("actionType")) entry.opt("actionType") else "application"
                val imageData = if (entry.has("imageData")) entry.opt("imageData") else null
                require(id is String && label is String && icon is String && order is Int)
                require(actionType is String && (imageData == null || imageData is String))
                QuickButton(id, label, icon, order, actionType, imageData as? String)
            })
        } catch (_: Exception) {
            state = state.copy(actionMessage = "Bố cục từ Windows không hợp lệ. Hãy lưu lại trên Windows.")
            return
        }
        val ids = buttons.map { it.id }.toSet()
        actionRequests.filterValues { it.buttonId !in ids }.keys.toList().forEach { id ->
            finishAction(id, false, "Nút đã bị xóa trên Windows.")
        }
        state = state.copy(buttons = buttons, buttonFeedback = state.buttonFeedback.filterKeys { it in ids })
    }

    fun openMusic(musicId: String) {
        if (disposed || state.connection != UsbConnectionState.CONNECTED || musicId in state.pendingMusicIds) return
        val item = state.music.find { it.id == musicId } ?: return
        if (musicRequests.size >= 16) { state = state.copy(musicMessage = "Đang mở nhạc. Hãy chờ kết quả."); return }
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishMusic(id, false, "Quá thời gian chờ. Hãy thử lại.") }
        musicRequests[id] = ActionRequest(musicId, item.label, timer)
        state = state.copy(pendingMusicIds = state.pendingMusicIds + musicId,
            musicFeedback = state.musicFeedback - musicId, musicMessage = "Đang mở ${item.label}…")
        val payload = JSONObject().put("type", "open_music").put("requestId", id).put("musicId", musicId)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được lệnh mở nhạc. Hãy kết nối USB lại."); return
        }
        handler.postDelayed(timer, 8000)
    }

    private fun finishMusic(id: String, ok: Boolean, error: String?) {
        val request = musicRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        state = state.copy(pendingMusicIds = state.pendingMusicIds - request.buttonId,
            musicFeedback = state.musicFeedback + (request.buttonId to ButtonFeedback(ok, error ?: "Đã mở liên kết")),
            musicMessage = if (ok) "Đã mở: ${request.label}" else "${request.label}: ${error ?: "Không mở được liên kết."}")
    }

    private fun receiveMusic(message: JSONObject) {
        val items = try {
            val array = message.getJSONArray("items")
            require(array.length() <= 64)
            validateMusicLibrary((0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                val id = item.opt("id"); val label = item.opt("label"); val source = item.opt("source")
                val order = item.opt("order"); val image = item.opt("imageData")
                require(id is String && label is String && source is String && order is Int && (image == null || image is String))
                MusicShortcut(id, label, source, order, image as? String)
            })
        } catch (_: Exception) {
            state = state.copy(musicMessage = "Thư viện nhạc từ Windows không hợp lệ. Hãy lưu lại."); return
        }
        val ids = items.map { it.id }.toSet()
        musicRequests.filterValues { it.buttonId !in ids }.keys.toList().forEach {
            finishMusic(it, false, "Nhạc đã bị xóa trên Windows.")
        }
        state = state.copy(music = items, musicFeedback = state.musicFeedback.filterKeys { it in ids })
    }

    fun changeVolume(level: Int) {
        if (disposed || !state.canControlVolume) return
        if (!state.draggingVolume) ++volumeGesture
        state = state.copy(
            draftLevel = level.coerceIn(0, 100), draggingVolume = true,
            settlingVolume = false, volumeMessage = null
        )
        queuedLevel = state.draftLevel
        scheduleVolumeFlush()
    }

    fun finishVolumeChange() {
        if (!state.draggingVolume) return
        val finalLevel = state.draftLevel ?: return
        flushVolumeTask?.let(handler::removeCallbacks)
        flushVolumeTask = null
        queuedLevel = null
        state = state.copy(draggingVolume = false, settlingVolume = true)
        // Bypass the intermediate throttle on release; the final value goes out immediately.
        sendVolumeRequest("set_volume", JSONObject().put("level", finalLevel), VolumePhase.FINAL)
    }

    fun toggleMute() {
        if (!state.canControlVolume || state.mutePending) return
        val muted = state.volume?.muted ?: return
        state = state.copy(mutePending = true, volumeMessage = null)
        sendVolumeRequest("set_mute", JSONObject().put("muted", !muted), VolumePhase.MUTE)
    }

    private fun scheduleVolumeFlush() {
        if (queuedLevel == null || volumeInFlight != null || !state.draggingVolume || !state.canControlVolume) return
        flushVolumeTask?.let(handler::removeCallbacks)
        val delay = (120L - (SystemClock.uptimeMillis() - lastVolumeSendAt)).coerceAtLeast(0L)
        if (delay == 0L) flushVolume()
        else flushVolumeTask = Runnable { flushVolumeTask = null; flushVolume() }.also { handler.postDelayed(it, delay) }
    }

    private fun flushVolume() {
        if (volumeInFlight != null || !state.draggingVolume || !state.canControlVolume) return
        val level = queuedLevel ?: return
        queuedLevel = null
        lastVolumeSendAt = SystemClock.uptimeMillis()
        volumeInFlight = sendVolumeRequest("set_volume", JSONObject().put("level", level), VolumePhase.INTERMEDIATE)
    }

    private fun sendVolumeRequest(type: String, fields: JSONObject, phase: VolumePhase): String? {
        if (state.connection != UsbConnectionState.CONNECTED) return null
        if (volumeRequests.size >= 16) {
            state = state.copy(draggingVolume = false, settlingVolume = false, mutePending = false, volumeMessage = "Âm lượng đang bận. Hãy thử lại.")
            return null
        }
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishVolumeRequest(id, false, "Quá thời gian chờ âm lượng. Hãy thử lại.") }
        volumeRequests[id] = VolumeRequest(phase, volumeGesture, timer)
        fields.put("type", type).put("requestId", id)
        if (socket?.send(fields.toString()) != true) {
            endConnection("Không gửi được lệnh âm lượng. Hãy kết nối USB lại.")
            return null
        }
        handler.postDelayed(timer, 8000)
        return id
    }

    private fun finishVolumeRequest(id: String, ok: Boolean, error: String?) {
        val request = volumeRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        if (volumeInFlight == id) volumeInFlight = null
        when (request.phase) {
            VolumePhase.INTERMEDIATE -> {
                if (!ok && request.gesture == volumeGesture) state = state.copy(volumeMessage = error)
                scheduleVolumeFlush()
            }
            VolumePhase.FINAL -> if (request.gesture == volumeGesture && !state.draggingVolume) {
                if (ok) {
                    // A fresh read is queued after the final write and all earlier slider writes.
                    sendVolumeRequest("get_volume", JSONObject(), VolumePhase.REFRESH)
                } else state = state.copy(settlingVolume = false, volumeMessage = error)
            }
            VolumePhase.REFRESH -> if (request.gesture == volumeGesture && !state.draggingVolume) {
                state = state.copy(settlingVolume = false, draftLevel = state.volume?.level, volumeMessage = if (ok) null else error)
            }
            VolumePhase.MUTE -> state = state.copy(mutePending = false, volumeMessage = if (ok) null else error)
        }
    }

    private fun clearVolumeWork() {
        ++volumeGesture
        flushVolumeTask?.let(handler::removeCallbacks)
        flushVolumeTask = null
        queuedLevel = null
        volumeInFlight = null
        for (request in volumeRequests.values) handler.removeCallbacks(request.timer)
        volumeRequests.clear()
        lastVolumeSendAt = 0L
    }

    fun changeBrightness(level: Int) {
        if (disposed || !state.canControlBrightness) return
        if (!state.draggingBrightness) ++brightnessGesture
        state = state.copy(draftBrightness = level.coerceIn(0, 100), draggingBrightness = true,
            settlingBrightness = false, brightnessMessage = null)
        queuedBrightness = state.draftBrightness
        scheduleBrightnessFlush()
    }

    fun finishBrightnessChange() {
        if (!state.draggingBrightness) return
        val finalLevel = state.draftBrightness ?: return
        flushBrightnessTask?.let(handler::removeCallbacks)
        flushBrightnessTask = null
        queuedBrightness = null
        state = state.copy(draggingBrightness = false, settlingBrightness = true)
        sendBrightnessRequest("set_brightness", finalLevel, BrightnessPhase.FINAL)
    }

    private fun scheduleBrightnessFlush() {
        if (queuedBrightness == null || brightnessInFlight != null || !state.draggingBrightness || !state.canControlBrightness) return
        flushBrightnessTask?.let(handler::removeCallbacks)
        val delay = (200L - (SystemClock.uptimeMillis() - lastBrightnessSendAt)).coerceAtLeast(0L)
        if (delay == 0L) flushBrightness()
        else flushBrightnessTask = Runnable { flushBrightnessTask = null; flushBrightness() }.also { handler.postDelayed(it, delay) }
    }

    private fun flushBrightness() {
        if (brightnessInFlight != null || !state.draggingBrightness || !state.canControlBrightness) return
        val level = queuedBrightness ?: return
        queuedBrightness = null
        lastBrightnessSendAt = SystemClock.uptimeMillis()
        brightnessInFlight = sendBrightnessRequest("set_brightness", level, BrightnessPhase.INTERMEDIATE)
    }

    private fun sendBrightnessRequest(type: String, level: Int?, phase: BrightnessPhase): String? {
        if (state.connection != UsbConnectionState.CONNECTED) return null
        if (brightnessRequests.size >= 16) {
            state = state.copy(draggingBrightness = false, settlingBrightness = false, brightnessMessage = "Độ sáng đang bận. Hãy thử lại.")
            return null
        }
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishBrightnessRequest(id, false, "Quá thời gian chờ độ sáng. Hãy thử lại.") }
        brightnessRequests[id] = BrightnessRequest(phase, brightnessGesture, timer)
        val payload = JSONObject().put("type", type).put("requestId", id)
        if (level != null) payload.put("level", level)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được lệnh độ sáng. Hãy kết nối USB lại.")
            return null
        }
        handler.postDelayed(timer, 8000)
        return id
    }

    private fun finishBrightnessRequest(id: String, ok: Boolean, error: String?) {
        val request = brightnessRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        if (brightnessInFlight == id) brightnessInFlight = null
        when (request.phase) {
            BrightnessPhase.INTERMEDIATE -> {
                if (!ok && request.gesture == brightnessGesture) state = state.copy(brightnessMessage = error)
                scheduleBrightnessFlush()
            }
            BrightnessPhase.FINAL -> if (request.gesture == brightnessGesture && !state.draggingBrightness) {
                if (ok) sendBrightnessRequest("get_brightness", null, BrightnessPhase.REFRESH)
                else state = state.copy(settlingBrightness = false, brightnessMessage = error)
            }
            BrightnessPhase.REFRESH -> if (request.gesture == brightnessGesture && !state.draggingBrightness) {
                state = state.copy(settlingBrightness = false, draftBrightness = state.brightness?.level,
                    brightnessMessage = if (ok) null else error)
            }
        }
    }

    private fun clearBrightnessWork() {
        ++brightnessGesture
        flushBrightnessTask?.let(handler::removeCallbacks)
        flushBrightnessTask = null
        queuedBrightness = null
        brightnessInFlight = null
        brightnessRequests.values.forEach { handler.removeCallbacks(it.timer) }
        brightnessRequests.clear()
        lastBrightnessSendAt = 0L
    }

    fun runDeviceAction(actionId: String) {
        if (disposed || !state.canControlDevice(actionId)) return
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishDevice(id, false, "Quá thời gian chờ thiết bị. Hãy thử lại.") }
        deviceRequests[id] = ShortcutRequest(actionId, timer)
        state = state.copy(pendingDeviceActions = state.pendingDeviceActions + actionId, deviceMessage = null)
        val payload = JSONObject().put("type", "device_control").put("requestId", id).put("actionId", actionId)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được lệnh thiết bị. Hãy kết nối USB lại.")
            return
        }
        handler.postDelayed(timer, 8000L)
    }

    private fun finishDevice(id: String, ok: Boolean, error: String?) {
        val request = deviceRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        state = state.copy(pendingDeviceActions = state.pendingDeviceActions - request.actionId,
            deviceMessage = if (ok) null else error ?: "Không điều khiển được thiết bị Windows.")
    }

    private fun receiveDevices(message: JSONObject) {
        try {
            val revision = message.getLong("revision")
            require(revision >= 0)
            fun device(key: String, valueKey: String): Triple<Boolean, Boolean?, String?> {
                val raw = message.getJSONObject(key)
                val available = raw.get("available")
                val value = raw.opt(valueKey)
                val reason = raw.opt("reason")
                require(available is Boolean && (value == JSONObject.NULL || value is Boolean) &&
                    (reason == JSONObject.NULL || reason is String))
                return Triple(available, value as? Boolean, (reason as? String)?.take(160))
            }
            val mic = device("microphone", "muted")
            require(!mic.first || mic.second != null)
            if (revision < lastDeviceRevision) return
            lastDeviceRevision = revision
            state = state.copy(microphone = ComputerMicrophone(mic.first, mic.second, mic.third))
        } catch (_: Exception) {
            state = state.copy(microphone = null, deviceMessage = "Trạng thái thiết bị Windows không hợp lệ.")
        }
    }

    fun runWindowsShortcut(actionId: String) {
        if (disposed || state.connection != UsbConnectionState.CONNECTED ||
            WindowsShortcut.entries.none { it.actionId == actionId } || actionId in state.pendingShortcutIds) return
        val id = UUID.randomUUID().toString()
        val timer = Runnable { finishShortcut(id, false, "Quá thời gian chờ phím tắt. Hãy thử lại.") }
        shortcutRequests[id] = ShortcutRequest(actionId, timer)
        state = state.copy(pendingShortcutIds = state.pendingShortcutIds + actionId, shortcutMessage = null)
        val payload = JSONObject().put("type", "windows_shortcut").put("requestId", id).put("actionId", actionId)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được phím tắt. Hãy kết nối USB lại.")
            return
        }
        handler.postDelayed(timer, 8000)
    }

    private fun finishShortcut(id: String, ok: Boolean, error: String?) {
        val request = shortcutRequests.remove(id) ?: return
        handler.removeCallbacks(request.timer)
        state = state.copy(pendingShortcutIds = state.pendingShortcutIds - request.actionId,
            shortcutMessage = if (ok) null else error ?: "Không gửi được phím tắt Windows.")
    }

    fun runMediaAction(expectedSessionId: String, action: String) {
        if (disposed || state.connection != UsbConnectionState.CONNECTED) return
        val control = mediaControlKey(action)
        if (control in state.pendingMediaControls) return
        // Use the token captured by the displayed Compose card, not a newly selected app.
        if (expectedSessionId != state.media?.sessionId) {
            state = state.copy(mediaMessage = "Phiên media đã đổi. Hãy thử lại.")
            return
        }
        if (!state.canControlMedia(action)) {
            state = state.copy(mediaMessage = "Phiên media không hỗ trợ thao tác này.")
            return
        }
        val id = UUID.randomUUID().toString()
        val timer = Runnable {
            val accepted = mediaRequests[id]?.accepted == true
            finishMediaRequest(id, false, if (accepted)
                "Windows đã nhận lệnh; trạng thái phát chưa cập nhật. Hãy thử lại."
                else "Quá thời gian chờ media. Hãy thử lại.")
        }
        val expected = when (action) { "play" -> "playing"; "pause" -> "paused"; else -> null }
        mediaRequests[id] = MediaRequest(control, expectedSessionId, timer, expected,
            maxOf(lastMediaRevision, state.media?.revision ?: -1))
        state = state.copy(pendingMediaControls = state.pendingMediaControls + control, mediaMessage = null,
            mediaPlaybackIntent = if (expected != null) MediaPlaybackIntent(id, expectedSessionId, expected) else state.mediaPlaybackIntent)
        android.util.Log.d("UsbDeckMedia", "click id=$id action=$action at=${SystemClock.elapsedRealtime()}")
        val payload = JSONObject().put("type", "media_control").put("requestId", id)
            .put("sessionId", expectedSessionId).put("action", action)
        if (socket?.send(payload.toString()) != true) {
            endConnection("Không gửi được lệnh media. Hãy kết nối USB lại.")
            return
        }
        handler.postDelayed(timer, 8000)
    }

    private fun finishMediaRequest(id: String, ok: Boolean, error: String?) {
        val request = mediaRequests[id] ?: return
        if (ok && request.expectedPlayback != null && !request.confirmed) {
            // A successful result acknowledges dispatch, not the publisher's playback transition.
            request.accepted = true
            android.util.Log.d("UsbDeckMedia", "accepted id=$id expected=${request.expectedPlayback} at=${SystemClock.elapsedRealtime()}")
            return
        }
        mediaRequests.remove(id)
        handler.removeCallbacks(request.timer)
        state = state.copy(pendingMediaControls = state.pendingMediaControls - request.control,
            mediaPlaybackIntent = state.mediaPlaybackIntent?.takeUnless { it.requestId == id },
            mediaMessage = if (ok) null else error ?: "Không điều khiển được media. Hãy thử lại.")
        android.util.Log.d("UsbDeckMedia", "finish id=$id ok=$ok at=${SystemClock.elapsedRealtime()}")
    }

    private fun clearMediaWork() {
        mediaRequests.values.forEach { handler.removeCallbacks(it.timer) }
        mediaRequests.clear()
        state = state.copy(mediaPlaybackIntent = null)
    }

    private fun handleMessage(text: String) = handleMessage(text, SystemClock.elapsedRealtime())

    private fun handleMessage(text: String, receivedAt: Long) {
        if (text.length > MAX_LAYOUT_CHARS) {
            endConnection("Lỗi: phản hồi từ Windows quá dài.")
            return
        }
        val message = try {
            JSONObject(text)
        } catch (_: JSONException) {
            endConnection("Lỗi: Windows gửi JSON không hợp lệ.")
            return
        }
        when (message.opt("type")) {
            "performance_state" -> receivePerformance(message)
            "device_state" -> if (state.connection == UsbConnectionState.CONNECTED) receiveDevices(message)
            "spectrum_state" -> if (state.connection == UsbConnectionState.CONNECTED && spectrumVisible && spectrumSubscribed == true) {
                try { spectrum.update(parseSpectrum(message)) } catch (_: Exception) { spectrum.rest() }
            }
            "music_layout" -> if (state.connection == UsbConnectionState.CONNECTED) receiveMusic(message)
            "button_layout" -> if (state.connection == UsbConnectionState.CONNECTED) receiveLayout(message)
            "brightness_state" -> {
                val supported = message.opt("supported")
                val level = message.opt("level")
                val monitor = message.opt("monitor")
                val reason = message.opt("reason")
                val revision = message.opt("revision")
                if (supported !is Boolean || (if (supported) level !is Int || level !in 0..100 else level != JSONObject.NULL) ||
                    monitor !is String || monitor.length > 160 || (reason != null && reason !is String) ||
                    (revision !is Int && revision !is Long)) {
                    endConnection("Lỗi: trạng thái độ sáng sai định dạng.")
                    return
                }
                val version = (revision as Number).toLong()
                if (version < 0 || version < lastBrightnessRevision) return
                lastBrightnessRevision = version
                if (!supported) clearBrightnessWork()
                state = state.copy(brightness = ComputerBrightness(supported, level as? Int, monitor, (reason as? String)?.take(160), version),
                    brightnessError = null,
                    draggingBrightness = supported && state.draggingBrightness,
                    settlingBrightness = supported && state.settlingBrightness)
            }
            "brightness_error" -> {
                clearBrightnessWork()
                state = state.copy(brightnessError = (message.opt("error") as? String)?.take(160) ?: "Không đọc được độ sáng Windows.",
                    draggingBrightness = false, settlingBrightness = false)
            }
            "media_state" -> {
                val hasSession = message.opt("hasSession")
                val mediaStatus = message.opt("status")
                val title = message.opt("title")
                val artist = message.opt("artist")
                val source = message.opt("source")
                val playback = message.opt("playback")
                val error = message.opt("error")
                val revision = message.opt("revision")
                val rawSessionId = message.opt("sessionId")
                val thumbnail = (message.opt("thumbnail") as? String)?.takeIf {
                    com.phi.usbdeck.dashboard.isMediaArtworkData(it)
                }
                val sessionId = if (rawSessionId == null || rawSessionId == JSONObject.NULL) null else rawSessionId as? String
                val capabilities = listOf("canPlay", "canPause", "canPrevious", "canNext").map { message.opt(it) }
                if ((mediaStatus != null && mediaStatus !in listOf("loading", "empty", "ready", "missing_metadata", "error")) ||
                    hasSession !is Boolean || title !is String || title.length > 512 || artist !is String || artist.length > 256 ||
                    source !is String || source.length > 160 || playback !in listOf("playing", "paused", "stopped", "unknown") ||
                    (error != null && error !is String) || (revision !is Int && revision !is Long) ||
                    (rawSessionId != null && rawSessionId != JSONObject.NULL && (sessionId == null || sessionId.isBlank() || sessionId.length > 128)) ||
                    capabilities.any { it != null && it !is Boolean } ||
                    (capabilities.any { it == true } && (!hasSession || sessionId == null)) || (!hasSession && sessionId != null)) {
                    endConnection("Lỗi: trạng thái media sai định dạng.")
                    return
                }
                val version = (revision as Number).toLong()
                if (version < 0 || version <= lastMediaRevision) return
                lastMediaRevision = version
                val sessionChanged = state.media?.sessionId != sessionId
                val interrupted = sessionChanged && mediaRequests.isNotEmpty()
                if (sessionChanged) clearMediaWork()
                state = state.copy(media = ComputerMedia(hasSession, title, artist, source, playback as String, version,
                    sessionId, capabilities[0] == true, capabilities[1] == true, capabilities[2] == true, capabilities[3] == true,
                    mediaStatus as? String ?: if (error is String) "error" else if (!hasSession) "empty" else if (title.isBlank()) "missing_metadata" else "ready",
                    thumbnail = if (!hasSession) null else if (message.has("thumbnail")) thumbnail
                        else state.media?.takeIf { it.sessionId == sessionId }?.thumbnail),
                    pendingMediaControls = if (sessionChanged) emptySet() else state.pendingMediaControls,
                    mediaMessage = if (interrupted) "Phiên media đã đổi. Hãy thử lại." else state.mediaMessage,
                    mediaError = (error as? String)?.take(160))
                android.util.Log.d("UsbDeckMedia", "state rev=$version playback=$playback titleLength=${title.length} at=${SystemClock.elapsedRealtime()}")
                if (error is String) {
                    clearMediaWork()
                    state = state.copy(pendingMediaControls = emptySet())
                } else {
                    mediaRequests.toMap().forEach { (id, request) ->
                        if (request.sessionId == sessionId && version > request.startingRevision && request.expectedPlayback != null) {
                            request.confirmed = request.expectedPlayback == playback
                            if (request.confirmed && request.accepted) finishMediaRequest(id, true, null)
                        }
                    }
                }
            }
            "media_error" -> {
                clearMediaWork()
                state = state.copy(media = state.media?.copy(canPlay = false, canPause = false, canPrevious = false, canNext = false),
                    mediaError = (message.opt("error") as? String)?.take(160) ?: "Không đọc được media Windows.",
                    pendingMediaControls = emptySet(), mediaMessage = null)
            }
            "volume_state" -> {
                val level = message.opt("level")
                val muted = message.opt("muted")
                val revision = message.opt("revision")
                if (level !is Int || level !in 0..100 || muted !is Boolean || (revision !is Int && revision !is Long)) {
                    endConnection("Lỗi: trạng thái âm lượng sai định dạng.")
                    return
                }
                val version = (revision as Number).toLong()
                if (version < 0 || version < lastVolumeRevision) return
                lastVolumeRevision = version
                state = state.copy(volume = ComputerVolume(level, muted, version), volumeError = null)
            }
            "volume_error" -> {
                clearVolumeWork()
                state = state.copy(
                    volumeError = (message.opt("error") as? String)?.take(160) ?: "Không đọc được âm lượng Windows.",
                    draggingVolume = false, settlingVolume = false, mutePending = false
                )
            }
            "hello" -> {
                if (state.connection == UsbConnectionState.CONNECTING) {
                    helloTimeout?.let(handler::removeCallbacks)
                    helloTimeout = null
                    state = UsbUiState(connection = UsbConnectionState.CONNECTED, buttons = state.buttons, music = state.music,
                        performance = state.performance, cpuHistory = state.cpuHistory)
                    syncSpectrumWatch()
                    syncPerformanceWatch()
                }
            }
            "result" -> {
                val requestId = message.opt("requestId")
                val ok = message.opt("ok")
                if (requestId !is String || ok !is Boolean || (!ok && message.opt("error") !is String)) {
                    endConnection("Lỗi: phản hồi kết quả sai định dạng.")
                    return
                }
                if (actionRequests.containsKey(requestId)) {
                    finishAction(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (requestId == spectrumRequestId) {
                    finishSpectrumWatch(requestId, ok, (message.opt("serverTimeUtcMs") as? Number)?.toDouble(), receivedAt)
                    return
                }
                if (requestId == performanceRequestId) {
                    finishPerformanceWatch(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (musicRequests.containsKey(requestId)) {
                    finishMusic(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (deviceRequests.containsKey(requestId)) {
                    finishDevice(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (shortcutRequests.containsKey(requestId)) {
                    finishShortcut(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (volumeRequests.containsKey(requestId)) {
                    finishVolumeRequest(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (brightnessRequests.containsKey(requestId)) {
                    finishBrightnessRequest(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                if (mediaRequests.containsKey(requestId)) {
                    finishMediaRequest(requestId, ok, if (ok) null else message.getString("error").take(160))
                    return
                }
                // Ignore late responses and responses intended for a different request.
                if (requestId != pendingRequestId) return
                resultTimeout?.let(handler::removeCallbacks)
                resultTimeout = null
                pendingRequestId = null
                state = state.copy(
                    isSending = false,
                    message = if (ok) "Đã mở Notepad" else "Lỗi: ${message.getString("error").take(160)}"
                )
            }
            "error" -> endConnection("Lỗi giao thức: ${(message.opt("message") as? String)?.take(160) ?: "Phản hồi không hợp lệ"}")
            else -> endConnection("Lỗi: loại thông điệp từ Windows không được hỗ trợ.")
        }
    }

    private fun clearTimers() {
        performanceTimeout?.let(handler::removeCallbacks)
        performanceTimeout = null; performanceRequestId = null; performanceSubscribed = null
        performanceStream = null; performanceSequence = -1L
        deviceRequests.values.forEach { handler.removeCallbacks(it.timer) }
        deviceRequests.clear()
        lastDeviceRevision = -1L
        spectrumTimeout?.let(handler::removeCallbacks)
        spectrumTimeout = null; spectrumRequestId = null; spectrumSubscribed = null
        spectrumClockOffset = null
        latestSpectrum.set(null); spectrumQueued.set(false); spectrum.rest()
        musicRequests.values.forEach { handler.removeCallbacks(it.timer) }
        musicRequests.clear()
        shortcutRequests.values.forEach { handler.removeCallbacks(it.timer) }
        shortcutRequests.clear()
        actionRequests.values.forEach { handler.removeCallbacks(it.timer) }
        actionRequests.clear()
        clearVolumeWork()
        clearBrightnessWork()
        clearMediaWork()
        helloTimeout?.let(handler::removeCallbacks)
        resultTimeout?.let(handler::removeCallbacks)
        helloTimeout = null
        resultTimeout = null
        pendingRequestId = null
    }

    private fun endConnection(message: String) {
        ++generation
        val mediaInterrupted = mediaRequests.isNotEmpty()
        val shortcutInterrupted = shortcutRequests.isNotEmpty()
        val deviceInterrupted = deviceRequests.isNotEmpty()
        clearTimers()
        socket?.cancel()
        socket = null
        state = UsbUiState(
            connection = UsbConnectionState.LOST, message = message, volume = state.volume,
            brightness = state.brightness, media = state.media,
            microphone = state.microphone,
            performance = state.performance, cpuHistory = state.cpuHistory,
            deviceMessage = if (deviceInterrupted) "Mất USB khi chờ thiết bị. Hãy thử lại." else state.deviceMessage,
            mediaMessage = if (mediaInterrupted) "Mất USB khi chờ media. Hãy thử lại." else state.mediaMessage,
            shortcutMessage = if (shortcutInterrupted) "Mất USB khi chờ phím tắt. Hãy thử lại." else state.shortcutMessage,
            buttons = state.buttons,
            music = state.music,
            musicFeedback = state.musicFeedback + state.pendingMusicIds.associateWith { ButtonFeedback(false, "Mất kết nối khi chờ kết quả") },
            musicMessage = if (state.pendingMusicIds.isNotEmpty()) "Mất USB khi mở nhạc. Hãy thử lại." else state.musicMessage,
            buttonFeedback = state.buttonFeedback + state.pendingButtonIds.associateWith { ButtonFeedback(false, "Mất kết nối khi chờ kết quả") },
            actionMessage = if (state.pendingButtonIds.isNotEmpty()) "Mất kết nối khi chờ kết quả. Kiểm tra Windows trước khi thử lại." else state.actionMessage
        )
    }

    fun disconnectForBackground() {
        setSpectrumVisible(false)
        setPerformanceVisible(false)
        if (!state.canConnect) endConnection("Ứng dụng đã chuyển nền. Bấm Kết nối USB khi quay lại.")
    }

    fun close() {
        disposed = true
        ++generation
        clearTimers()
        socket?.cancel()
        socket = null
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }
}
