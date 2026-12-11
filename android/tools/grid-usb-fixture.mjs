// Explicit overflowUsb instrumentation fixture. Uses an isolated build profile,
// imports the existing Windows configuration code, and never opens real actions.
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { mkdir, mkdtemp, readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { ButtonStore } from '../../desktop/src/main/button-store.ts'
import { MAX_BUTTONS, MAX_LAYOUT_BYTES } from '../../desktop/src/shared/buttons.ts'

const require = createRequire(import.meta.url)
const { WebSocketServer, WebSocket } = require('../../desktop/node_modules/ws')
const build = join(dirname(fileURLToPath(import.meta.url)), '../app/build')
await mkdir(build, { recursive: true })
const profile = await mkdtemp(join(build, 'grid-usb-fixture-'))
const icon = process.env.USB_DECK_TEST_ICON ? await readFile(process.env.USB_DECK_TEST_ICON) : null
const imageRef = icon ? createHash('sha256').update(icon).digest('hex') : undefined
const icons = icon ? { read: async () => 'data:image/png;base64,' + icon.toString('base64') } : undefined
const configPath = join(profile, 'buttons.json')
const store = new ButtonStore(configPath, icons)
await store.load()
assert.ok(MAX_BUTTONS >= 24)
for (let index = 0; index < 25; index++) {
  await store.add({ label: index === 0 ? 'YouTube' : `File ${index}`,
    icon: index === 0 ? 'browser' : 'folder',
    action: index === 0 ? { type: 'link', url: 'https://www.youtube.com/' } : { type: 'explorer' },
    ...(imageRef && index % 3 === 0 ? { imageRef } : {}) })
}
const layout = store.layout()
const reopened = new ButtonStore(configPath, icons)
await reopened.load()
assert.equal(layout.length, 25)
assert.deepEqual(reopened.layout(), layout)
assert.ok(Buffer.byteLength(JSON.stringify({ type: 'button_layout', buttons: layout })) <= MAX_LAYOUT_BYTES)
console.log('PASS Windows ButtonStore: created, saved, reloaded and published 25 buttons in isolated build profile')

const counts = [2, 8, 9, 18, 24, 25, 0]
const server = new WebSocketServer({ host: '127.0.0.1', port: 18765 })
const shutdown = () => { for (const socket of server.clients) socket.terminate(); server.close(); process.stdin.pause() }
server.on('listening', () => console.log('Fixture ready at 127.0.0.1:18765'))
server.on('connection', socket => {
  let phase = 0
  let advancing = false
  const publish = () => {
    if (socket.readyState !== WebSocket.OPEN) return
    socket.send(JSON.stringify({ type: 'button_layout', buttons: layout.slice(0, counts[phase]) }))
    console.log(`Published ${counts[phase]} buttons`)
    advancing = false
    if (counts[phase] === 0) setTimeout(shutdown, 4000)
  }
  socket.send(JSON.stringify({ type: 'hello' }))
  publish()
  socket.on('message', raw => {
    const message = JSON.parse(raw.toString())
    assert.equal(message.type, 'run_action')
    assert.equal(typeof message.requestId, 'string')
    const visible = layout.slice(0, Math.min(counts[phase], 24))
    assert.ok(visible.some(button => button.id === message.buttonId))
    socket.send(JSON.stringify({ type: 'result', requestId: message.requestId, ok: true }))
    console.log(`PASS run_action at count ${counts[phase]}: index ${layout.findIndex(button => button.id === message.buttonId)}`)
    if (!advancing && phase < counts.length - 1) {
      advancing = true
      setTimeout(() => { phase++; publish() }, 1000)
    }
  })
})
process.on('SIGINT', shutdown)
process.on('SIGTERM', shutdown)
process.stdin.on('data', data => { if (data.toString().trim() === 'stop') shutdown() })
process.stdin.resume()
setTimeout(shutdown, 180000).unref()
