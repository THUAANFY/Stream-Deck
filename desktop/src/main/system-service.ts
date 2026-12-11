import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process'
import { createInterface } from 'node:readline'

export interface BrightnessState {
  supported: boolean
  level: number | null
  monitor: string
  reason?: string
  revision: number
}

export interface MediaState {
  hasSession: boolean
  title: string
  artist: string
  source: string
  playback: 'playing' | 'paused' | 'stopped' | 'unknown'
  error?: string
  revision: number
}

export interface SystemController {
  getBrightness: () => Promise<BrightnessState>
  setBrightness: (level: number) => Promise<BrightnessState>
  getMedia: () => Promise<MediaState>
  watch: (enabled: boolean) => void
  subscribe: (
    brightness: (state: BrightnessState) => void,
    media: (state: MediaState) => void,
    error: (message: string) => void
  ) => () => void
  close: () => Promise<void>
}

export function parseBrightness(raw: unknown, revision: number): BrightnessState {
  if (!raw || typeof raw !== 'object') throw new Error('Invalid brightness state')
  const value = raw as Record<string, unknown>
  if (
    typeof value.supported !== 'boolean' ||
    typeof value.monitor !== 'string' ||
    (value.supported
      ? !Number.isInteger(value.level) ||
        (value.level as number) < 0 ||
        (value.level as number) > 100
      : value.level !== null) ||
    (value.reason != null && typeof value.reason !== 'string')
  )
    throw new Error('Invalid brightness state')
  return {
    supported: value.supported,
    level: value.level as number | null,
    monitor: value.monitor.slice(0, 160),
    reason: typeof value.reason === 'string' ? value.reason.slice(0, 160) : undefined,
    revision
  }
}

export function parseMedia(raw: unknown, revision: number): MediaState {
  if (!raw || typeof raw !== 'object') throw new Error('Invalid media state')
  const value = raw as Record<string, unknown>
  if (
    typeof value.hasSession !== 'boolean' ||
    typeof value.title !== 'string' ||
    typeof value.artist !== 'string' ||
    typeof value.source !== 'string' ||
    !['playing', 'paused', 'stopped', 'unknown'].includes(value.playback as string) ||
    (value.error != null && typeof value.error !== 'string')
  )
    throw new Error('Invalid media state')
  return {
    hasSession: value.hasSession,
    title: value.title.slice(0, 512),
    artist: value.artist.slice(0, 256),
    source: value.source.slice(0, 160),
    playback: value.playback as MediaState['playback'],
    error: typeof value.error === 'string' ? value.error.slice(0, 160) : undefined,
    revision
  }
}

/** Separate native pipe: a slow DDC/CI monitor cannot block Core Audio/SendInput. */
export class SystemService implements SystemController {
  private readonly child: ChildProcessWithoutNullStreams
  private readonly listeners = new Set<{
    brightness: (state: BrightnessState) => void
    media: (state: MediaState) => void
    error: (message: string) => void
  }>()
  private readonly pending = new Map<
    string,
    {
      kind: 'brightness' | 'media'
      resolve: (state: BrightnessState | MediaState) => void
      reject: (error: Error) => void
      timer: ReturnType<typeof setTimeout>
    }
  >()
  private nextId = 0
  private brightnessRevision = 0
  private mediaRevision = 0
  private watching = false
  private closed = false
  private failure?: string
  private closing?: Promise<void>

  constructor(path: string) {
    this.child = spawn(path, ['--system'], { shell: false, windowsHide: true, stdio: 'pipe' })
    this.child.on('error', () =>
      this.fail('Không khởi chạy được helper màn hình/media. Hãy mở lại USB Deck.')
    )
    this.child.on('exit', () => {
      if (!this.closed) this.fail('Helper màn hình/media đã dừng. Hãy mở lại USB Deck.')
    })
    this.child.stdin.on('error', () => this.fail('Mất kết nối helper màn hình/media.'))
    this.child.stderr.on('data', () => {})
    createInterface({ input: this.child.stdout }).on('line', (line) => this.handleLine(line))
  }

  private fail(message: string): void {
    if (this.closed || this.failure) return
    this.failure = message
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer)
      pending.reject(new Error(message))
    }
    this.pending.clear()
    for (const listener of this.listeners) listener.error(message)
    this.child.kill()
  }

  private handleLine(line: string): void {
    if (this.closed || this.failure) return
    try {
      if (line.length > 16384) throw new Error('Oversized helper state')
      const message = JSON.parse(line) as Record<string, unknown>
      const pending = typeof message.id === 'string' ? this.pending.get(message.id) : undefined
      if (pending && message.ok !== true) {
        clearTimeout(pending.timer)
        this.pending.delete(message.id as string)
        pending.reject(
          new Error(
            typeof message.error === 'string'
              ? message.error.slice(0, 160)
              : 'Không thực hiện được lệnh Windows.'
          )
        )
        return
      }
      const kind =
        message.type === 'brightness_state'
          ? 'brightness'
          : message.type === 'media_state'
            ? 'media'
            : pending?.kind
      if (!kind) return
      let state: BrightnessState | MediaState
      if (kind === 'brightness') {
        state = parseBrightness(message.state, ++this.brightnessRevision)
        for (const listener of this.listeners) listener.brightness(state)
      } else {
        state = parseMedia(message.state, ++this.mediaRevision)
        for (const listener of this.listeners) listener.media(state)
      }
      if (pending) {
        clearTimeout(pending.timer)
        this.pending.delete(message.id as string)
        pending.resolve(state)
      }
    } catch {
      this.fail('Helper gửi dữ liệu màn hình/media không hợp lệ.')
    }
  }

  private request(
    kind: 'brightness' | 'media',
    type: string,
    fields: object = {}
  ): Promise<BrightnessState | MediaState> {
    if (this.closed || this.failure)
      return Promise.reject(new Error(this.failure ?? 'Helper đã đóng.'))
    if (this.pending.size >= 32) return Promise.reject(new Error('Màn hình đang bận. Hãy thử lại.'))
    const id = String(++this.nextId)
    return new Promise((resolve, reject) => {
      const timer = setTimeout(
        () => this.fail('Helper màn hình/media không phản hồi. Hãy mở lại USB Deck.'),
        7000
      )
      this.pending.set(id, { kind, resolve, reject, timer })
      this.child.stdin.write(JSON.stringify({ type, id, ...fields }) + '\n', (error) => {
        if (error) this.fail('Không gửi được lệnh tới helper màn hình/media.')
      })
    })
  }

  getBrightness(): Promise<BrightnessState> {
    return this.request('brightness', 'get_brightness') as Promise<BrightnessState>
  }
  setBrightness(level: number): Promise<BrightnessState> {
    if (!Number.isInteger(level) || level < 0 || level > 100)
      return Promise.reject(new Error('Độ sáng phải là số nguyên từ 0 đến 100.'))
    return this.request('brightness', 'set_brightness', { level }) as Promise<BrightnessState>
  }
  getMedia(): Promise<MediaState> {
    return this.request('media', 'get_media') as Promise<MediaState>
  }

  watch(enabled: boolean): void {
    if (this.closed || this.failure || this.watching === enabled) return
    this.watching = enabled
    this.child.stdin.write(JSON.stringify({ type: 'watch', enabled }) + '\n', (error) => {
      if (error) this.fail('Không theo dõi được màn hình/media Windows.')
    })
  }

  subscribe(
    brightness: (state: BrightnessState) => void,
    media: (state: MediaState) => void,
    error: (message: string) => void
  ): () => void {
    const listener = { brightness, media, error }
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  close(): Promise<void> {
    if (this.closing) return this.closing
    this.closed = true
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer)
      pending.reject(new Error('Helper đã đóng.'))
    }
    this.pending.clear()
    this.listeners.clear()
    this.closing = new Promise<void>((resolve) => {
      if (this.child.exitCode !== null || !this.child.pid) {
        resolve()
        return
      }
      const timer = setTimeout(() => {
        this.child.kill()
        resolve()
      }, 1500)
      this.child.once('close', () => {
        clearTimeout(timer)
        resolve()
      })
      this.child.stdin.end(JSON.stringify({ type: 'shutdown' }) + '\n')
    })
    return this.closing
  }
}
