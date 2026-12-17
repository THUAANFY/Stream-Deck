import assert from 'node:assert/strict'
import test from 'node:test'
import { DeviceControls } from '../src/main/device-controls.ts'

test('mic uses confirmed values, blocks duplicates and rejects removed camera actions', async () => {
  let current = { muted: false, level: 50, revision: 0 }
  let listener
  let failure
  let applyMute
  const watches = []
  const emit = (fields) => {
    current = { ...current, ...fields, revision: current.revision + 1 }
    listener?.(current)
    return current
  }
  const mic = {
    getState: async () => {
      if (failure) throw new Error(failure)
      return emit({})
    },
    setMuted: (muted) =>
      new Promise((resolve) => {
        applyMute = () => resolve(emit({ muted }))
      }),
    subscribe: (state) => {
      listener = state
      return () => {
        listener = undefined
      }
    },
    watch: (enabled) => watches.push(enabled)
  }
  const devices = new DeviceControls(mic, () => {})
  try {
    await devices.refresh()
    devices.watch(true)
    const pending = devices.run('toggle_microphone')
    while (!applyMute) await new Promise((resolve) => setImmediate(resolve))
    assert.equal(devices.snapshot().microphone.muted, false)
    await assert.rejects(devices.run('toggle_microphone'), /đang chờ/)
    await assert.rejects(devices.run('toggle_camera'), /không hợp lệ/)
    applyMute()
    await pending
    assert.equal(devices.snapshot().microphone.muted, true)
    failure = 'Không có mic hoạt động'
    await devices.refresh()
    assert.equal(devices.snapshot().microphone.available, false)
    assert.equal(devices.snapshot().microphone.muted, null)
    failure = undefined
    emit({ muted: false })
    assert.equal(devices.snapshot().microphone.available, true)
  } finally {
    devices.close()
  }
  assert.equal(watches.at(-1), false)
  assert.equal(listener, undefined)
})
