import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import { PassThrough } from 'node:stream'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import test from 'node:test'
import {
  emptyPerformance,
  parsePerformance,
  PerformanceService
} from '../src/main/performance-service.ts'

function sample(sequence = 1) {
  const info = { status: 'ready', reason: null, sampleId: sequence, sampledAtMs: Date.now() }
  return {
    ...emptyPerformance(),
    type: 'performance',
    streamId: 'test',
    sequence,
    cpu: { ...info, usage: 0 },
    gpu: { ...info, items: [{ id: 'gpu0', name: 'Test GPU', status: 'ready', usage: 12 }] },
    ram: { ...info, usedBytes: 8 * 1024 ** 3, totalBytes: 16 * 1024 ** 3 },
    disks: { ...info, items: [{ id: 'C:', status: 'ready', usedBytes: 100, totalBytes: 200 }] }
  }
}

test('valid zero differs from unavailable; GPU errors do not discard other metrics', () => {
  const raw = sample()
  assert.equal(parsePerformance(raw).cpu.usage, 0)
  raw.gpu.items[0].usage = 101
  const parsed = parsePerformance(raw)
  assert.equal(parsed.gpu.status, 'unavailable')
  assert.equal(parsed.cpu.status, 'ready')
  assert.equal(parsed.ram.usedBytes, 8 * 1024 ** 3)
  assert.equal(parsed.disks.items[0].id, 'C:')
  raw.cpu.status = 'loading'
  assert.equal(parsePerformance(raw).cpu.usage, null)
  raw.ram.usedBytes = raw.ram.totalBytes + 1
  assert.equal(parsePerformance(raw).ram.status, 'unavailable')
  assert.equal(parsePerformance(emptyPerformance()).cpu.usage, null)
  assert.throws(() => parsePerformance({ ...sample(), streamId: [] }))
  assert.throws(() => parsePerformance({ ...sample(), sequence: -1 }))
  const duplicate = sample()
  duplicate.gpu.items.push(duplicate.gpu.items[0])
  assert.equal(parsePerformance(duplicate).gpu.status, 'unavailable')
})

test('performance helper is lazy, stops on hide, rejects old samples and isolates malformed GPU', async () => {
  const children = []
  const service = new PerformanceService('unused', () => {
    const child = new EventEmitter()
    child.stdin = new PassThrough()
    child.stdout = new PassThrough()
    child.stderr = new PassThrough()
    child.exitCode = null
    child.kill = () => {
      child.exitCode = 0
      child.emit('exit', 0)
      return true
    }
    child.stdin.on('finish', child.kill)
    children.push(child)
    return child
  })
  const frames = []
  service.subscribe((value) => frames.push(value))
  try {
    assert.equal(children.length, 0)
    service.watch(true)
    service.watch(true)
    assert.equal(children.length, 1)
    const send = (raw) => children.at(-1).stdout.write(JSON.stringify(raw) + '\n')
    send(sample(2))
    send(sample(1))
    send(sample(2))
    assert.equal(frames.at(-1).sequence, 2)
    assert.equal(frames.length, 2)
    send({ ...sample(3), gpu: null })
    assert.equal(frames.at(-1).gpu.status, 'unavailable')
    assert.equal(frames.at(-1).cpu.status, 'ready')
    service.watch(false)
    const count = frames.length
    send(sample(4))
    assert.equal(frames.length, count)
    assert.equal(service.snapshot(), undefined)
    service.watch(true)
    assert.equal(children.length, 2)
    children[0].stdout.write(JSON.stringify(sample(500)) + '\n')
    send({ ...sample(), streamId: 'new-process' })
    assert.equal(frames.at(-1).streamId, 'new-process')
    children[1].stdout.write('{bad json}\n')
    assert.equal(frames.at(-1).cpu.status, 'unavailable')
    assert.equal(service.snapshot().ram.usedBytes, null)
  } finally {
    await service.close()
  }
  assert.ok(children.every((child) => child.exitCode === 0))
})

const compiler = join(
  process.env.SystemRoot || 'C:\\Windows',
  'Microsoft.NET',
  'Framework64',
  'v4.0.30319',
  'csc.exe'
)
test(
  'native GPU aggregation uses precise LUID and busiest engine, never total engines',
  { skip: process.platform !== 'win32' || !existsSync(compiler) },
  () => {
    const directory = mkdtempSync(join(tmpdir(), 'usb-deck-performance-'))
    const exe = join(directory, 'test.exe')
    try {
      const built = spawnSync(
        compiler,
        [
          '/nologo',
          '/r:System.Web.Extensions.dll',
          '/out:' + exe,
          resolve('native/volume-helper/PerformanceMetrics.cs'),
          resolve('tests/native/PerformanceMetricsTests.cs')
        ],
        { encoding: 'utf8', windowsHide: true }
      )
      assert.equal(built.status, 0, built.stdout + built.stderr)
      const result = spawnSync(exe, [], { encoding: 'utf8', windowsHide: true, timeout: 10000 })
      assert.equal(result.status, 0, result.stdout + result.stderr)
      assert.match(result.stdout, /PERFORMANCE_AGGREGATION_PASS/)
    } finally {
      rmSync(directory, { recursive: true, force: true })
    }
  }
)
