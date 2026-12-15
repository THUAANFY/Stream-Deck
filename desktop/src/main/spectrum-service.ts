import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process'
import { createInterface } from 'node:readline'

export const SPECTRUM_BANDS = 20
export const quietSpectrum = (): number[] => Array<number>(SPECTRUM_BANDS).fill(0)
export interface SpectrumTrace {
  sequence: number
  processId: number
  capturedUtcMs: number
  producedUtcMs: number
  captureAgeMs: number
  fftMs: number
  fftAgeMs: number
  onsetCount: number
  onsetUtcMs: number
  pipeMs?: number
  holdMs?: number
  sentUtcMs?: number
}
function parseTrace(value: unknown): SpectrumTrace | undefined {
  if (!value || typeof value !== 'object') return undefined
  const trace = value as Record<string, unknown>
  const keys = [
    'sequence',
    'processId',
    'capturedUtcMs',
    'producedUtcMs',
    'captureAgeMs',
    'fftMs',
    'fftAgeMs',
    'onsetCount',
    'onsetUtcMs'
  ]
  if (keys.some((key) => typeof trace[key] !== 'number' || !Number.isFinite(trace[key])))
    return undefined
  return Object.fromEntries(keys.map((key) => [key, trace[key]])) as unknown as SpectrumTrace
}
export function parseSpectrum(value: unknown): number[] {
  if (
    !Array.isArray(value) ||
    value.length !== SPECTRUM_BANDS ||
    value.some(
      (level) => typeof level !== 'number' || !Number.isFinite(level) || level < 0 || level > 1
    )
  ) {
    throw new Error('Invalid spectrum levels')
  }
  return [...value]
}
export interface SpectrumController {
  watch: (enabled: boolean) => void
  subscribe: (listener: (bands: number[], trace?: SpectrumTrace) => void) => () => void
  close: () => Promise<void>
}

/** One optional process, isolated from audio controls/WinRT; one newest pending FFT frame. */
export class SpectrumService implements SpectrumController {
  private child?: ChildProcessWithoutNullStreams
  private readonly listeners = new Set<(bands: number[], trace?: SpectrumTrace) => void>()
  private latest?: { bands: number[]; trace?: SpectrumTrace; receivedAt: number }
  private timer?: ReturnType<typeof setTimeout>
  private lastPublishAt = 0
  private retry?: ReturnType<typeof setTimeout>
  private enabled = false
  private closed = false
  private generation = 0
  private readonly path: string
  private readonly launch: (path: string) => ChildProcessWithoutNullStreams
  private readonly stopping = new Set<Promise<void>>()
  constructor(
    path: string,
    launch = (file: string): ChildProcessWithoutNullStreams =>
      spawn(file, ['--spectrum'], { shell: false, windowsHide: true, stdio: 'pipe' })
  ) {
    this.path = path
    this.launch = launch
  }
  subscribe(listener: (bands: number[], trace?: SpectrumTrace) => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  private publish(bands: number[], trace?: SpectrumTrace): void {
    for (const listener of this.listeners) {
      try {
        listener(bands, trace)
      } catch {
        console.warn('[USB Deck spectrum] subscriber failed')
      }
    }
  }
  watch(enabled: boolean): void {
    if (this.closed || enabled === this.enabled) return
    this.enabled = enabled
    if (!enabled) {
      this.stop()
      return
    }
    this.lastPublishAt = 0
    this.start()
  }
  private offer(bands: number[], trace?: SpectrumTrace): void {
    this.latest = {
      bands,
      trace: trace
        ? { ...trace, pipeMs: Math.max(0, Date.now() - trace.producedUtcMs) }
        : undefined,
      receivedAt: performance.now()
    }
    if (!this.enabled || this.closed) return
    const flush = (): void => {
      if (!this.enabled || this.closed || !this.latest) return
      const current = this.latest
      this.latest = undefined
      this.lastPublishAt = performance.now()
      const timing = current.trace
        ? { ...current.trace, holdMs: this.lastPublishAt - current.receivedAt }
        : undefined
      if (timing && timing.sequence % 10 === 1)
        console.info(
          '[spectrum timing]',
          JSON.stringify({ stage: 'electron', utcMs: Date.now(), ...timing })
        )
      this.publish(current.bands, timing)
    }
    const remaining = 25 - (performance.now() - this.lastPublishAt)
    // Windows timers may round even setTimeout(0) to a full clock tick. A due
    // frame goes straight through; only an actual burst needs a delayed flush.
    if (remaining <= 0) {
      if (this.timer) clearTimeout(this.timer)
      this.timer = undefined
      flush()
      return
    }
    if (this.timer) return
    this.timer = setTimeout(() => {
      this.timer = undefined
      flush()
    }, remaining)
    this.timer.unref()
  }
  private start(): void {
    if (!this.enabled || this.closed || this.child) return
    const token = ++this.generation
    try {
      const child = (this.child = this.launch(this.path))
      const current = (): boolean => token === this.generation && this.enabled && !this.closed
      const failed = (): void => {
        if (!current()) return
        this.stopChild()
        this.offer(quietSpectrum())
        this.retry = setTimeout(() => {
          this.retry = undefined
          this.start()
        }, 1500)
        this.retry.unref()
      }
      child.on('error', failed)
      child.on('exit', failed)
      child.stdin.on('error', failed)
      createInterface({ input: child.stdout }).on('line', (line) => {
        if (!current()) return
        try {
          if (line.length > 2048) throw new Error('Frame too large')
          const packet = JSON.parse(line) as Record<string, unknown>
          if (packet.type !== 'spectrum') throw new Error('Unexpected spectrum packet')
          this.offer(parseSpectrum(packet.bands), parseTrace(packet.trace))
        } catch {
          failed()
        }
      })
      createInterface({ input: child.stderr }).on('line', (line) => {
        if (current()) console.warn('[USB Deck spectrum]', line.slice(0, 200))
      })
      child.stdin.write(JSON.stringify({ type: 'watch', enabled: true }) + '\n')
    } catch {
      this.stopChild()
      this.offer(quietSpectrum())
      this.retry = setTimeout(() => {
        this.retry = undefined
        this.start()
      }, 1500)
      this.retry.unref()
    }
  }
  private stopChild(): void {
    ++this.generation
    const child = this.child
    this.child = undefined
    if (!child) return
    const closing = new Promise<void>((resolve) => {
      const deadline = setTimeout(() => {
        child.kill()
        resolve()
      }, 700)
      child.once('exit', () => {
        clearTimeout(deadline)
        resolve()
      })
      if (child.exitCode !== null) {
        clearTimeout(deadline)
        resolve()
        return
      }
      try {
        child.stdin.end(JSON.stringify({ type: 'shutdown' }) + '\n')
      } catch {
        child.kill()
        clearTimeout(deadline)
        resolve()
      }
    })
    this.stopping.add(closing)
    void closing.finally(() => this.stopping.delete(closing))
  }
  private stop(): void {
    if (this.timer) clearTimeout(this.timer)
    if (this.retry) clearTimeout(this.retry)
    this.timer = undefined
    this.retry = undefined
    this.latest = undefined
    this.stopChild()
  }
  async close(): Promise<void> {
    this.closed = true
    this.enabled = false
    this.stop()
    await Promise.all(this.stopping)
    this.listeners.clear()
  }
}
