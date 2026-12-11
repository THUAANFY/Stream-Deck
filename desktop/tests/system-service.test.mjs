import assert from 'node:assert/strict'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
import test from 'node:test'
import { SystemService, parseBrightness, parseMedia } from '../src/main/system-service.ts'

test('brightness accepts an unsupported display without inventing a value; rejects malformed values', () => {
  const unsupported = {
    supported: false,
    level: null,
    monitor: 'External display',
    reason: 'Không hỗ trợ'
  }
  assert.equal(parseBrightness(unsupported, 2).level, null)
  assert.equal(parseBrightness({ supported: true, level: 0, monitor: 'Primary' }, 3).level, 0)
  assert.equal(parseBrightness({ supported: true, level: 100, monitor: 'Primary' }, 4).level, 100)
  for (const level of [-1, 101, 1.5, '50', null, true])
    assert.throws(() => parseBrightness({ supported: true, level, monitor: 'Primary' }, 1))
  assert.throws(() => parseBrightness({ ...unsupported, level: 50 }, 1))
})

test('media accepts no session and paused metadata; bounds text and rejects unknown playback types', () => {
  const empty = { hasSession: false, title: '', artist: '', source: '', playback: 'unknown' }
  assert.equal(parseMedia(empty, 1).hasSession, false)
  const media = parseMedia(
    {
      ...empty,
      hasSession: true,
      title: 'x'.repeat(1000),
      artist: 'Kênh',
      source: 'Google Chrome',
      playback: 'paused'
    },
    2
  )
  assert.equal(media.title.length, 512)
  assert.equal(media.source, 'Google Chrome')
  assert.equal(media.playback, 'paused')
  assert.throws(() => parseMedia({ ...empty, playback: 'invalid' }, 1))
  assert.throws(() => parseMedia({ ...empty, title: null }, 1))
})

test('unavailable system helper rejects safely without affecting the server process', async () => {
  const service = new SystemService(resolve('missing/system-helper.exe'))
  try {
    await assert.rejects(service.getBrightness(), /helper/i)
  } finally {
    await service.close()
  }
  await service.close()
})

const helper = resolve('resources/volume-helper/UsbDeck.VolumeHelper.exe')
test(
  'native helper reads primary brightness and current GSMTC metadata, then shuts down',
  {
    skip: process.platform !== 'win32' || !existsSync(helper)
  },
  async () => {
    const service = new SystemService(helper)
    try {
      const brightness = await service.getBrightness()
      assert.equal(typeof brightness.supported, 'boolean')
      assert.ok(!brightness.supported || (brightness.level >= 0 && brightness.level <= 100))
      const media = await service.getMedia()
      assert.equal(typeof media.hasSession, 'boolean')
      assert.equal(typeof media.title, 'string')
      await assert.rejects(service.setBrightness(-1), /0.*100/)
      await assert.rejects(service.setBrightness(101), /0.*100/)
    } finally {
      await service.close()
    }
  }
)
