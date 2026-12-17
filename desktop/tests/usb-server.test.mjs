import assert from 'node:assert/strict'
import { once, on } from 'node:events'
import { createServer } from 'node:net'
import { setTimeout as delay } from 'node:timers/promises'
import test from 'node:test'
import { WebSocket } from 'ws'
import { startUsbServer } from '../src/main/usb-server.ts'
import { emptyPerformance } from '../src/main/performance-service.ts'

async function waitFor(predicate, timeout = 2000) {
  const deadline = Date.now() + timeout
  while (!predicate()) {
    if (Date.now() > deadline) throw new Error('Timed out waiting for state')
    await delay(10)
  }
}

test('performance is opt-in per client, sends initial state, and stops after hide/disconnect', async (t) => {
  const watches = []
  let publish
  const snapshot = { ...emptyPerformance(), streamId: 'wire-test', sequence: 1 }
  const performance = {
    watch: (enabled) => watches.push(enabled),
    snapshot: () => snapshot,
    subscribe: (listener) => {
      publish = listener
      return () => {
        publish = undefined
      }
    },
    close: async () => {}
  }
  const { server } = await start(
    t,
    undefined,
    undefined,
    undefined,
    undefined,
    undefined,
    undefined,
    undefined,
    undefined,
    performance
  )
  const first = await connect(t)
  assert.deepEqual(watches, [])
  first.socket.send(JSON.stringify({ type: 'watch_performance', requestId: 'on', enabled: true }))
  assert.deepEqual(await first.receive(), { type: 'performance_state', ...snapshot })
  assert.equal((await first.receive()).ok, true)
  assert.equal(watches.at(-1), true)
  const second = await connect(t)
  const unexpected = []
  second.socket.on('message', (raw) => unexpected.push(JSON.parse(raw.toString())))
  publish({ ...snapshot, sequence: 2 })
  assert.equal((await first.receive()).sequence, 2)
  await delay(30)
  assert.deepEqual(unexpected, [])
  first.socket.send(JSON.stringify({ type: 'watch_performance', requestId: 'off', enabled: false }))
  assert.equal((await first.receive()).ok, true)
  assert.equal(watches.at(-1), false)
  second.socket.send(JSON.stringify({ type: 'watch_performance', requestId: 'on2', enabled: true }))
  assert.equal((await second.receive()).type, 'performance_state')
  assert.equal((await second.receive()).ok, true)
  assert.equal(watches.at(-1), true)
  second.socket.terminate()
  await waitFor(() => watches.at(-1) === false)
  await server.close()
  assert.equal(publish, undefined)
})

async function start(
  t,
  launch = async () => {},
  volume,
  actions,
  system,
  shortcuts,
  music,
  spectrum,
  microphone,
  performance
) {
  const statuses = []
  const server = startUsbServer(
    (status) => statuses.push(status),
    launch,
    volume,
    actions,
    system,
    shortcuts,
    music,
    spectrum,
    microphone,
    performance
  )
  t.after(() => server.close())
  await waitFor(() => statuses.length > 0)
  assert.equal(statuses.at(-1).state, 'waiting')
  return { server, statuses }
}

async function connect(t, options = {}) {
  const { receiveDevices = false, ...socketOptions } = options
  const socket = new WebSocket('ws://127.0.0.1:8765', socketOptions)
  socket.on('error', () => {})
  const messages = on(socket, 'message', { signal: AbortSignal.timeout(15000) })
  t.after(async () => {
    socket.terminate()
    await messages.return()
  })
  await once(socket, 'open')
  const receive = async () => {
    while (true) {
      const value = JSON.parse((await messages.next()).value[0].toString())
      if (receiveDevices || value.type !== 'device_state') return value
    }
  }
  assert.deepEqual(await receive(), { type: 'hello' })
  return { socket, receive }
}

test('validates messages; preserves request ID and waits for launch confirmation', async (t) => {
  let launches = 0
  let confirmLaunch
  const { server, statuses } = await start(t, (...args) => {
    assert.deepEqual(args, [])
    launches++
    return new Promise((resolve) => {
      confirmLaunch = resolve
    })
  })
  const { socket, receive } = await connect(t)
  assert.equal(statuses.at(-1).state, 'connected')
  for (const message of [
    '{',
    'null',
    '[]',
    '42',
    '{}',
    '{"type":42,"requestId":"a"}',
    '{"type":"open_notepad","requestId":42}',
    '{"type":"open_notepad","requestId":" "}',
    JSON.stringify({ type: 'open_notepad', requestId: 'x'.repeat(129) })
  ]) {
    socket.send(message)
    assert.equal((await receive()).type, 'error')
  }
  socket.send(Buffer.from('{}'))
  assert.equal((await receive()).type, 'error')
  socket.send(JSON.stringify({ type: 'run_shell', requestId: 'unknown' }))
  assert.deepEqual(await receive(), {
    type: 'result',
    requestId: 'unknown',
    ok: false,
    error: 'Lệnh không được hỗ trợ.'
  })
  assert.equal(launches, 0)

  socket.send(
    JSON.stringify({
      type: 'open_notepad',
      requestId: 'request-1',
      program: 'cmd.exe',
      args: ['/c', 'ignored']
    })
  )
  await waitFor(() => launches === 1)
  let received = false
  const result = receive().then((value) => {
    received = true
    return value
  })
  await delay(30)
  assert.equal(received, false)
  confirmLaunch()
  assert.deepEqual(await result, { type: 'result', requestId: 'request-1', ok: true })
  socket.close()
  await once(socket, 'close')
  await waitFor(() => statuses.at(-1).state === 'waiting')
  const second = await connect(t)
  const disconnected = once(second.socket, 'close')
  await server.close()
  await disconnected
  await server.close() // shutdown is safe to call twice
})

test('reports process launch failures without losing the WebSocket server', async (t) => {
  await start(t, () => {
    throw new Error('Không khởi chạy được Notepad (ENOENT)')
  })
  const { socket, receive } = await connect(t)
  socket.send(JSON.stringify({ type: 'open_notepad', requestId: 'failed-launch' }))
  assert.deepEqual(await receive(), {
    type: 'result',
    requestId: 'failed-launch',
    ok: false,
    error: 'Không khởi chạy được Notepad (ENOENT)'
  })
  socket.send('{')
  assert.equal((await receive()).type, 'error')
})

test('a busy port becomes a visible error and can be shut down safely', async (t) => {
  const blocker = createServer()
  blocker.listen(8765, '127.0.0.1')
  await once(blocker, 'listening')
  t.after(() => new Promise((resolve) => blocker.close(resolve)))
  let status
  const server = startUsbServer((next) => {
    status = next
  })
  t.after(() => server.close())
  await waitFor(() => status?.state === 'error')
  assert.match(status.message, /8765/)
  await server.close()
})

test('oversized messages close only the offending client', async (t) => {
  await start(t)
  const { socket } = await connect(t)
  const closed = once(socket, 'close')
  socket.send('x'.repeat(4097))
  await closed
  await connect(t)
})

test(
  'heartbeat detects an unresponsive tunnel and allows reconnection',
  { timeout: 15000 },
  async (t) => {
    const { statuses } = await start(t)
    const { socket } = await connect(t, { autoPong: false })
    await once(socket, 'close')
    await waitFor(() => statuses.at(-1).state === 'waiting')
    await connect(t)
  }
)

class FakeVolume {
  current = { level: 46, muted: false, revision: 0 }
  listeners = new Set()
  watching = []
  writes = []
  failure

  emit(fields = {}) {
    this.current = { ...this.current, ...fields, revision: this.current.revision + 1 }
    for (const listener of this.listeners) listener.state(this.current)
    return this.current
  }
  async getState() {
    if (this.failure) throw new Error(this.failure)
    return this.emit()
  }
  async setLevel(level) {
    if (this.failure) throw new Error(this.failure)
    this.writes.push(['level', level])
    return this.emit({ level: Math.round(level / 5) * 5 }) // Device quantization: measured != requested.
  }
  async setMuted(muted) {
    if (this.failure) throw new Error(this.failure)
    this.writes.push(['muted', muted])
    return this.emit({ muted })
  }
  watch(enabled) {
    this.watching.push(enabled)
  }
  subscribe(state, error) {
    const listener = { state, error }
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  async close() {
    this.listeners.clear()
  }
}

async function receiveUntil(receive, predicate) {
  for (let i = 0; i < 30; i++) {
    const message = await receive()
    if (predicate(message)) return message
  }
  throw new Error('Expected protocol message was not found')
}

test('volume commands validate input, read actual state and keep mute independent', async (t) => {
  const volume = new FakeVolume()
  await start(t, undefined, volume)
  const { socket, receive } = await connect(t)
  assert.equal((await receiveUntil(receive, (m) => m.type === 'volume_state')).level, 46)
  for (const [type, fields] of [
    ['set_volume', { level: -1 }],
    ['set_volume', { level: 101 }],
    ['set_volume', { level: 2.5 }],
    ['set_volume', { level: '35' }],
    ['set_volume', {}],
    ['set_mute', { muted: 1 }],
    ['set_mute', { muted: 'false' }]
  ]) {
    const requestId = 'invalid-' + JSON.stringify(fields)
    socket.send(JSON.stringify({ type, requestId, ...fields }))
    const reply = await receiveUntil(
      receive,
      (m) => m.type === 'result' && m.requestId === requestId
    )
    assert.equal(reply.ok, false)
  }
  assert.deepEqual(volume.writes, [])
  socket.send(JSON.stringify({ type: 'set_mute', requestId: 'mute', muted: true }))
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'mute')).ok, true)
  assert.equal(volume.current.muted, true)
  socket.send(JSON.stringify({ type: 'set_volume', requestId: 'volume', level: 37 }))
  const measured = await receiveUntil(receive, (m) => m.type === 'volume_state' && m.level === 35)
  assert.equal(measured.muted, true)
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'volume')).ok, true)
  assert.equal(volume.current.level, 35)
  assert.equal(volume.current.muted, true)
  socket.send(JSON.stringify({ type: 'set_mute', requestId: 'unmute', muted: false }))
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'unmute')).ok, true)
  assert.equal(volume.current.level, 35)
})

test('external volume changes broadcast only on change; watching stops after the last client', async (t) => {
  const volume = new FakeVolume()
  await start(t, undefined, volume)
  const first = await connect(t)
  await receiveUntil(first.receive, (m) => m.type === 'volume_state')
  const second = await connect(t)
  await receiveUntil(second.receive, (m) => m.type === 'volume_state')
  await delay(30)
  const events = []
  second.socket.on('message', (data) => events.push(JSON.parse(data)))
  volume.emit() // Same measured values, newer revision: no broadcast.
  await delay(30)
  assert.equal(events.length, 0)
  volume.emit({ level: 70, muted: true })
  await waitFor(() => events.length === 1)
  assert.equal(events[0].level, 70)
  const firstClosed = once(first.socket, 'close')
  first.socket.close()
  await firstClosed
  assert.ok(!volume.watching.includes(false))
  const secondClosed = once(second.socket, 'close')
  second.socket.close()
  await secondClosed
  await waitFor(() => volume.watching.at(-1) === false)
  const reconnect = await connect(t)
  assert.equal((await receiveUntil(reconnect.receive, (m) => m.type === 'volume_state')).level, 70)
})

test('an unavailable endpoint reports a volume error while Notepad remains usable', async (t) => {
  const volume = new FakeVolume()
  volume.failure = 'Không có thiết bị phát mặc định khả dụng trên Windows.'
  let launches = 0
  await start(
    t,
    async () => {
      launches++
    },
    volume
  )
  const { socket, receive } = await connect(t)
  assert.equal(
    (await receiveUntil(receive, (m) => m.type === 'volume_error')).error,
    volume.failure
  )
  socket.send(JSON.stringify({ type: 'get_volume', requestId: 'unavailable' }))
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'unavailable')).ok, false)
  socket.send(JSON.stringify({ type: 'open_notepad', requestId: 'notepad-still-works' }))
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'notepad-still-works')).ok, true)
  assert.equal(launches, 1)
  volume.failure = undefined
  volume.emit({ level: 60 })
  assert.equal((await receiveUntil(receive, (m) => m.type === 'volume_state')).level, 60)
})

test('sends empty/full layouts on connect and save; runs only button IDs and reports errors', async (t) => {
  let layout = []
  let changed
  let complete
  const runs = []
  const actions = {
    layout: () => layout,
    subscribe: (listener) => {
      changed = listener
      return () => {
        changed = undefined
      }
    },
    run: async (...args) => {
      runs.push(args)
      if (args[0] !== 'saved-id') throw new Error('Nút đã bị xóa.')
      await new Promise((resolve) => {
        complete = resolve
      })
    }
  }
  const { server } = await start(t, undefined, undefined, actions)
  const { socket, receive } = await connect(t)
  assert.deepEqual(await receive(), { type: 'button_layout', buttons: [] })
  layout = [{ id: 'saved-id', label: 'Nút mới', icon: 'app', order: 0 }]
  changed()
  assert.deepEqual((await receive()).buttons, layout)
  for (const buttonId of [null, 1, {}, ' ', 'x'.repeat(129)]) {
    socket.send(JSON.stringify({ type: 'run_action', requestId: 'invalid', buttonId }))
    assert.equal((await receive()).ok, false)
  }
  assert.deepEqual(runs, [])
  socket.send(
    JSON.stringify({
      type: 'run_action',
      requestId: 'action-1',
      buttonId: 'saved-id',
      path: 'cmd.exe',
      key: 'ignored'
    })
  )
  await waitFor(() => complete)
  assert.deepEqual(runs, [['saved-id']])
  complete()
  assert.deepEqual(await receive(), { type: 'result', requestId: 'action-1', ok: true })
  socket.send(JSON.stringify({ type: 'run_action', requestId: 'deleted', buttonId: 'gone' }))
  assert.deepEqual(await receive(), {
    type: 'result',
    requestId: 'deleted',
    ok: false,
    error: 'Nút đã bị xóa.'
  })
  layout = []
  changed()
  assert.deepEqual(await receive(), { type: 'button_layout', buttons: [] })
  const second = await connect(t)
  assert.deepEqual(await second.receive(), { type: 'button_layout', buttons: [] })
  await server.close()
  assert.equal(changed, undefined)
})

test('full thumbnail layouts larger than the old Android limit travel over the same socket', async (t) => {
  const imageData = 'data:image/png;base64,' + Buffer.alloc(48 * 1024).toString('base64')
  const buttons = Array.from({ length: 64 }, (_, order) => ({
    id: 'image-' + order,
    label: 'Nút có ảnh',
    icon: 'browser',
    actionType: 'link',
    order,
    imageData
  }))
  await start(t, undefined, undefined, {
    layout: () => buttons,
    subscribe: () => () => {},
    run: async () => {}
  })
  const { socket, receive } = await connect(t)
  const layout = await receive()
  assert.deepEqual(layout, { type: 'button_layout', buttons })
  assert.ok(JSON.stringify(layout).length > 32768)
  socket.send(
    JSON.stringify({ type: 'run_action', requestId: 'after-images', buttonId: 'image-0' })
  )
  assert.deepEqual(await receive(), { type: 'result', requestId: 'after-images', ok: true })
})

test('late command snapshots cannot overwrite a newer measured volume state', async (t) => {
  const volume = new FakeVolume()
  await start(t, undefined, volume)
  const { socket, receive } = await connect(t)
  await receiveUntil(receive, (m) => m.type === 'volume_state')
  let finish
  volume.setLevel = () => {
    const old = { ...volume.current, level: 30 }
    return new Promise((resolve) => {
      finish = () => resolve(old)
    })
  }
  socket.send(JSON.stringify({ type: 'set_volume', requestId: 'late', level: 30 }))
  await waitFor(() => finish)
  volume.emit({ level: 70 })
  finish()
  const states = []
  await receiveUntil(
    async () => {
      const message = await receive()
      if (message.type === 'volume_state') states.push(message.level)
      return message
    },
    (m) => m.requestId === 'late'
  )
  assert.ok(states.includes(70))
  assert.ok(!states.includes(30))
})

test('brightness validates writes and reads hardware values; media and unsupported state refresh on reconnect', async (t) => {
  const watchers = []
  const writes = []
  let brightnessListener, mediaListener
  let brightness = { supported: true, level: 60, monitor: 'Primary', revision: 0 }
  let media = {
    hasSession: false,
    title: '',
    artist: '',
    source: '',
    playback: 'unknown',
    revision: 0
  }
  const system = {
    async getBrightness() {
      brightness = { ...brightness, revision: brightness.revision + 1 }
      brightnessListener(brightness)
      return brightness
    },
    async setBrightness(level) {
      writes.push(level)
      if (!brightness.supported) throw new Error('Màn hình này không hỗ trợ chỉnh độ sáng')
      brightness = { ...brightness, level: Math.round(level / 5) * 5 }
      return this.getBrightness()
    },
    async getMedia() {
      media = { ...media, revision: media.revision + 1 }
      mediaListener(media)
      return media
    },
    watch(enabled) {
      watchers.push(enabled)
    },
    subscribe(onBrightness, onMedia) {
      brightnessListener = onBrightness
      mediaListener = onMedia
      return () => {}
    }
  }
  await start(t, undefined, undefined, undefined, system)
  const { socket, receive } = await connect(t)
  const until = async (predicate) => {
    for (;;) {
      const next = await receive()
      if (predicate(next)) return next
    }
  }
  assert.equal((await until((message) => message.type === 'brightness_state')).level, 60)
  assert.equal((await until((message) => message.type === 'media_state')).hasSession, false)
  for (const level of [-1, 101, 12.5, '40', null, true]) {
    socket.send(JSON.stringify({ type: 'set_brightness', requestId: 'bad', level }))
    assert.equal((await until((message) => message.requestId === 'bad')).ok, false)
  }
  assert.deepEqual(writes, [])
  socket.send(JSON.stringify({ type: 'set_brightness', requestId: 'write', level: 47 }))
  assert.equal((await until((message) => message.type === 'brightness_state')).level, 45)
  assert.equal((await until((message) => message.requestId === 'write')).ok, true)
  media = {
    ...media,
    hasSession: true,
    title: 'Video thử',
    artist: 'Kênh thử',
    source: 'Google Chrome',
    playback: 'playing',
    revision: media.revision + 1
  }
  mediaListener(media)
  assert.equal((await until((message) => message.type === 'media_state')).title, 'Video thử')
  media = { ...media, playback: 'paused', revision: media.revision + 1 }
  mediaListener(media)
  assert.equal((await until((message) => message.type === 'media_state')).playback, 'paused')
  brightness = {
    ...brightness,
    supported: false,
    level: null,
    reason: 'Màn hình này không hỗ trợ chỉnh độ sáng',
    revision: brightness.revision + 1
  }
  brightnessListener(brightness)
  assert.equal((await until((message) => message.type === 'brightness_state')).supported, false)
  socket.send(JSON.stringify({ type: 'set_brightness', requestId: 'unsupported', level: 50 }))
  assert.equal((await until((message) => message.requestId === 'unsupported')).ok, false)
  socket.send('{')
  assert.equal((await until((message) => message.type === 'error')).type, 'error')
  socket.close()
  await once(socket, 'close')
  await waitFor(() => watchers.at(-1) === false)
  const next = await connect(t)
  const latest = []
  while (
    !latest.some((message) => message.type === 'brightness_state') ||
    !latest.some((message) => message.type === 'media_state')
  )
    latest.push(await next.receive())
  assert.equal(latest.find((message) => message.type === 'brightness_state').supported, false)
  assert.equal(latest.find((message) => message.type === 'media_state').playback, 'paused')
})

test('media controls preserve the displayed session, validate actions, refresh errors and broadcast real capability changes', async (t) => {
  let current = {
    hasSession: true,
    title: 'A',
    artist: 'Kênh',
    source: 'Chrome',
    playback: 'playing',
    sessionId: 'session-a',
    canPlay: true,
    canPause: true,
    canPrevious: true,
    canNext: false,
    revision: 0
  }
  let onMedia
  const writes = []
  const system = {
    watch: () => undefined,
    subscribe(brightness, media) {
      onMedia = media
      return () => {}
    },
    async getBrightness() {
      return { supported: false, level: null, monitor: 'None', revision: 1 }
    },
    async getMedia() {
      current = { ...current, revision: current.revision + 1 }
      onMedia(current)
      return current
    },
    async controlMedia(sessionId, action) {
      writes.push({ sessionId, action })
      if (sessionId !== current.sessionId) throw new Error('Phiên media đã đổi. Hãy thử lại.')
      const capabilities = {
        play: 'canPlay',
        pause: 'canPause',
        previous: 'canPrevious',
        next: 'canNext'
      }
      if (!current[capabilities[action]]) throw new Error('Phiên media không hỗ trợ thao tác này.')
      if (action === 'play' || action === 'pause')
        current = { ...current, playback: action === 'play' ? 'playing' : 'paused' }
      return this.getMedia()
    }
  }
  await start(t, undefined, undefined, undefined, system)
  const { socket, receive } = await connect(t)
  const until = async (predicate) => {
    for (;;) {
      const m = await receive()
      if (predicate(m)) return m
    }
  }
  const snapshot = await until((m) => m.type === 'media_state')
  assert.equal(snapshot.canNext, false)
  assert.equal(snapshot.sessionId, 'session-a')
  const image = 'data:image/jpeg;base64,/9j/AA=='
  current = { ...current, thumbnail: image, revision: current.revision + 1 }
  onMedia(current)
  assert.equal(
    (await until((m) => m.type === 'media_state' && m.revision === current.revision)).thumbnail,
    image
  )
  for (const invalid of [
    { action: 'toggle', sessionId: 'session-a' },
    { action: 'play', sessionId: 42 },
    { action: 42, sessionId: 'session-a' },
    { action: 'pause', sessionId: '' }
  ]) {
    socket.send(JSON.stringify({ type: 'media_control', requestId: 'invalid-media', ...invalid }))
    assert.equal((await until((m) => m.requestId === 'invalid-media')).ok, false)
  }
  assert.equal(writes.length, 0)
  socket.send(
    JSON.stringify({
      type: 'media_control',
      requestId: 'pause-a',
      sessionId: 'session-a',
      action: 'pause'
    })
  )
  const paused = await until((m) => m.type === 'media_state')
  assert.equal(paused.playback, 'paused')
  assert.equal(Object.hasOwn(paused, 'thumbnail'), false, 'playback does not resend artwork')
  assert.equal((await until((m) => m.requestId === 'pause-a')).ok, true)
  socket.send(
    JSON.stringify({
      type: 'media_control',
      requestId: 'unsupported-next',
      sessionId: 'session-a',
      action: 'next'
    })
  )
  assert.equal((await until((m) => m.requestId === 'unsupported-next')).ok, false)
  current = {
    ...current,
    title: 'B',
    source: 'Spotify',
    sessionId: 'session-b',
    canNext: true,
    revision: current.revision + 1
  }
  onMedia(current)
  const changedSession = await until((m) => m.type === 'media_state')
  assert.equal(changedSession.sessionId, 'session-b')
  assert.equal(
    changedSession.thumbnail,
    image,
    'a new session receives a complete artwork snapshot'
  )
  socket.send(
    JSON.stringify({
      type: 'media_control',
      requestId: 'stale-a',
      sessionId: 'session-a',
      action: 'play'
    })
  )
  assert.equal((await until((m) => m.requestId === 'stale-a')).ok, false)
  assert.deepEqual(writes.at(-1), { sessionId: 'session-a', action: 'play' })
  socket.send(
    JSON.stringify({
      type: 'media_control',
      requestId: 'play-b',
      sessionId: 'session-b',
      action: 'play'
    })
  )
  assert.equal(
    (await until((m) => m.type === 'media_state' && m.playback === 'playing')).sessionId,
    'session-b'
  )
  assert.equal((await until((m) => m.requestId === 'play-b')).ok, true)
  current = {
    ...current,
    hasSession: false,
    sessionId: null,
    canPlay: false,
    canPause: false,
    canPrevious: false,
    canNext: false,
    revision: current.revision + 1
  }
  onMedia(current)
  assert.equal((await until((m) => m.type === 'media_state')).hasSession, false)
})

test('overview shortcut requests preserve IDs, reject untrusted IDs and prevent concurrent duplicate actions', async (t) => {
  const calls = []
  let complete
  await start(t, undefined, undefined, undefined, undefined, {
    run: async (id) => {
      calls.push(id)
      if (id === 'tab_next')
        await new Promise((resolve) => {
          complete = resolve
        })
      else throw new Error('Windows từ chối gửi phím')
    }
  })
  const { socket, receive } = await connect(t)
  const send = (actionId, requestId) =>
    socket.send(
      JSON.stringify({
        type: 'windows_shortcut',
        actionId,
        requestId,
        key: 'Delete',
        modifiers: ['Ctrl', 'Alt'],
        program: 'cmd.exe'
      })
    )
  for (const id of ['__proto__', 'missing', 42, null]) {
    send(id, 'invalid')
    assert.equal((await receive()).ok, false)
  }
  assert.deepEqual(calls, [])
  send('tab_next', 'first')
  await waitFor(() => calls.length === 1)
  send('tab_next', 'duplicate')
  assert.equal((await receive()).requestId, 'duplicate')
  assert.equal(calls.length, 1)
  complete()
  assert.deepEqual(await receive(), { type: 'result', requestId: 'first', ok: true })
  send('show_desktop', 'failure')
  assert.deepEqual(await receive(), {
    type: 'result',
    requestId: 'failure',
    ok: false,
    error: 'Windows từ chối gửi phím'
  })
  send('tab_next', 'retry')
  await waitFor(() => calls.length === 3)
  complete()
  assert.deepEqual(await receive(), { type: 'result', requestId: 'retry', ok: true })
})

test('music snapshots and ID commands stay independent from existing buttons on connect, save and reconnect', async (t) => {
  let changed
  let items = [
    {
      id: 'music-one',
      label: 'Bài hát',
      icon: 'music',
      order: 0,
      actionType: 'link',
      source: 'Spotify'
    }
  ]
  const runs = []
  const actions = {
    layout: () => [{ id: 'old-link', label: 'YouTube cũ', icon: 'browser', order: 0 }],
    subscribe: () => () => {},
    run: async (id) => {
      runs.push(['buttons', id])
    }
  }
  const music = {
    layout: () => items,
    subscribe: (listener) => {
      changed = listener
      return () => {
        changed = undefined
      }
    },
    run: async (id) => {
      if (!items.some((item) => item.id === id)) throw new Error('Nhạc đã bị xóa.')
      runs.push(['music', id])
    }
  }
  await start(t, undefined, undefined, actions, undefined, undefined, music)
  const { socket, receive } = await connect(t)
  assert.equal((await receive()).type, 'button_layout')
  assert.deepEqual(await receive(), { type: 'music_layout', items })
  socket.send(
    JSON.stringify({
      type: 'open_music',
      requestId: 'm1',
      musicId: 'music-one',
      url: 'https://ignored.example/'
    })
  )
  assert.deepEqual(await receive(), { type: 'result', requestId: 'm1', ok: true })
  socket.send(JSON.stringify({ type: 'run_action', requestId: 'b1', buttonId: 'old-link' }))
  assert.equal((await receive()).ok, true)
  assert.deepEqual(runs, [
    ['music', 'music-one'],
    ['buttons', 'old-link']
  ])
  socket.send(JSON.stringify({ type: 'open_music', requestId: 'bad', musicId: 'old-link' }))
  assert.equal((await receive()).ok, false)
  items = []
  changed()
  assert.deepEqual(await receive(), { type: 'music_layout', items: [] })
  const next = await connect(t)
  assert.equal((await next.receive()).type, 'button_layout')
  assert.deepEqual(await next.receive(), { type: 'music_layout', items: [] })
})

test('spectrum captures only for explicit overview subscribers and stops after the last one leaves', async (t) => {
  let publish
  const watches = []
  const spectrum = {
    watch: (enabled) => watches.push(enabled),
    subscribe: (listener) => {
      publish = listener
      return () => {
        publish = undefined
      }
    },
    close: async () => {}
  }
  await start(t, undefined, undefined, undefined, undefined, undefined, undefined, spectrum)
  const first = await connect(t)
  assert.deepEqual(watches, [])
  first.socket.send(JSON.stringify({ type: 'watch_spectrum', requestId: 'invalid', enabled: 1 }))
  assert.equal((await first.receive()).ok, false)
  first.socket.send(JSON.stringify({ type: 'watch_spectrum', requestId: 'on', enabled: true }))
  assert.deepEqual(await first.receive(), { type: 'spectrum_state', bands: Array(20).fill(0) })
  assert.equal((await first.receive()).ok, true)
  assert.equal(watches.at(-1), true)
  const second = await connect(t)
  const unwanted = []
  second.socket.on('message', (raw) => unwanted.push(JSON.parse(raw.toString())))
  publish(Array(20).fill(0.4))
  assert.deepEqual(await first.receive(), { type: 'spectrum_state', bands: Array(20).fill(0.4) })
  await delay(30)
  assert.equal(unwanted.length, 0)
  first.socket.send(JSON.stringify({ type: 'watch_spectrum', requestId: 'off', enabled: false }))
  assert.equal((await first.receive()).type, 'spectrum_state')
  assert.equal((await first.receive()).ok, true)
  assert.equal(watches.at(-1), false)
  second.socket.send(
    JSON.stringify({ type: 'watch_spectrum', requestId: 'second-on', enabled: true })
  )
  assert.equal((await second.receive()).type, 'spectrum_state')
  assert.equal((await second.receive()).ok, true)
  assert.equal(watches.at(-1), true)
  second.socket.terminate()
  await waitFor(() => watches.at(-1) === false)
})

test('microphone snapshots, toggles, errors and reconnect stay separate from speakers; camera never sends keys', async (t) => {
  const mic = new FakeVolume()
  const speakers = new FakeVolume()
  let shortcuts = 0
  const { server } = await start(
    t,
    undefined,
    speakers,
    undefined,
    undefined,
    {
      run: async () => {
        shortcuts++
      }
    },
    undefined,
    undefined,
    mic
  )
  const { socket, receive } = await connect(t, { receiveDevices: true })
  const measured = await receiveUntil(
    receive,
    (m) => m.type === 'device_state' && m.microphone.available
  )
  assert.equal(measured.microphone.muted, false)
  assert.equal(measured.camera.available, false)
  assert.equal(measured.camera.active, null)
  socket.send(
    JSON.stringify({ type: 'device_control', requestId: 'mic-1', actionId: 'toggle_microphone' })
  )
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'mic-1')).ok, true)
  assert.equal(mic.current.muted, true)
  assert.deepEqual(speakers.writes, [])
  socket.send(
    JSON.stringify({ type: 'device_control', requestId: 'camera', actionId: 'toggle_camera' })
  )
  const camera = await receiveUntil(receive, (m) => m.requestId === 'camera')
  assert.equal(camera.ok, false)
  assert.equal(camera.error, 'Lệnh thiết bị không hợp lệ')
  assert.equal(shortcuts, 0)
  socket.send(JSON.stringify({ type: 'device_control', requestId: 'bad', actionId: 'arbitrary' }))
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'bad')).ok, false)
  mic.failure = 'Không có mic mặc định khả dụng trên Windows.'
  socket.send(
    JSON.stringify({ type: 'device_control', requestId: 'missing', actionId: 'toggle_microphone' })
  )
  const missing = await receiveUntil(
    receive,
    (m) => m.type === 'device_state' && m.microphone.reason === mic.failure
  )
  assert.equal(missing.microphone.available, false)
  assert.equal(missing.microphone.muted, null)
  assert.equal((await receiveUntil(receive, (m) => m.requestId === 'missing')).ok, false)
  mic.failure = undefined
  mic.emit({ muted: false })
  assert.equal(
    (await receiveUntil(receive, (m) => m.type === 'device_state' && m.microphone.available))
      .microphone.muted,
    false
  )
  socket.close()
  await once(socket, 'close')
  await waitFor(() => mic.watching.at(-1) === false)
  const second = await connect(t, { receiveDevices: true })
  assert.equal(
    (await receiveUntil(second.receive, (m) => m.type === 'device_state' && m.microphone.available))
      .microphone.muted,
    false
  )
  await server.close()
  assert.equal(mic.watching.at(-1), false)
  assert.equal(mic.listeners.size, 0)
})
