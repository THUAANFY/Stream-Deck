import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process'
import { createInterface } from 'node:readline'

export type MetricStatus = 'loading' | 'ready' | 'unavailable'
export interface Metric {
  status: MetricStatus
  reason: string | null
  sampleId: number
  sampledAtMs: number
}
export interface UsageMetric extends Metric {
  usage: number | null
}
export interface ByteMetric {
  status: MetricStatus
  reason: string | null
  usedBytes: number | null
  totalBytes: number | null
}
export interface GpuMetric {
  id: string
  name: string
  status: MetricStatus
  reason: string | null
  usage: number | null
}
export interface DiskMetric extends ByteMetric {
  id: string
}
export interface PerformanceState {
  streamId: string
  sequence: number
  sampledAtMs: number
  cpu: UsageMetric
  gpu: Metric & { items: GpuMetric[] }
  ram: Metric & ByteMetric
  disks: Metric & { items: DiskMetric[] }
}
export interface PerformanceController {
  watch(enabled: boolean): void
  snapshot(): PerformanceState | undefined
  subscribe(listener: (state: PerformanceState) => void): () => void
  close(): Promise<void>
}
const object = (value: unknown): Record<string, unknown> => {
  if (!value || typeof value !== 'object' || Array.isArray(value)) throw new Error('Invalid metric')
  return value as Record<string, unknown>
}
const integer = (value: unknown): number => {
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0)
    throw new Error('Invalid integer')
  return value
}
const text = (value: unknown, max: number): string => {
  if (typeof value !== 'string' || !value.trim() || value.length > max)
    throw new Error('Invalid label')
  return value
}
function status(value: Record<string, unknown>): Pick<Metric, 'status' | 'reason'> {
  if (!['loading', 'ready', 'unavailable'].includes(value.status as string))
    throw new Error('Invalid metric status')
  if (value.reason != null && (typeof value.reason !== 'string' || value.reason.length > 160))
    throw new Error('Invalid reason')
  return { status: value.status as MetricStatus, reason: (value.reason as string | null) ?? null }
}
function base(raw: unknown): Metric {
  const value = object(raw)
  return {
    ...status(value),
    sampleId: integer(value.sampleId),
    sampledAtMs: integer(value.sampledAtMs)
  }
}
function usage(raw: unknown): { usage: number | null } {
  const value = object(raw)
  if (value.status !== 'ready') return { usage: null }
  if (
    typeof value.usage !== 'number' ||
    !Number.isFinite(value.usage) ||
    value.usage < 0 ||
    value.usage > 100
  )
    throw new Error('Invalid usage')
  return { usage: value.usage }
}
function bytes(raw: unknown): ByteMetric {
  const value = object(raw),
    common = status(value)
  if (common.status !== 'ready') return { ...common, usedBytes: null, totalBytes: null }
  const usedBytes = integer(value.usedBytes),
    totalBytes = integer(value.totalBytes)
  if (!totalBytes || usedBytes > totalBytes) throw new Error('Invalid capacity')
  return { ...common, usedBytes, totalBytes }
}
export function emptyPerformance(reason?: string): PerformanceState {
  const common: Metric = {
    status: reason ? 'unavailable' : 'loading',
    reason: reason ?? null,
    sampleId: 0,
    sampledAtMs: 0
  }
  return {
    streamId: 'initial',
    sequence: 0,
    sampledAtMs: Date.now(),
    cpu: { ...common, usage: null },
    gpu: { ...common, items: [] },
    ram: { ...common, usedBytes: null, totalBytes: null },
    disks: { ...common, items: [] }
  }
}
export function parsePerformance(raw: unknown): PerformanceState {
  const value = object(raw)
  const parsed = emptyPerformance()
  parsed.streamId = text(value.streamId, 80)
  parsed.sequence = integer(value.sequence)
  parsed.sampledAtMs = integer(value.sampledAtMs)
  const unavailable = (name: string): Metric => ({
    status: 'unavailable',
    reason: `Không đọc được ${name} Windows`,
    sampleId: 0,
    sampledAtMs: 0
  })
  try {
    parsed.cpu = { ...base(value.cpu), ...usage(value.cpu) }
  } catch {
    parsed.cpu = { ...unavailable('CPU'), usage: null }
  }
  try {
    const gpu = object(value.gpu),
      common = base(gpu)
    const rows = gpu.items ?? (common.status !== 'ready' ? [] : undefined)
    if (!Array.isArray(rows) || rows.length > 32) throw new Error('Invalid GPU list')
    const items = rows.map((raw) => {
      const item = object(raw)
      return { id: text(item.id, 128), name: text(item.name, 160), ...status(item), ...usage(item) }
    })
    if (new Set(items.map((item) => item.id)).size !== items.length)
      throw new Error('Duplicate GPU')
    parsed.gpu = { ...common, items }
  } catch {
    parsed.gpu = { ...unavailable('GPU'), items: [] }
  }
  try {
    parsed.ram = { ...base(value.ram), ...bytes(value.ram) }
  } catch {
    parsed.ram = { ...unavailable('RAM'), usedBytes: null, totalBytes: null }
  }
  try {
    const disks = object(value.disks),
      common = base(disks)
    const rows = disks.items ?? (common.status !== 'ready' ? [] : undefined)
    if (!Array.isArray(rows) || rows.length > 64) throw new Error('Invalid drive list')
    const items = rows.map((raw) => {
      const item = object(raw)
      return { id: text(item.id, 16), ...bytes(item) }
    })
    if (new Set(items.map((item) => item.id)).size !== items.length)
      throw new Error('Duplicate drive')
    parsed.disks = { ...common, items }
  } catch {
    parsed.disks = { ...unavailable('ổ đĩa'), items: [] }
  }
  return parsed
}

/** Optional, independent mode of the existing native helper; no sampler while the tab is hidden. */
export class PerformanceService implements PerformanceController {
  private child?: ChildProcessWithoutNullStreams
  private readonly listeners = new Set<(state: PerformanceState) => void>()
  private latest?: PerformanceState
  private enabled = false
  private closed = false
  private generation = 0
  private retry?: ReturnType<typeof setTimeout>
  private readonly stopping = new Set<Promise<void>>()
  private readonly path: string
  private readonly launch: (path: string) => ChildProcessWithoutNullStreams
  constructor(
    path: string,
    launch = (file: string): ChildProcessWithoutNullStreams =>
      spawn(file, ['--performance'], { shell: false, windowsHide: true, stdio: 'pipe' })
  ) {
    this.path = path
    this.launch = launch
  }
  snapshot(): PerformanceState | undefined {
    return this.enabled ? this.latest : undefined
  }
  subscribe(listener: (state: PerformanceState) => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  private publish(state: PerformanceState): void {
    this.latest = state
    for (const listener of this.listeners) {
      try {
        listener(state)
      } catch {
        console.warn('[USB Deck performance] subscriber failed')
      }
    }
  }
  watch(enabled: boolean): void {
    if (this.closed || this.enabled === enabled) return
    this.enabled = enabled
    if (enabled) this.start()
    else {
      if (this.retry) clearTimeout(this.retry)
      this.retry = undefined
      this.latest = undefined
      this.stopChild()
    }
  }
  private start(): void {
    if (!this.enabled || this.closed || this.child) return
    const token = ++this.generation
    this.publish({ ...emptyPerformance(), streamId: `service-${token}` })
    const current = (): boolean => token === this.generation && this.enabled && !this.closed
    const failed = (): void => {
      if (!current()) return
      this.stopChild()
      this.publish({
        ...emptyPerformance('Không đọc được helper hiệu năng. Đang thử lại…'),
        streamId: `service-${this.generation}`
      })
      this.retry = setTimeout(() => {
        this.retry = undefined
        this.start()
      }, 1500)
      this.retry.unref()
    }
    try {
      const child = (this.child = this.launch(this.path))
      child.on('error', failed)
      child.on('exit', failed)
      child.stdin.on('error', failed)
      child.stderr.on('data', (data) => {
        if (current()) console.warn('[USB Deck performance]', String(data).trim().slice(0, 200))
      })
      createInterface({ input: child.stdout }).on('line', (line) => {
        if (!current()) return
        try {
          if (line.length > 65536) throw new Error('Packet too large')
          const raw = object(JSON.parse(line))
          if (raw.type !== 'performance') throw new Error('Wrong performance packet')
          const state = parsePerformance(raw)
          if (this.latest?.streamId === state.streamId && state.sequence <= this.latest.sequence)
            return
          this.publish(state)
        } catch {
          failed()
        }
      })
      child.stdin.write(JSON.stringify({ type: 'watch', enabled: true }) + '\n')
    } catch {
      failed()
    }
  }
  private stopChild(): void {
    ++this.generation
    const child = this.child
    this.child = undefined
    if (!child) return
    const stopping = new Promise<void>((resolve) => {
      if (child.exitCode !== null) {
        resolve()
        return
      }
      const timer = setTimeout(() => {
        child.kill()
        resolve()
      }, 700)
      child.once('exit', () => {
        clearTimeout(timer)
        resolve()
      })
      child.stdin.end(JSON.stringify({ type: 'shutdown' }) + '\n')
    })
    this.stopping.add(stopping)
    void stopping.finally(() => this.stopping.delete(stopping))
  }
  async close(): Promise<void> {
    if (this.closed) return
    this.watch(false)
    this.closed = true
    await Promise.all(this.stopping)
    this.listeners.clear()
  }
}
