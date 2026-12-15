import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import { PassThrough } from 'node:stream'
import { setTimeout as delay } from 'node:timers/promises'
import { spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import test from 'node:test'
import { SpectrumService, parseSpectrum } from '../src/main/spectrum-service.ts'

test('only twenty finite normalized FFT levels are accepted', () => {
  assert.deepEqual(parseSpectrum(Array(20).fill(0.2)), Array(20).fill(0.2))
  for (const value of [
    null,
    [],
    Array(19).fill(0),
    Array(21).fill(0),
    Array(20).fill(NaN),
    Array(20).fill(Infinity),
    Array(20).fill(-1),
    Array(20).fill(1.1),
    Array(20).fill('0.5')
  ]) {
    assert.throws(() => parseSpectrum(value))
  }
})

test('capture is lazy, coalesces to newest frame without a periodic wait and ignores old pipes after hiding', async () => {
  const children = []
  const service = new SpectrumService('unused', () => {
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
    child.stdin.on('finish', () => child.kill())
    children.push(child)
    return child
  })
  const frames = []
  service.subscribe((bands) => frames.push(bands))
  try {
    assert.equal(children.length, 0)
    service.watch(true)
    service.watch(true)
    assert.equal(children.length, 1)
    for (let index = 0; index < 100; index++)
      children[0].stdout.write(
        JSON.stringify({ type: 'spectrum', bands: Array(20).fill(index / 100) }) + '\n'
      )
    await delay(60)
    assert.equal(frames[0][0], 0, 'first due frame is published synchronously')
    assert.equal(frames.length, 2, 'the rest of a burst becomes one newest frame')
    assert.equal(frames.at(-1)[0], 0.99)
    service.watch(false)
    children[0].stdout.write(JSON.stringify({ type: 'spectrum', bands: Array(20).fill(1) }) + '\n')
    await delay(60)
    assert.equal(frames.length, 2)
    service.watch(true)
    assert.equal(children.length, 2)
    children[1].stdout.write(
      JSON.stringify({ type: 'spectrum', bands: Array(20).fill(0.3) }) + '\n'
    )
    await delay(60)
    assert.equal(frames.at(-1)[0], 0.3)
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
  'FFT orders real tones, preserves anti-phase stereo and returns silence to rest',
  {
    skip: process.platform !== 'win32' || !existsSync(compiler)
  },
  () => {
    const directory = mkdtempSync(join(tmpdir(), 'usbdeck-fft-'))
    try {
      const exe = join(directory, 'SpectrumAnalyzerTests.exe')
      const compiled = spawnSync(
        compiler,
        [
          '/nologo',
          '/out:' + exe,
          resolve('native/volume-helper/SpectrumAnalyzer.cs'),
          resolve('native/volume-helper/SpectrumOnset.cs'),
          resolve('tests/native/SpectrumAnalyzerTests.cs')
        ],
        { encoding: 'utf8', windowsHide: true }
      )
      assert.equal(compiled.status, 0, compiled.stdout + compiled.stderr)
      const result = spawnSync(exe, [], { encoding: 'utf8', windowsHide: true, timeout: 10000 })
      assert.equal(result.status, 0, result.stdout + result.stderr)
      assert.match(result.stdout, /SPECTRUM_FFT_PASS/)
      assert.match(result.stdout, /BEAT_PASS bpm=90.*count=8/)
      assert.match(result.stdout, /BEAT_PASS bpm=160.*count=8/)
    } finally {
      rmSync(directory, { recursive: true, force: true })
    }
  }
)
