import assert from 'node:assert/strict'
import { once } from 'node:events'
import { spawn } from 'node:child_process'
import { mkdtemp, mkdir, writeFile, readFile, readdir, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { ButtonStore, parseConfig, validateDraft } from '../src/main/button-store.ts'
import { createActionController } from '../src/main/action-runner.ts'

const shortcut = (label = 'Tìm') => ({
  label,
  icon: 'keyboard',
  action: { type: 'shortcut', key: 'F', modifiers: ['Ctrl'] }
})
async function fixture(t) {
  const directory = await mkdtemp(join(tmpdir(), 'usb-deck-buttons-'))
  t.after(() => rm(directory, { recursive: true, force: true }))
  const path = join(directory, 'buttons.json')
  const store = new ButtonStore(path)
  await store.load()
  return { directory, path, store }
}

test('committed CRUD keeps stable IDs, order, empty layout and data after reopening', async (t) => {
  const { path, store } = await fixture(t)
  assert.deepEqual(store.layout(), [])
  let changes = 0
  store.subscribe(() => changes++)
  const first = (await store.add(shortcut())).buttons[0]
  const second = (await store.add(shortcut('Chọn tất cả'))).buttons[1]
  await store.update(first.id, shortcut('Tìm trong tài liệu'))
  await store.move(second.id, 'up')
  assert.deepEqual(
    store.layout().map((b) => [b.id, b.order]),
    [
      [second.id, 0],
      [first.id, 1]
    ]
  )
  const reopened = new ButtonStore(path)
  await reopened.load()
  assert.deepEqual(reopened.snapshot().buttons, store.snapshot().buttons)
  assert.equal(reopened.find(first.id).label, 'Tìm trong tài liệu')
  await store.remove(second.id)
  await store.remove(first.id)
  assert.deepEqual(store.layout(), [])
  assert.deepEqual(JSON.parse(await readFile(path, 'utf8')).buttons, [])
  assert.equal(changes, 6)
})

test('corrupt config is preserved and writes are blocked with a visible error', async (t) => {
  const { path } = await fixture(t)
  const original = '{broken json\n'
  await writeFile(path, original)
  const store = new ButtonStore(path)
  await store.load()
  assert.match(store.snapshot().error, /giữ nguyên/)
  await assert.rejects(store.add(shortcut()), /cấu hình/)
  assert.equal(await readFile(path, 'utf8'), original)
})

test('validates persisted order, duplicates, executable paths and shortcut whitelist', () => {
  for (const draft of [
    shortcut(' '),
    { ...shortcut(), icon: 'unknown' },
    { ...shortcut(), action: { type: 'application', path: 'cmd.exe' } },
    { ...shortcut(), action: { type: 'application', path: 'C:\\test.cmd' } },
    { ...shortcut(), action: { type: 'shortcut', key: 'F', modifiers: ['Meta'] } },
    { ...shortcut(), action: { type: 'shortcut', key: 'Delete', modifiers: ['Ctrl', 'Alt'] } }
  ])
    assert.throws(() => validateDraft(draft))
  assert.throws(() => parseConfig({ version: 1, buttons: [{ ...shortcut(), id: 'a', order: 1 }] }))
  assert.throws(() =>
    parseConfig({ version: 1, buttons: [0, 1].map((order) => ({ ...shortcut(), id: 'a', order })) })
  )
})

test(
  'failed Windows replacement keeps old bytes, active layout and listeners unchanged',
  { skip: process.platform !== 'win32' },
  async (t) => {
    const { path, directory, store } = await fixture(t)
    const first = (await store.add(shortcut())).buttons[0]
    const before = await readFile(path, 'utf8')
    let changes = 0
    store.subscribe(() => changes++)
    const command = `$f=[System.IO.File]::Open('${path.replaceAll("'", "''")}',[System.IO.FileMode]::Open,[System.IO.FileAccess]::Read,[System.IO.FileShare]::Read); [Console]::WriteLine('READY'); [Console]::In.ReadLine() | Out-Null; $f.Dispose()`
    const lock = spawn(
      'powershell.exe',
      ['-NoProfile', '-EncodedCommand', Buffer.from(command, 'utf16le').toString('base64')],
      { windowsHide: true }
    )
    t.after(() => lock.kill())
    await once(lock.stdout, 'data')
    await assert.rejects(store.update(first.id, shortcut('Không được lưu')), /Không lưu/)
    assert.equal(await readFile(path, 'utf8'), before)
    assert.equal(store.find(first.id).label, 'Tìm')
    assert.equal(changes, 0)
    assert.deepEqual(await readdir(directory), ['buttons.json'])
    const exited = once(lock, 'exit')
    lock.stdin.end('\n')
    await exited
    await store.update(first.id, shortcut('Đã lưu lại'))
    assert.equal(changes, 1)
  }
)

test('actions resolve only saved targets and reject removed buttons or moved files', async (t) => {
  const { directory, store } = await fixture(t)
  const exe = join(directory, 'example.exe')
  const folder = join(directory, 'folder')
  await writeFile(exe, '')
  await mkdir(folder)
  await store.add({ label: 'Ứng dụng', icon: 'app', action: { type: 'application', path: exe } })
  await store.add({ label: 'Thư mục', icon: 'folder', action: { type: 'folder', path: folder } })
  await store.add(shortcut())
  const writes = []
  const actions = createActionController(
    store,
    async (path) => {
      writes.push(['folder', path])
      return ''
    },
    async (key, modifiers) => {
      writes.push(['key', key, modifiers])
    },
    async (path) => {
      writes.push(['app', path])
    }
  )
  const [app, dir, key] = store.layout()
  await actions.run(app.id)
  await actions.run(dir.id)
  await actions.run(key.id)
  assert.deepEqual(writes, [
    ['app', exe],
    ['folder', folder],
    ['key', 'F', ['Ctrl']]
  ])
  assert.ok(actions.layout().every((button) => !('action' in button) && !('path' in button)))
  await rm(exe)
  await assert.rejects(actions.run(app.id), /Không tìm thấy/)
  await store.remove(key.id)
  await assert.rejects(actions.run(key.id), /đã bị xóa/)
  const badFolder = createActionController(
    store,
    async () => 'OS failure',
    async () => {}
  )
  await assert.rejects(badFolder.run(dir.id), /Không mở được thư mục/)
})
