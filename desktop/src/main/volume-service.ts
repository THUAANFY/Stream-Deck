import { spawn } from 'node:child_process'
import type { ChildProcessWithoutNullStreams } from 'node:child_process'
import { createInterface } from 'node:readline'
import { join } from 'node:path'
import type { KeyModifier } from '../shared/buttons'

export interface VolumeState {
  level: number
  muted: boolean
  revision: number
}

export interface VolumeController {
  getState: () => Promise<VolumeState>
  setLevel: (level: number) => Promise<VolumeState>
  setMuted: (muted: boolean) => Promise<VolumeState>
  watch: (enabled: boolean) => void
  subscribe: (onState: (state: VolumeState) => void, onError: (error: string) => void) => () => void
  close: () => Promise<void>
}

export function volumeHelperPath(
  packaged: boolean,
  appPath: string,
  resourcesPath: string
): string {
  return join(
    packaged ? resourcesPath : join(appPath, 'resources'),
    'volume-helper',
    'UsbDeck.VolumeHelper.exe'
  )
}

export class VolumeService implements VolumeController {
  private readonly child: ChildProcessWithoutNullStreams
  private readonly listeners = new Set<{
    state: (state: VolumeState) => void
    error: (error: string) => void
  }>()
  private readonly pending = new Map<
    string,
    {
      resolve: (state: VolumeState | void) => void
      reject: (error: Error) => void
      timer: ReturnType<typeof setTimeout>
      shortcut: boolean
    }
  >()
  private nextId = 0
  private revision = 0
  private watching = false
  private closed = false
  private failure: string | undefined
  private closing: Promise<void> | undefined

  private readonly microphone: boolean

  constructor(path: string, microphone = false) {
    this.microphone = microphone
    this.child = spawn(path, microphone ? ['--microphone'] : [], {
      shell: false,
      windowsHide: true,
      stdio: 'pipe'
    })
    this.child.on('error', () =>
      this.fail('Không khởi chạy được helper âm lượng. Hãy build helper và mở lại USB Deck.')
    )
    this.child.on('exit', () => {
      if (!this.closed) this.fail('Helper âm lượng đã dừng. Hãy mở lại USB Deck.')
    })
    this.child.stdin.on('error', () =>
      this.fail('Mất kết nối với helper âm lượng. Hãy mở lại USB Deck.')
    )
    this.child.stderr.on('data', () => {}) // Drain stderr; only JSON lines belong on stdout.
    createInterface({ input: this.child.stdout }).on('line', (line) => this.handleLine(line))
  }

  private fail(message: string): void {
    if (this.closed || this.failure) return
    if (this.microphone)
      message = message.replaceAll('âm lượng', 'mic').replaceAll('Âm lượng', 'Mic')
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
      const message = JSON.parse(line) as Record<string, unknown>
      if (message.type === 'error') {
        if (typeof message.error !== 'string') throw new Error('Invalid helper error')
        for (const listener of this.listeners) listener.error(message.error)
        return
      }
      const pending = typeof message.id === 'string' ? this.pending.get(message.id) : undefined
      if (message.type !== 'state' && !pending) return
      if (pending && message.ok !== true) {
        clearTimeout(pending.timer)
        this.pending.delete(message.id as string)
        pending.reject(
          new Error(
            typeof message.error === 'string' ? message.error : 'Không đọc được âm lượng Windows.'
          )
        )
        return
      }
      if (pending?.shortcut) {
        clearTimeout(pending.timer)
        this.pending.delete(message.id as string)
        pending.resolve()
        return
      }
      const raw = (message.type === 'state' ? message : message.state) as Record<string, unknown>
      if (
        !raw ||
        typeof raw.level !== 'number' ||
        !Number.isInteger(raw.level) ||
        raw.level < 0 ||
        raw.level > 100 ||
        typeof raw.muted !== 'boolean'
      ) {
        throw new Error('Invalid helper state')
      }
      const state = { level: raw.level, muted: raw.muted, revision: ++this.revision }
      // Publish synchronously in pipe order, before resolving a command promise.
      for (const listener of this.listeners) listener.state(state)
      if (pending) {
        clearTimeout(pending.timer)
        this.pending.delete(message.id as string)
        pending.resolve(state)
      }
    } catch {
      this.fail('Helper gửi dữ liệu âm lượng không hợp lệ. Hãy mở lại USB Deck.')
    }
  }

  private request(type: 'send_shortcut', fields: object): Promise<void>
  private request(
    type: 'get_volume' | 'set_volume' | 'set_mute',
    fields?: object
  ): Promise<VolumeState>
  private request(type: string, fields: object = {}): Promise<VolumeState | void> {
    if (this.closed || this.failure)
      return Promise.reject(new Error(this.failure ?? 'Helper đã đóng.'))
    if (this.pending.size >= 64)
      return Promise.reject(new Error('Âm lượng đang bận. Vui lòng thử lại.'))
    const id = String(++this.nextId)
    return new Promise((resolve, reject) => {
      const timer = setTimeout(
        () => this.fail('Helper âm lượng không phản hồi. Hãy mở lại USB Deck.'),
        5000
      )
      this.pending.set(id, { resolve, reject, timer, shortcut: type === 'send_shortcut' })
      this.child.stdin.write(JSON.stringify({ type, id, ...fields }) + '\n', (error) => {
        if (error) this.fail('Không gửi được lệnh tới helper âm lượng.')
      })
    })
  }

  getState(): Promise<VolumeState> {
    return this.request('get_volume')
  }
  setLevel(level: number): Promise<VolumeState> {
    return this.request('set_volume', { level })
  }
  setMuted(muted: boolean): Promise<VolumeState> {
    return this.request('set_mute', { muted })
  }
  sendShortcut(key: string, modifiers: KeyModifier[]): Promise<void> {
    return this.request('send_shortcut', { key, modifiers })
  }

  watch(enabled: boolean): void {
    if (this.closed || this.failure || this.watching === enabled) return
    this.watching = enabled
    this.child.stdin.write(JSON.stringify({ type: 'watch', enabled }) + '\n', (error) => {
      if (error) this.fail('Không theo dõi được âm lượng Windows.')
    })
  }

  subscribe(onState: (state: VolumeState) => void, onError: (error: string) => void): () => void {
    const listener = { state: onState, error: onError }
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
