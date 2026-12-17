import assert from 'node:assert/strict'
import { existsSync } from 'node:fs'
import { mkdtemp, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { spawnSync } from 'node:child_process'
import test from 'node:test'
import { VolumeService, volumeHelperPath } from '../src/main/volume-service.ts'

test('helper paths resolve outside app.asar for packaged Windows and inside resources for dev', () => {
  assert.equal(
    volumeHelperPath(false, resolve('desktop'), resolve('packaged/resources')),
    resolve('desktop/resources/volume-helper/UsbDeck.VolumeHelper.exe')
  )
  assert.equal(
    volumeHelperPath(true, resolve('app.asar'), resolve('packaged/resources')),
    resolve('packaged/resources/volume-helper/UsbDeck.VolumeHelper.exe')
  )
})

test('missing helper rejects commands and closes safely without crashing', async () => {
  const service = new VolumeService(resolve('does-not-exist/UsbDeck.VolumeHelper.exe'))
  try {
    await assert.rejects(service.getState(), /helper/i)
    await assert.rejects(service.setMuted(true), /helper/i)
  } finally {
    await service.close()
  }
  await service.close()
})

const path = resolve('resources/volume-helper/UsbDeck.VolumeHelper.exe')
test(
  'the built helper reads Core Audio through one persistent process and can be shut down',
  {
    skip: process.platform !== 'win32' || !existsSync(path)
  },
  async () => {
    const service = new VolumeService(path)
    const observed = []
    const unsubscribe = service.subscribe(
      (state) => observed.push(state),
      () => {}
    )
    try {
      await assert.rejects(service.sendShortcut('Delete', ['Ctrl', 'Alt']), /Ctrl.*Alt.*Delete/)
      await assert.rejects(service.sendShortcut('arbitrary key', []), /phím/i)
      const first = await service.getState()
      const second = await service.getState()
      assert.ok(first.level >= 0 && first.level <= 100)
      assert.equal(typeof first.muted, 'boolean')
      assert.ok(second.revision > first.revision)
      assert.equal(observed.at(-1).revision, second.revision)
    } finally {
      unsubscribe()
      await service.close()
    }
    await assert.rejects(service.getState(), /đóng/)
  }
)

test(
  'all recording endpoints mute and restore individually without changing speaker mute',
  {
    skip: process.platform !== 'win32' || process.env.USB_DECK_TEST_MIC !== '1'
  },
  async () => {
    const speakers = new VolumeService(path)
    const directory = await mkdtemp(join(tmpdir(), 'usbdeck-mic-'))
    try {
      const speaker = await speakers.getState()
      const compiler = join(
        process.env.SystemRoot,
        'Microsoft.NET',
        'Framework64',
        'v4.0.30319',
        'csc.exe'
      )
      const executable = join(directory, 'CaptureAllTests.exe')
      const compiled = spawnSync(
        compiler,
        ['/nologo', `/out:${executable}`, resolve('tests/native/CaptureAllTests.cs')],
        { encoding: 'utf8', windowsHide: true }
      )
      assert.equal(compiled.status, 0, compiled.stdout + compiled.stderr)
      const run = spawnSync(executable, [path, '--write'], {
        encoding: 'utf8',
        windowsHide: true,
        timeout: 15000
      })
      assert.equal(run.status, 0, run.stdout + run.stderr)
      assert.match(run.stdout, /ALL_CAPTURE_MUTE=True/)
      assert.match(run.stdout, /ALL_CAPTURE_MUTE=False/)
      assert.match(run.stdout, /CAPTURE_RESTORE_DONE/)
      assert.equal((await speakers.getState()).muted, speaker.muted)
    } finally {
      await speakers.close()
      assert.ok(directory.startsWith(join(tmpdir(), 'usbdeck-mic-')))
      await rm(directory, { recursive: true, force: true })
    }
  }
)
