import assert from 'node:assert/strict'
import { existsSync, mkdtempSync, writeFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { spawnSync } from 'node:child_process'
import { resolve, join, dirname, basename } from 'node:path'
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

test('media capabilities require a valid session token; missing legacy flags stay disabled', () => {
  const basic = {
    hasSession: true,
    title: 'Bài hát',
    artist: '',
    source: 'Spotify',
    playback: 'paused'
  }
  const legacy = parseMedia(basic, 1)
  assert.equal(legacy.sessionId, null)
  assert.equal(legacy.canPlay, false)
  const enabled = parseMedia(
    {
      ...basic,
      sessionId: 'opaque-session',
      canPlay: true,
      canPause: false,
      canPrevious: true,
      canNext: false
    },
    2
  )
  assert.equal(enabled.canPrevious, true)
  assert.equal(enabled.canNext, false)
  assert.throws(() => parseMedia({ ...basic, canPlay: true }, 3))
  assert.throws(() => parseMedia({ ...basic, sessionId: 'a', canNext: 'true' }, 3))
  assert.throws(() => parseMedia({ ...basic, hasSession: false, sessionId: 'a', canPlay: true }, 3))
})

const helper = resolve('resources/volume-helper/UsbDeck.VolumeHelper.exe')
const compiler = join(
  process.env.SystemRoot || 'C:\\Windows',
  'Microsoft.NET',
  'Framework64',
  'v4.0.30319',
  'csc.exe'
)

// A timeout test needs a silent command, not a responsive Windows media service.
function timeoutFixture() {
  const directory = mkdtempSync(join(tmpdir(), 'usbdeck-media-timeout-'))
  const executable = join(directory, 'SilentMedia.exe')
  const source = join(directory, 'SilentMedia.cs')
  writeFileSync(
    source,
    `using System;using System.Collections.Generic;using System.Web.Script.Serialization;
class SilentMedia {
static void Main(){Console.InputEncoding=new System.Text.UTF8Encoding(false);Console.OutputEncoding=new System.Text.UTF8Encoding(false);var json=new JavaScriptSerializer();int commands=0;string line;
while((line=Console.ReadLine())!=null){var c=json.Deserialize<Dictionary<string,object>>(line);var type=(string)c["type"];
if(type=="shutdown")return;if(type=="watch")continue;var id=(string)c["id"];
if(type=="media_control"){if(++commands==1)continue;Console.WriteLine(json.Serialize(new{id=id,ok=false,error="Phiên media đã đổi."}));}
else if(type=="get_media")Console.WriteLine(json.Serialize(new{id=id,ok=true,state=new{hasSession=false,title="",artist="",source="",playback="unknown"}}));
else Console.WriteLine(json.Serialize(new{id=id,ok=true,state=new{supported=false,level=(object)null,monitor="Test"}}));
}}}`
  )
  const result = spawnSync(
    compiler,
    [
      '/nologo',
      '/target:exe',
      '/codepage:65001',
      '/reference:System.Web.Extensions.dll',
      '/out:' + executable,
      source
    ],
    { windowsHide: true, encoding: 'utf8' }
  )
  assert.equal(result.status, 0, result.stdout + result.stderr)
  return {
    executable,
    clean() {
      if (
        dirname(directory) === tmpdir() &&
        basename(directory).startsWith('usbdeck-media-timeout-')
      )
        rmSync(directory, { recursive: true, force: true })
    }
  }
}

test(
  'a media command timeout releases the request without killing the native pipe',
  {
    skip: process.platform !== 'win32' || !existsSync(compiler)
  },
  async (t) => {
    const fixture = timeoutFixture()
    const service = new SystemService(fixture.executable)
    try {
      await service.getMedia()
      t.mock.timers.enable({ apis: ['setTimeout'] })
      // A forged token makes this safe even if the helper processes the command later.
      const rejected = assert.rejects(
        service.controlMedia('stale-timeout-test', 'pause'),
        /thời gian chờ media/
      )
      t.mock.timers.tick(7000)
      await rejected
      t.mock.timers.reset()
      const state = await service.getBrightness()
      assert.equal(typeof state.supported, 'boolean')
      await assert.rejects(service.controlMedia('stale-retry-test', 'pause'), /phiên media/i)
    } finally {
      t.mock.timers.reset()
      await service.close()
      fixture.clean()
    }
  }
)
test('optional thumbnail is bounded and invalid artwork cannot discard media metadata', () => {
  const raw = {
    hasSession: true,
    title: 'Video',
    artist: '',
    source: 'Chrome',
    playback: 'playing',
    sessionId: 'current',
    canPause: true
  }
  const image = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUg=='
  assert.equal(parseMedia({ ...raw, thumbnail: image }, 1).thumbnail, image)
  const jpeg = 'data:image/jpeg;base64,/9j/AA=='
  assert.equal(parseMedia({ ...raw, thumbnail: jpeg }, 1).thumbnail, jpeg)
  for (const thumbnail of [null, 42, 'invalid', 'data:image/png;base64,' + 'A'.repeat(4 * 1024 * 1024 + 24)]) {
    const state = parseMedia({ ...raw, thumbnail }, 2)
    assert.equal(state.title, 'Video')
    assert.equal(state.canPause, true)
    assert.equal(state.thumbnail, undefined)
  }
  assert.equal(
    parseMedia({ ...raw, hasSession: false, sessionId: null, canPause: false, thumbnail: image }, 3)
      .thumbnail,
    undefined
  )
})

test(
  'native helper reads primary brightness and current GSMTC metadata, then shuts down',
  {
    skip: process.platform !== 'win32' || !existsSync(helper)
  },
  async () => {
    const service = new SystemService(helper)
    try {
      service.watch(true)
      const brightness = await service.getBrightness()
      assert.equal(typeof brightness.supported, 'boolean')
      assert.ok(!brightness.supported || (brightness.level >= 0 && brightness.level <= 100))
      let media = await service.getMedia()
      const deadline = Date.now() + 6000
      while (media.status === 'loading' && Date.now() < deadline) {
        await new Promise((resolve) => setTimeout(resolve, 100))
        media = await service.getMedia()
      }
      assert.notEqual(media.status, 'loading', 'native media initialization must finish')
      assert.equal(typeof media.hasSession, 'boolean')
      assert.equal(typeof media.title, 'string')
      assert.equal(typeof media.canPlay, 'boolean')
      assert.ok(!media.hasSession || typeof media.sessionId === 'string')
      // Cross the periodic reconciliation boundary, rather than reading the same cached packet.
      await new Promise((resolve) => setTimeout(resolve, 1800))
      const refreshed = await service.getMedia()
      if (media.hasSession && refreshed.hasSession && media.source === refreshed.source)
        assert.equal(
          refreshed.sessionId,
          media.sessionId,
          'fresh broker snapshots preserve the selected app token'
        )
      await assert.rejects(
        service.controlMedia('nonexistent-stale-session', 'pause'),
        /phiên media/i
      )
      await assert.rejects(service.setBrightness(-1), /0.*100/)
      await assert.rejects(service.setBrightness(101), /0.*100/)
    } finally {
      await service.close()
    }
  }
)
