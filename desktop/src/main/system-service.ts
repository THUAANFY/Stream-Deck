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
  status: 'loading' | 'empty' | 'ready' | 'missing_metadata' | 'error'
  hasSession: boolean
  title: string
  artist: string
  source: string
  playback: 'playing' | 'paused' | 'stopped' | 'unknown'
  error?: string
  revision: number
  sessionId: string | null
  thumbnail?: string
  canPlay: boolean
  canPause: boolean
  canPrevious: boolean
  canNext: boolean
}

export type SystemFeature = 'brightness' | 'media'

export type MediaAction = 'play' | 'pause' | 'previous' | 'next'

export interface SystemController {
  getBrightness: () => Promise<BrightnessState>
  setBrightness: (level: number) => Promise<BrightnessState>
  getMedia: () => Promise<MediaState>
  controlMedia: (sessionId: string, action: MediaAction) => Promise<MediaState>
  watch: (enabled: boolean) => void
  subscribe: (
    brightness: (state: BrightnessState) => void,
    media: (state: MediaState) => void,
    error: (message: string, feature?: SystemFeature) => void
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
  const capabilities = ['canPlay', 'canPause', 'canPrevious', 'canNext'] as const
  const sessionId = value.sessionId ?? null
  const status =
    value.status ??
    (value.error
      ? 'error'
      : !value.hasSession
        ? 'empty'
        : value.title
          ? 'ready'
          : 'missing_metadata')
  if (
    !['loading', 'empty', 'ready', 'missing_metadata', 'error'].includes(status as string) ||
    typeof value.hasSession !== 'boolean' ||
    typeof value.title !== 'string' ||
    typeof value.artist !== 'string' ||
    typeof value.source !== 'string' ||
    !['playing', 'paused', 'stopped', 'unknown'].includes(value.playback as string) ||
    (value.error != null && typeof value.error !== 'string') ||
    (sessionId !== null &&
      (typeof sessionId !== 'string' || !sessionId.trim() || sessionId.length > 128)) ||
    capabilities.some((key) => value[key] !== undefined && typeof value[key] !== 'boolean') ||
    (capabilities.some((key) => value[key] === true) &&
      (!value.hasSession || sessionId === null)) ||
    (!value.hasSession && sessionId !== null)
  )
    throw new Error('Invalid media state')
  return {
    status: status as MediaState['status'],
    hasSession: value.hasSession,
    title: value.title.slice(0, 512),
    artist: value.artist.slice(0, 256),
    source: value.source.slice(0, 160),
    playback: value.playback as MediaState['playback'],
    error: typeof value.error === 'string' ? value.error.slice(0, 160) : undefined,
    sessionId: sessionId as string | null,
    thumbnail:
      value.hasSession &&
      typeof value.thumbnail === 'string' &&
      value.thumbnail.length <= 4 * 1024 * 1024 + 23 &&
      /^data:image\/(?:png|jpeg|gif|bmp);base64,[A-Za-z0-9+/]+={0,2}$/.test(value.thumbnail)
        ? value.thumbnail
        : undefined,
    canPlay: value.canPlay === true,
    canPause: value.canPause === true,
    canPrevious: value.canPrevious === true,
    canNext: value.canNext === true,
    revision
  }
}

type NativeChild = ChildProcessWithoutNullStreams
type LaunchHelper = (path: string, feature: SystemFeature) => NativeChild

/** One independently supervised pipe for one native feature. No commands are replayed. */
class FeaturePipe<T> {
  private child?: NativeChild
  private generation = 0
  private pending = new Map<
    string,
    {
      resolve: (value: T) => void
      reject: (error: Error) => void
      timer: ReturnType<typeof setTimeout>
    }
  >()
  private nextId = 0
  private revision = 0
  private nativeMediaSnapshot?: { sequence: number; state: T }
  private watching = false
  private closed = false
  private failure?: string
  private restartTimer?: ReturnType<typeof setTimeout>
  private retries = 0
  private closing?: Promise<void>
  private readonly path: string
  private readonly kind: SystemFeature
  private readonly launch: LaunchHelper
  private readonly parse: (value: unknown, revision: number) => T
  private readonly publish: (value: T) => void
  private readonly report: (error: string) => void

  constructor(
    path: string,
    kind: SystemFeature,
    launch: LaunchHelper,
    parse: (value: unknown, revision: number) => T,
    publish: (value: T) => void,
    report: (error: string) => void
  ) {
    this.path = path
    this.kind = kind
    this.launch = launch
    this.parse = parse
    this.publish = publish
    this.report = report
    this.start()
  }

  private get label(): string {
    return this.kind === 'media' ? 'media' : 'độ sáng'
  }

  private start(): void {
    if (this.closed) return
    this.restartTimer = undefined
    this.failure = undefined
    this.nativeMediaSnapshot = undefined
    const token = ++this.generation
    try {
      const child = (this.child = this.launch(this.path, this.kind))
      const current = (): boolean => !this.closed && token === this.generation
      child.on('error', () => {
        if (current()) this.fail(`Không khởi chạy được helper ${this.label}. Đang thử lại…`)
      })
      child.on('exit', () => {
        if (current()) this.fail(`Helper ${this.label} đã dừng. Đang thử lại…`)
      })
      child.stdin.on('error', () => {
        if (current()) this.fail(`Mất kết nối helper ${this.label}. Đang thử lại…`)
      })
      createInterface({ input: child.stdout }).on('line', (line) => {
        if (current()) this.handle(line)
      })
      createInterface({ input: child.stderr }).on('line', (line) => {
        if (current()) console.warn(`[USB Deck ${this.kind}] ${line.slice(0, 400)}`)
      })
      if (this.watching) child.stdin.write(JSON.stringify({ type: 'watch', enabled: true }) + '\n')
    } catch {
      this.fail(`Không khởi chạy được helper ${this.label}. Đang thử lại…`)
    }
  }

  private retry(): void {
    if (this.closed || !this.watching || this.restartTimer) return
    this.restartTimer = setTimeout(() => this.start(), Math.min(1000 * 2 ** this.retries++, 10000))
  }

  private fail(message: string): void {
    if (this.closed || this.failure) return
    this.failure = message
    ++this.generation
    const old = this.child
    this.child = undefined
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer)
      pending.reject(new Error(message))
    }
    this.pending.clear()
    this.report(message)
    old?.kill()
    this.retry()
  }

  private handle(line: string): void {
    try {
      if (line.length > (this.kind === 'media' ? 5 * 1024 * 1024 : 16384))
        throw new Error('Native packet too large')
      const message = JSON.parse(line) as Record<string, unknown>
      const id = typeof message.id === 'string' ? message.id : undefined
      const pending = id ? this.pending.get(id) : undefined
      if (pending && message.ok !== true) {
        clearTimeout(pending.timer)
        this.pending.delete(id!)
        pending.reject(
          new Error(
            typeof message.error === 'string'
              ? message.error.slice(0, 160)
              : `Không thực hiện được lệnh ${this.label}.`
          )
        )
        return
      }
      if (message.type === `${this.kind}_error`) {
        this.report(
          typeof message.error === 'string'
            ? message.error.slice(0, 160)
            : `Không đọc được ${this.label} Windows.`
        )
        return
      }
      if (!pending && message.type !== `${this.kind}_state`) return
      const sequence =
        this.kind === 'media'
          ? (message.state as Record<string, unknown> | undefined)?.sequence
          : undefined
      if (sequence !== undefined && (!Number.isSafeInteger(sequence) || (sequence as number) < 0))
        throw new Error('Invalid native media sequence')
      const parsed = this.parse(message.state, this.revision + 1)
      // A command reply may be written after a newer event packet. Never give the old snapshot
      // a new transport revision; resolve its request with the latest measured state instead.
      const late =
        typeof sequence === 'number' &&
        this.nativeMediaSnapshot !== undefined &&
        sequence <= this.nativeMediaSnapshot.sequence
      const state = late ? this.nativeMediaSnapshot!.state : parsed
      this.retries = 0
      if (!late) {
        ++this.revision
        if (typeof sequence === 'number') this.nativeMediaSnapshot = { sequence, state }
        this.publish(state)
      }
      if (pending) {
        clearTimeout(pending.timer)
        this.pending.delete(id!)
        pending.resolve(state)
      }
    } catch {
      this.fail(`Helper ${this.label} gửi dữ liệu không hợp lệ. Đang thử lại…`)
    }
  }

  request(type: string, fields: object = {}): Promise<T> {
    if (this.closed) return Promise.reject(new Error('Helper đã đóng.'))
    if (this.failure || !this.child) {
      this.retry()
      return Promise.reject(new Error(this.failure ?? `Helper ${this.label} đang kết nối lại.`))
    }
    if (this.pending.size >= 32)
      return Promise.reject(new Error(`${this.label} đang bận. Hãy thử lại.`))
    const child = this.child,
      token = this.generation,
      id = String(++this.nextId)
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        if (type === 'media_control') {
          this.pending.delete(id)
          reject(new Error('Quá thời gian chờ media. Hãy thử lại.'))
        } else this.fail(`Helper ${this.label} không phản hồi. Đang thử lại…`)
      }, 7000)
      this.pending.set(id, { resolve, reject, timer })
      child.stdin.write(JSON.stringify({ type, id, ...fields }) + '\n', (error) => {
        if (error && token === this.generation)
          this.fail(`Không gửi được lệnh tới helper ${this.label}.`)
      })
    })
  }

  watch(enabled: boolean): void {
    if (this.closed) return
    const changed = enabled !== this.watching
    this.watching = enabled
    if (!enabled && this.restartTimer) {
      clearTimeout(this.restartTimer)
      this.restartTimer = undefined
    }
    if (this.failure || !this.child) {
      this.retry()
      return
    }
    if (!changed) return
    const token = this.generation
    this.child.stdin.write(JSON.stringify({ type: 'watch', enabled }) + '\n', (error) => {
      if (error && token === this.generation)
        this.fail(`Không theo dõi được ${this.label} Windows.`)
    })
  }

  close(): Promise<void> {
    if (this.closing) return this.closing
    this.closed = true
    ++this.generation
    if (this.restartTimer) clearTimeout(this.restartTimer)
    this.restartTimer = undefined
    const child = this.child
    this.child = undefined
    for (const pending of this.pending.values()) {
      clearTimeout(pending.timer)
      pending.reject(new Error('Helper đã đóng.'))
    }
    this.pending.clear()
    this.closing = new Promise((resolve) => {
      if (!child || child.exitCode !== null || !child.pid) {
        resolve()
        return
      }
      const timer = setTimeout(() => {
        child.kill()
        resolve()
      }, 1500)
      child.once('close', () => {
        clearTimeout(timer)
        resolve()
      })
      child.stdin.end(JSON.stringify({ type: 'shutdown' }) + '\n')
    })
    return this.closing
  }
}

/** Separate processes: a hung GSMTC call cannot block or kill WMI/DDC/CI, and vice versa. */
export class SystemService implements SystemController {
  private readonly brightness: FeaturePipe<BrightnessState>
  private readonly media: FeaturePipe<MediaState>
  private readonly listeners = new Set<{
    brightness: (state: BrightnessState) => void
    media: (state: MediaState) => void
    error: (message: string, feature?: SystemFeature) => void
  }>()

  constructor(
    path: string,
    launch: LaunchHelper = (path, feature) =>
      spawn(path, [`--system-${feature}`], { shell: false, windowsHide: true, stdio: 'pipe' })
  ) {
    this.brightness = new FeaturePipe(
      path,
      'brightness',
      launch,
      parseBrightness,
      (state) => {
        for (const listener of this.listeners) listener.brightness(state)
      },
      (message) => {
        for (const listener of this.listeners) listener.error(message, 'brightness')
      }
    )
    this.media = new FeaturePipe(
      path,
      'media',
      launch,
      parseMedia,
      (state) => {
        for (const listener of this.listeners) listener.media(state)
      },
      (message) => {
        for (const listener of this.listeners) listener.error(message, 'media')
      }
    )
  }

  getBrightness(): Promise<BrightnessState> {
    return this.brightness.request('get_brightness')
  }
  setBrightness(level: number): Promise<BrightnessState> {
    if (!Number.isInteger(level) || level < 0 || level > 100)
      return Promise.reject(new Error('Độ sáng phải là số nguyên từ 0 đến 100.'))
    return this.brightness.request('set_brightness', { level })
  }
  getMedia(): Promise<MediaState> {
    return this.media.request('get_media')
  }
  controlMedia(sessionId: string, action: MediaAction): Promise<MediaState> {
    if (
      !sessionId.trim() ||
      sessionId.length > 128 ||
      !['play', 'pause', 'previous', 'next'].includes(action)
    )
      return Promise.reject(new Error('Lệnh media không hợp lệ.'))
    return this.media.request('media_control', { sessionId, action })
  }
  watch(enabled: boolean): void {
    this.brightness.watch(enabled)
    this.media.watch(enabled)
  }
  subscribe(
    brightness: (state: BrightnessState) => void,
    media: (state: MediaState) => void,
    error: (message: string, feature?: SystemFeature) => void
  ): () => void {
    const listener = { brightness, media, error }
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  async close(): Promise<void> {
    this.listeners.clear()
    await Promise.all([this.brightness.close(), this.media.close()])
  }
}
