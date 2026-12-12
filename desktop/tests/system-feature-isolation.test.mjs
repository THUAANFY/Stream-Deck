import assert from 'node:assert/strict'
import { EventEmitter } from 'node:events'
import { PassThrough, Writable } from 'node:stream'
import test from 'node:test'
import { SystemService } from '../src/main/system-service.ts'

class Helper extends EventEmitter {
  stdout = new PassThrough()
  stderr = new PassThrough()
  commands = []
  pid = 1
  exitCode = null
  stdin = new Writable({
    write: (chunk, encoding, done) => {
      const command = JSON.parse(chunk.toString())
      this.commands.push(command)
      if (command.type === 'shutdown') this.kill()
      done()
    }
  })
  reply(value) {
    this.stdout.write(JSON.stringify(value) + '\n')
  }
  kill() {
    this.exitCode = 1
    this.emit('exit', 1)
    this.emit('close', 1)
    return true
  }
}
const brightness = { supported: true, level: 70, monitor: 'Primary' }
const media = {
  hasSession: true,
  title: 'Title only',
  artist: '',
  source: '',
  playback: 'paused',
  sessionId: 'session',
  canPlay: true,
  canPause: false,
  canPrevious: false,
  canNext: false
}
function setup(t) {
  t.mock.timers.enable({ apis: ['setTimeout'] })
  const children = { brightness: [], media: [] },
    errors = [],
    states = []
  const service = new SystemService('fixture', (path, kind) => {
    const child = new Helper()
    children[kind].push(child)
    return child
  })
  service.subscribe(
    (s) => states.push(['brightness', s]),
    (s) => states.push(['media', s]),
    (error, kind) => errors.push([kind, error])
  )
  service.watch(true)
  t.after(async () => {
    await service.close()
    t.mock.timers.reset()
  })
  return { service, children, errors, states }
}
function reply(child, state) {
  child.reply({ id: child.commands.at(-1).id, ok: true, state })
}

test('late media command snapshots cannot roll back newer playback, metadata or session events', async (t) => {
  const { service, children, states } = setup(t)
  const child = children.media[0]
  child.reply({ type: 'media_state', state: { ...media, sequence: 1 } })
  const command = service.controlMedia('session', 'play')
  const updated = { ...media, title: 'New title', playback: 'playing', canPlay: false, canPause: true, sequence: 3 }
  child.reply({ type: 'media_state', state: updated })
  const current = states.at(-1)[1]
  reply(child, { ...media, sequence: 2 })
  assert.deepEqual(await command, current)
  assert.equal(states.at(-1)[1].title, 'New title')
  assert.equal(states.at(-1)[1].playback, 'playing')
  const read = service.getMedia()
  child.reply({ type: 'media_state', state: { ...updated, sessionId: 'other-session', title: 'Other app', sequence: 4 } })
  reply(child, updated)
  assert.equal((await read).sessionId, 'other-session')
  assert.equal(states.at(-1)[1].title, 'Other app')
})

test('media timeout restarts only media; brightness reads/writes remain live and old media packets are ignored', async (t) => {
  const { service, children, errors, states } = setup(t)
  const old = children.media[0]
  old.reply({ type: 'media_state', state: media })
  const rejected = assert.rejects(service.getMedia(), /media không phản hồi/)
  t.mock.timers.tick(7000)
  await rejected
  const read = service.getBrightness()
  reply(children.brightness[0], brightness)
  assert.equal((await read).level, 70)
  const write = service.setBrightness(55)
  reply(children.brightness[0], { ...brightness, level: 55 })
  assert.equal((await write).level, 55)
  assert.deepEqual(
    errors.map((e) => e[0]),
    ['media']
  )
  t.mock.timers.tick(1000)
  assert.equal(children.media.length, 2)
  assert.equal(children.brightness.length, 1)
  assert.deepEqual(children.media[1].commands, [{ type: 'watch', enabled: true }])
  children.media[1].reply({ type: 'media_state', state: { ...media, title: 'Recovered' } })
  const recovered = states.at(-1)[1]
  old.reply({ type: 'media_state', state: { ...media, title: 'Stale' } })
  old.emit('exit', 1)
  assert.equal(states.at(-1)[1].title, 'Recovered')
  assert.ok(recovered.revision > states[0][1].revision)
})

test('brightness failure cannot stop media or replay a media action; closing cancels recovery', async (t) => {
  const { service, children, errors } = setup(t)
  children.brightness[0].emit('exit', 1)
  const read = service.getMedia()
  reply(children.media[0], media)
  assert.equal((await read).title, 'Title only')
  assert.deepEqual(
    errors.map((e) => e[0]),
    ['brightness']
  )
  const rejected = assert.rejects(service.controlMedia('session', 'play'), /media đã dừng/)
  children.media[0].emit('exit', 1)
  await rejected
  t.mock.timers.tick(1000)
  assert.equal(
    children.media[1].commands.some((c) => c.type === 'media_control'),
    false
  )
  children.media[1].emit('exit', 1)
  await service.close()
  t.mock.timers.tick(20000)
  assert.equal(children.media.length, 2)
})

test('unsupported display and native brightness read errors are distinct and remain feature scoped', async (t) => {
  const { service, children, errors } = setup(t)
  const read = service.getBrightness()
  reply(children.brightness[0], {
    supported: false,
    level: null,
    monitor: 'External',
    reason: 'Màn hình này không hỗ trợ chỉnh độ sáng'
  })
  assert.equal((await read).level, null)
  children.brightness[0].reply({ type: 'brightness_error', error: 'WMI read failed' })
  assert.deepEqual(errors, [['brightness', 'WMI read failed']])
  const mediaRead = service.getMedia()
  reply(children.media[0], media)
  assert.equal((await mediaRead).hasSession, true)
})
