import { spawn } from 'node:child_process'
import { WebSocket, WebSocketServer } from 'ws'
import { MAX_LAYOUT_BYTES } from '../shared/buttons.ts'
import type { UsbStatus } from '../shared/usb'
import type { VolumeController, VolumeState } from './volume-service'
import type { ActionController } from './action-runner'
import { isOverviewShortcut, type OverviewShortcuts } from './overview-shortcuts.ts'
import { quietSpectrum, type SpectrumController } from './spectrum-service.ts'
import { DeviceControls } from './device-controls.ts'
import { emptyPerformance, type PerformanceController } from './performance-service.ts'
import type {
  BrightnessState,
  MediaAction,
  MediaState,
  SystemController,
  SystemFeature
} from './system-service'

const HOST = '127.0.0.1'
const PORT = 8765

/** Resolve only after the OS confirms creation of the fixed executable. */
export function openNotepad(): Promise<void> {
  return new Promise((resolve, reject) => {
    if (process.platform !== 'win32') {
      reject(new Error('Mở Notepad chỉ hỗ trợ trên Windows'))
      return
    }
    const child = spawn('notepad.exe', [], { shell: false, stdio: 'ignore' })
    child.once('error', (error: NodeJS.ErrnoException) => {
      reject(new Error(`Không khởi chạy được Notepad (${error.code ?? 'lỗi tiến trình'})`))
    })
    child.once('spawn', () => {
      child.unref()
      resolve()
    })
  })
}

export function startUsbServer(
  onStatus: (status: UsbStatus) => void,
  launchNotepad: () => Promise<void> = openNotepad,
  volume?: VolumeController,
  actions?: ActionController,
  system?: SystemController,
  shortcuts?: OverviewShortcuts,
  music?: ActionController,
  spectrum?: SpectrumController,
  microphone?: VolumeController,
  performance?: PerformanceController
): { close: () => Promise<void> } {
  const server = new WebSocketServer({
    host: HOST,
    port: PORT,
    maxPayload: 4096,
    perMessageDeflate: false
  })
  const alive = new Set<WebSocket>()
  const spectrumClients = new Set<WebSocket>()
  const performanceClients = new Set<WebSocket>()
  let closed = false
  let failed = false
  let closing: Promise<void> | undefined
  let volumeState: VolumeState | undefined
  let lastVolumeRevision = 0
  let volumeError: string | undefined
  let brightnessState: BrightnessState | undefined
  let mediaState: MediaState | undefined
  const sentArtwork = new WeakMap<WebSocket, { sessionId: string | null; thumbnail?: string }>()
  const sendMedia = (socket: WebSocket, state: MediaState): void => {
    const { thumbnail, ...metadata } = state
    const previous = sentArtwork.get(socket)
    if (!previous || previous.sessionId !== state.sessionId || previous.thumbnail !== thumbnail) {
      sentArtwork.set(socket, { sessionId: state.sessionId, thumbnail })
      send(socket, { type: 'media_state', ...metadata, thumbnail: thumbnail ?? null })
    } else send(socket, { type: 'media_state', ...metadata })
  }

  const publishClients = (): void => {
    if (!closed && !failed) {
      const connected = [...server.clients].some((socket) => socket.readyState === WebSocket.OPEN)
      onStatus({ state: connected ? 'connected' : 'waiting' })
    }
  }

  const send = (socket: WebSocket, message: object): void => {
    if (socket.readyState !== WebSocket.OPEN) return
    const payload = JSON.stringify(message)
    socket.send(
      Buffer.byteLength(payload, 'utf8') <= MAX_LAYOUT_BYTES
        ? payload
        : JSON.stringify({
            type: 'error',
            message: 'Bố cục vượt giới hạn 5 MB. Hãy giảm số nút hoặc chọn ảnh khác.'
          }),
      (error) => {
        if (error) socket.terminate()
      }
    )
  }

  const publishVolume = (state: VolumeState): void => {
    if (closed || state.revision <= lastVolumeRevision) return
    lastVolumeRevision = state.revision
    const changed =
      !volumeState || volumeState.level !== state.level || volumeState.muted !== state.muted
    volumeState = state
    volumeError = undefined
    if (changed)
      for (const socket of server.clients) send(socket, { type: 'volume_state', ...state })
  }
  const publishVolumeError = (error: string): void => {
    if (closed) return
    const changed = volumeError !== error
    volumeState = undefined
    volumeError = error
    if (changed) for (const socket of server.clients) send(socket, { type: 'volume_error', error })
  }
  const unsubscribeVolume = volume?.subscribe(publishVolume, publishVolumeError)
  const devices = new DeviceControls(microphone, () => {
    if (!closed) for (const socket of server.clients) send(socket, devices.snapshot())
  })
  const publishBrightness = (state: BrightnessState): void => {
    if (closed || (brightnessState && state.revision <= brightnessState.revision)) return
    const changed =
      JSON.stringify({ ...brightnessState, revision: 0 }) !==
      JSON.stringify({ ...state, revision: 0 })
    brightnessState = state
    if (changed)
      for (const socket of server.clients) send(socket, { type: 'brightness_state', ...state })
  }
  const publishMedia = (state: MediaState): void => {
    if (closed || (mediaState && state.revision <= mediaState.revision)) return
    const changed =
      JSON.stringify({ ...mediaState, revision: 0 }) !== JSON.stringify({ ...state, revision: 0 })
    mediaState = state
    if (changed && process.env.USB_DECK_MEDIA_TRACE === '1')
      console.info(
        '[media timing]',
        new Date().toISOString(),
        'socket state',
        state.playback,
        'titleLength',
        state.title.length
      )
    if (changed) for (const socket of server.clients) sendMedia(socket, state)
  }
  const systemError = (error: string, feature?: SystemFeature): void => {
    if (closed) return
    for (const socket of server.clients) {
      if (!feature || feature === 'brightness') send(socket, { type: 'brightness_error', error })
      if (!feature || feature === 'media') send(socket, { type: 'media_error', error })
    }
  }
  const unsubscribeSystem = system?.subscribe(publishBrightness, publishMedia, systemError)
  const unsubscribeActions = actions?.subscribe(() => {
    if (!closed)
      for (const socket of server.clients)
        send(socket, { type: 'button_layout', buttons: actions.layout() })
  })
  const unsubscribeMusic = music?.subscribe(() => {
    if (!closed)
      for (const socket of server.clients)
        send(socket, { type: 'music_layout', items: music.layout() })
  })
  const unsubscribeSpectrum = spectrum?.subscribe((bands, trace) => {
    if (closed) return
    const payload = JSON.stringify({
      type: 'spectrum_state',
      bands,
      ...(trace ? { trace: { ...trace, sentUtcMs: Date.now() } } : {})
    })
    for (const socket of spectrumClients) {
      // A slow tunnel drops visual frames, never queues stale animation behind controls.
      if (socket.readyState === WebSocket.OPEN && socket.bufferedAmount < 2048)
        socket.send(payload, (error) => {
          if (error) socket.terminate()
        })
    }
  })

  const unsubscribePerformance = performance?.subscribe((state) => {
    if (closed) return
    for (const socket of performanceClients) {
      if (socket.readyState === WebSocket.OPEN && socket.bufferedAmount < 65536)
        send(socket, { type: 'performance_state', ...state })
    }
  })

  server.on('listening', publishClients)
  server.on('error', (error: NodeJS.ErrnoException) => {
    failed = true
    onStatus({
      state: 'error',
      message:
        error.code === 'EADDRINUSE'
          ? 'Cổng 8765 đang bận. Đóng app dùng cổng rồi mở lại USB Deck.'
          : 'Không thể mở máy chủ USB tại 127.0.0.1:8765.'
    })
    for (const socket of server.clients) socket.terminate()
    volume?.watch(false)
    devices.watch(false)
    system?.watch(false)
    spectrum?.watch(false)
    performance?.watch(false)
  })

  server.on('connection', (socket) => {
    const shortcutPending = new Set<string>()
    const musicPending = new Set<string>()
    alive.add(socket)
    socket.on('error', () => socket.terminate())
    socket.on('pong', () => alive.add(socket))
    socket.on('close', () => {
      alive.delete(socket)
      spectrumClients.delete(socket)
      performanceClients.delete(socket)
      performance?.watch(performanceClients.size > 0)
      spectrum?.watch(spectrumClients.size > 0)
      publishClients()
      if (![...server.clients].some((client) => client.readyState === WebSocket.OPEN)) {
        volume?.watch(false)
        devices.watch(false)
        system?.watch(false)
      }
    })
    publishClients()
    send(socket, { type: 'hello' })
    send(socket, devices.snapshot())
    devices.watch(true)
    void devices.refresh().then(() => send(socket, devices.snapshot()))
    if (actions) send(socket, { type: 'button_layout', buttons: actions.layout() })
    if (music) send(socket, { type: 'music_layout', items: music.layout() })
    if (system) {
      system.watch(true)
      void system.getBrightness().then(
        (state) => {
          publishBrightness(state)
          send(socket, { type: 'brightness_state', ...(brightnessState ?? state) })
        },
        (error: unknown) =>
          send(socket, {
            type: 'brightness_error',
            error:
              error instanceof Error
                ? error.message.slice(0, 160)
                : 'Không đọc được độ sáng Windows.'
          })
      )
      void system.getMedia().then(
        (state) => {
          publishMedia(state)
          sendMedia(socket, mediaState ?? state)
        },
        (error: unknown) =>
          send(socket, {
            type: 'media_error',
            error:
              error instanceof Error ? error.message.slice(0, 160) : 'Không đọc được media Windows.'
          })
      )
    }
    if (volume) {
      volume.watch(true)
      void volume.getState().then(
        (state) => {
          publishVolume(state)
          if (volumeState) send(socket, { type: 'volume_state', ...volumeState })
          else
            send(socket, {
              type: 'volume_error',
              error: volumeError ?? 'Không đọc được âm lượng Windows.'
            })
        },
        (error: unknown) => {
          send(socket, {
            type: 'volume_error',
            error:
              error instanceof Error
                ? error.message.slice(0, 160)
                : 'Không đọc được âm lượng Windows.'
          })
        }
      )
    }

    socket.on('message', (data, isBinary) => {
      if (isBinary) {
        send(socket, { type: 'error', message: 'Chỉ chấp nhận thông điệp JSON dạng văn bản.' })
        return
      }
      let message: unknown
      try {
        message = JSON.parse(data.toString())
      } catch {
        send(socket, { type: 'error', message: 'JSON không hợp lệ.' })
        return
      }
      if (typeof message !== 'object' || message === null || Array.isArray(message)) {
        send(socket, { type: 'error', message: 'Thông điệp phải là một đối tượng JSON.' })
        return
      }
      const {
        type,
        requestId,
        level,
        muted,
        buttonId,
        sessionId,
        action,
        actionId,
        musicId,
        enabled
      } = message as Record<string, unknown>
      if (
        typeof type !== 'string' ||
        typeof requestId !== 'string' ||
        requestId.trim().length === 0 ||
        requestId.length > 128
      ) {
        send(socket, { type: 'error', message: 'Thiếu hoặc sai kiểu type/requestId.' })
        return
      }
      if (type === 'watch_performance') {
        if (typeof enabled !== 'boolean' || !performance) {
          send(socket, {
            type: 'performance_state',
            ...emptyPerformance('Hiệu năng không khả dụng trên Windows')
          })
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Hiệu năng không khả dụng hoặc enabled không hợp lệ.'
          })
          return
        }
        if (enabled) performanceClients.add(socket)
        else performanceClients.delete(socket)
        performance.watch(performanceClients.size > 0)
        if (enabled)
          send(socket, {
            type: 'performance_state',
            ...(performance.snapshot() ?? emptyPerformance())
          })
        send(socket, { type: 'result', requestId, ok: true })
        return
      }
      if (type === 'watch_spectrum') {
        if (typeof enabled !== 'boolean' || !spectrum) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Spectrum không khả dụng hoặc enabled không hợp lệ.'
          })
          return
        }
        if (enabled) spectrumClients.add(socket)
        else spectrumClients.delete(socket)
        spectrum.watch(spectrumClients.size > 0)
        send(socket, { type: 'spectrum_state', bands: quietSpectrum() })
        send(socket, { type: 'result', requestId, ok: true, serverTimeUtcMs: Date.now() })
        return
      }
      if (type === 'device_control') {
        if (actionId !== 'toggle_microphone') {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Lệnh thiết bị không hợp lệ'
          })
          return
        }
        void devices.run(actionId).then(
          () => {
            send(socket, devices.snapshot())
            send(socket, { type: 'result', requestId, ok: true })
          },
          (error: unknown) => {
            send(socket, devices.snapshot())
            send(socket, {
              type: 'result',
              requestId,
              ok: false,
              error:
                error instanceof Error
                  ? error.message.slice(0, 160)
                  : 'Không điều khiển được thiết bị'
            })
          }
        )
        return
      }
      if (type === 'windows_shortcut') {
        if (!isOverviewShortcut(actionId) || !shortcuts) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Phím tắt Windows không khả dụng hoặc ID không hợp lệ.'
          })
          return
        }
        if (shortcutPending.has(actionId)) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Phím tắt đang chờ Windows.'
          })
          return
        }
        shortcutPending.add(actionId)
        void Promise.resolve()
          .then(() => shortcuts.run(actionId))
          .then(
            () => send(socket, { type: 'result', requestId, ok: true }),
            (error: unknown) =>
              send(socket, {
                type: 'result',
                requestId,
                ok: false,
                error:
                  error instanceof Error
                    ? error.message.slice(0, 160)
                    : 'Không gửi được phím tắt Windows.'
              })
          )
          .finally(() => shortcutPending.delete(actionId))
        return
      }
      if (type === 'open_music') {
        if (typeof musicId !== 'string' || !musicId.trim() || musicId.length > 128 || !music) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'ID nhạc không hợp lệ hoặc thư viện chưa sẵn sàng.'
          })
          return
        }
        if (musicPending.has(musicId) || musicPending.size >= 16) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Đang mở nhạc. Hãy chờ kết quả.'
          })
          return
        }
        musicPending.add(musicId)
        void Promise.resolve()
          .then(() => music.run(musicId))
          .then(
            () => send(socket, { type: 'result', requestId, ok: true }),
            (error: unknown) =>
              send(socket, {
                type: 'result',
                requestId,
                ok: false,
                error:
                  error instanceof Error
                    ? error.message.slice(0, 160)
                    : 'Không mở được liên kết nhạc.'
              })
          )
          .finally(() => musicPending.delete(musicId))
        return
      }
      if (type === 'run_action') {
        if (typeof buttonId !== 'string' || !buttonId.trim() || buttonId.length > 128 || !actions) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'ID nút không hợp lệ hoặc điều khiển chưa sẵn sàng.'
          })
          return
        }
        void Promise.resolve()
          .then(() => actions.run(buttonId))
          .then(
            () => send(socket, { type: 'result', requestId, ok: true }),
            (error: unknown) =>
              send(socket, {
                type: 'result',
                requestId,
                ok: false,
                error:
                  error instanceof Error
                    ? error.message.slice(0, 160)
                    : 'Không thực hiện được hành động.'
              })
          )
        return
      }
      if (type === 'media_control') {
        if (
          typeof sessionId !== 'string' ||
          !sessionId.trim() ||
          sessionId.length > 128 ||
          typeof action !== 'string' ||
          !['play', 'pause', 'previous', 'next'].includes(action)
        ) {
          send(socket, { type: 'result', requestId, ok: false, error: 'Lệnh media không hợp lệ.' })
          return
        }
        if (!system) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Dịch vụ media không khả dụng.'
          })
          return
        }
        // The native helper rechecks both the opaque session ID and current capabilities.
        if (process.env.USB_DECK_MEDIA_TRACE === '1')
          console.info(
            '[media timing]',
            new Date().toISOString(),
            'socket command',
            requestId,
            action,
            sessionId
          )
        void system.controlMedia(sessionId, action as MediaAction).then(
          (state) => {
            publishMedia(state)
            sendMedia(socket, mediaState ?? state)
            send(socket, { type: 'result', requestId, ok: true })
            if (process.env.USB_DECK_MEDIA_TRACE === '1')
              console.info('[media timing]', new Date().toISOString(), 'socket accepted', requestId)
          },
          (error: unknown) => {
            send(socket, {
              type: 'result',
              requestId,
              ok: false,
              error:
                error instanceof Error
                  ? error.message.slice(0, 160)
                  : 'Không điều khiển được media.'
            })
            void system
              .getMedia()
              .then(publishMedia, () =>
                send(socket, { type: 'media_error', error: 'Không đọc lại được phiên media.' })
              )
          }
        )
        return
      }
      if (type === 'get_brightness' || type === 'set_brightness') {
        if (
          type === 'set_brightness' &&
          (typeof level !== 'number' || !Number.isInteger(level) || level < 0 || level > 100)
        ) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'level phải là số nguyên từ 0 đến 100.'
          })
          return
        }
        if (!system) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Dịch vụ độ sáng không khả dụng.'
          })
          return
        }
        const operation =
          type === 'get_brightness' ? system.getBrightness() : system.setBrightness(level as number)
        void operation.then(
          (state) => {
            publishBrightness(state)
            send(socket, { type: 'brightness_state', ...(brightnessState ?? state) })
            send(socket, { type: 'result', requestId, ok: true })
          },
          (error: unknown) => {
            const detail =
              error instanceof Error
                ? error.message.slice(0, 160)
                : 'Không chỉnh được độ sáng Windows.'
            send(socket, { type: 'result', requestId, ok: false, error: detail })
            void system
              .getBrightness()
              .then(publishBrightness, () =>
                send(socket, { type: 'brightness_error', error: detail })
              )
          }
        )
        return
      }
      if (type === 'get_volume' || type === 'set_volume' || type === 'set_mute') {
        const invalid =
          type === 'set_volume'
            ? typeof level !== 'number' || !Number.isInteger(level) || level < 0 || level > 100
            : type === 'set_mute' && typeof muted !== 'boolean'
        if (invalid) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error:
              type === 'set_volume'
                ? 'level phải là số nguyên từ 0 đến 100.'
                : 'muted phải là boolean.'
          })
          return
        }
        if (!volume) {
          send(socket, {
            type: 'result',
            requestId,
            ok: false,
            error: 'Dịch vụ âm lượng không khả dụng.'
          })
          return
        }
        const operation =
          type === 'get_volume'
            ? volume.getState()
            : type === 'set_volume'
              ? volume.setLevel(level as number)
              : volume.setMuted(muted as boolean)
        void operation.then(
          (state) => {
            publishVolume(state)
            if (volumeState) send(socket, { type: 'volume_state', ...volumeState })
            else
              send(socket, {
                type: 'volume_error',
                error: volumeError ?? 'Không đọc được âm lượng Windows.'
              })
            send(socket, { type: 'result', requestId, ok: true })
          },
          (error: unknown) => {
            const detail =
              error instanceof Error
                ? error.message.slice(0, 160)
                : 'Không chỉnh được âm lượng Windows.'
            send(socket, { type: 'result', requestId, ok: false, error: detail })
            // Refresh availability without claiming the requested value was applied.
            void volume.getState().then(publishVolume, () => publishVolumeError(detail))
          }
        )
        return
      }
      if (type !== 'open_notepad') {
        send(socket, { type: 'result', requestId, ok: false, error: 'Lệnh không được hỗ trợ.' })
        return
      }

      // No phone-supplied data is ever passed to the process API.
      void Promise.resolve()
        .then(() => launchNotepad())
        .then(
          () => send(socket, { type: 'result', requestId, ok: true }),
          (error: unknown) =>
            send(socket, {
              type: 'result',
              requestId,
              ok: false,
              error: error instanceof Error ? error.message.slice(0, 160) : 'Không mở được Notepad.'
            })
        )
    })
  })

  // Detect a broken USB tunnel even when no application message is being sent.
  const heartbeat = setInterval(() => {
    for (const socket of server.clients) {
      if (!alive.delete(socket)) socket.terminate()
      else if (socket.readyState === WebSocket.OPEN) socket.ping()
    }
  }, 5000)
  heartbeat.unref()

  return {
    close: () => {
      if (!closing) {
        closed = true
        clearInterval(heartbeat)
        unsubscribeVolume?.()
        devices.close()
        unsubscribeActions?.()
        unsubscribeMusic?.()
        unsubscribeSystem?.()
        unsubscribeSpectrum?.()
        unsubscribePerformance?.()
        performanceClients.clear()
        performance?.watch(false)
        spectrumClients.clear()
        spectrum?.watch(false)
        volume?.watch(false)
        system?.watch(false)
        for (const socket of server.clients) socket.terminate()
        alive.clear()
        closing = new Promise<void>((resolve) => server.close(() => resolve()))
      }
      return closing
    }
  }
}
