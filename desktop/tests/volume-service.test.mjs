import assert from 'node:assert/strict'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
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
  'removed input-device helper modes exit without accepting commands',
  { skip: process.platform !== 'win32' || !existsSync(path) },
  () => {
    for (const mode of ['--microphone', '--camera']) {
      const result = spawnSync(path, [mode], {
        input: '',
        encoding: 'utf8',
        windowsHide: true,
        timeout: 5000
      })
      assert.equal(result.status, 1)
      assert.equal(result.stdout, '')
      assert.ok(result.stderr.trim())
    }
  }
)
