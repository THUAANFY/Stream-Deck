import assert from 'node:assert/strict'
import { mkdtemp, writeFile, readFile, rename, readdir, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { IconStore } from '../src/main/icon-store.ts'
import { ButtonStore, validateDraft } from '../src/main/button-store.ts'
import { createActionController } from '../src/main/action-runner.ts'
import { MAX_ICON_BYTES, MAX_LAYOUT_BYTES } from '../src/shared/buttons.ts'
import { createThumbnail } from '../src/main/native-images.ts'
import sharp from 'sharp'

test('real PNG/JPEG/WebP decoding validates pixels and bounds before synchronization', async () => {
  for (const format of ['png', 'jpeg', 'webp']) {
    const input = await sharp({
      create: { width: 256, height: 128, channels: 4, background: '#c8141e' }
    })
      .toFormat(format)
      .toBuffer()
    const thumbnail = await createThumbnail(input)
    const output = await sharp(thumbnail).metadata()
    assert.equal(output.format, 'png')
    assert.equal(output.width, 96)
    assert.equal(output.height, 48)
    assert.ok(thumbnail.length <= MAX_ICON_BYTES)
  }
  await assert.rejects(createThumbnail(Buffer.from('not an image')), /Ảnh không hợp lệ/)
  const huge = await sharp({ create: { width: 4097, height: 1, channels: 3, background: 'red' } })
    .png()
    .toBuffer()
  await assert.rejects(createThumbnail(huge), /Ảnh không hợp lệ/)
})

const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j3ioAAAAASUVORK5CYII=',
  'base64'
)
const link = {
  label: 'YouTube',
  icon: 'browser',
  action: { type: 'link', url: 'https://www.youtube.com/' }
}
async function fixture(t) {
  const directory = await mkdtemp(join(tmpdir(), 'usb-deck-images-'))
  t.after(() => rm(directory, { recursive: true, force: true }))
  const icons = new IconStore(join(directory, 'icons'), () => png)
  const path = join(directory, 'buttons.json')
  const store = new ButtonStore(path, icons)
  await store.load()
  return { directory, icons, path, store }
}

test('only explicit http/https URLs are accepted; legacy actions load without rewriting', async (t) => {
  for (const url of [
    'javascript:alert(1)',
    'file:///C:/Windows',
    'https:youtube.com',
    'http://',
    'https://a:bad/',
    'https://you tube.com/',
    'https://example.com/\nfile'
  ]) {
    assert.throws(() => validateDraft({ ...link, action: { type: 'link', url } }))
  }
  assert.equal(
    validateDraft({ ...link, action: { type: 'link', url: 'HTTP://example.com' } }).action.url,
    'http://example.com/'
  )
  const { path, icons } = await fixture(t)
  const legacy = {
    version: 1,
    buttons: [
      {
        id: 'keep-id',
        order: 0,
        label: 'Youtube',
        icon: 'browser',
        action: { type: 'shortcut', key: 'Y', modifiers: ['Ctrl'] }
      }
    ]
  }
  const bytes = JSON.stringify(legacy, null, 4)
  await writeFile(path, bytes)
  const store = new ButtonStore(path, icons)
  await store.load()
  assert.deepEqual(store.snapshot().buttons, legacy.buttons)
  assert.equal(await readFile(path, 'utf8'), bytes)
  await store.update('keep-id', { ...legacy.buttons[0], label: 'Tên mới' })
  assert.deepEqual(store.find('keep-id').action, legacy.buttons[0].action)
})

test('saved icons survive source move/restart; replacing/removing images keeps the button ID', async (t) => {
  const { directory, icons, path, store } = await fixture(t)
  const source = join(directory, 'source.png')
  await writeFile(source, png)
  const image = await icons.importImage(source)
  const button = (await store.add({ ...link, imageRef: image.ref })).buttons[0]
  await rename(source, join(directory, 'moved.png'))
  const reopened = new ButtonStore(path, new IconStore(join(directory, 'icons'), () => png))
  await reopened.load()
  assert.equal(reopened.layout()[0].imageData, image.preview)
  assert.deepEqual(await readFile(join(directory, 'icons', image.ref + '.original.png')), png)
  assert.equal(JSON.parse(await readFile(path, 'utf8')).buttons[0].imageRef, image.ref)
  const different = join(directory, 'second.png')
  await writeFile(different, Buffer.concat([png, Buffer.from('different source')]))
  const second = await icons.importImage(different)
  await store.update(button.id, { ...link, imageRef: second.ref })
  assert.equal(store.find(button.id).imageRef, second.ref)
  await store.update(button.id, link)
  assert.equal(store.find(button.id).imageRef, undefined)
  assert.equal(store.layout()[0].imageData, undefined)
  assert.ok((await readdir(join(directory, 'icons'))).length >= 4)
})

test('invalid image references do not commit; missing saved images fall back without losing actions', async (t) => {
  const { directory, icons, path, store } = await fixture(t)
  const source = join(directory, 'source.png')
  await writeFile(source, png)
  const image = await icons.importImage(source)
  const button = (await store.add({ ...link, imageRef: image.ref })).buttons[0]
  const before = await readFile(path, 'utf8')
  await assert.rejects(
    store.update(button.id, { ...link, imageRef: 'a'.repeat(64) }),
    /chọn lại ảnh/
  )
  await assert.rejects(store.update(button.id, { ...link, imageRef: '../escape' }), /Tham chiếu/)
  assert.equal(await readFile(path, 'utf8'), before)
  await rm(join(directory, 'icons', image.ref + '.png'))
  const reopened = new ButtonStore(path, new IconStore(join(directory, 'icons'), () => png))
  await reopened.load()
  assert.match(reopened.snapshot().imageWarning, /mặc định/)
  assert.equal(reopened.find(button.id).imageRef, image.ref)
  assert.equal(reopened.layout()[0].imageData, undefined)
  await reopened.remove(button.id)
})

test('image import rejects unsupported/oversized files and thumbnail data', async (t) => {
  const { directory, icons } = await fixture(t)
  const svg = join(directory, 'invalid.svg')
  await writeFile(svg, '<svg/>')
  await assert.rejects(icons.importImage(svg), /PNG/)
  const huge = join(directory, 'huge.jpg')
  await writeFile(huge, Buffer.alloc(8 * 1024 * 1024 + 1))
  await assert.rejects(icons.importImage(huge), /8 MB/)
  const source = join(directory, 'source.webp')
  await writeFile(source, png)
  const bad = new IconStore(join(directory, 'bad'), () => Buffer.alloc(MAX_ICON_BYTES + 1))
  await assert.rejects(bad.importImage(source), /đủ nhỏ/)
})

test('links, Explorer, exe and lnk use saved Windows data, not phone fields', async (t) => {
  const { directory, store } = await fixture(t)
  const exe = join(directory, 'Editor.exe'),
    lnk = join(directory, 'Editor.lnk')
  await writeFile(exe, 'fixture')
  await writeFile(lnk, 'fixture')
  await store.add(link)
  await store.add({ label: 'File Explorer', icon: 'folder', action: { type: 'explorer' } })
  for (const path of [exe, lnk])
    await store.add({
      label: path.endsWith('.lnk') ? 'Shortcut' : 'Editor',
      icon: 'app',
      action: { type: 'application', path }
    })
  const calls = []
  const actions = createActionController(
    store,
    async () => '',
    async () => {},
    async (path) => {
      calls.push(['spawn', path])
    },
    {
      openUrl: async (url) => {
        calls.push(['url', url])
      },
      openShortcut: async (path) => {
        calls.push(['lnk', path])
      }
    }
  )
  for (const button of store.layout()) await actions.run(button.id)
  assert.deepEqual(calls, [
    ['url', link.action.url],
    ['spawn', 'explorer.exe'],
    ['spawn', exe],
    ['lnk', lnk]
  ])
  const publicData = JSON.stringify(store.layout())
  assert.ok(
    !publicData.includes(link.action.url) &&
      !publicData.includes(directory) &&
      !publicData.includes('modifiers')
  )
  await rm(lnk)
  await assert.rejects(actions.run(store.layout()[3].id), /chọn lại|Chọn lại/)
})

test('64 worst-size icon layouts fit the explicit transport bound', async (t) => {
  const { path } = await fixture(t)
  const image = 'data:image/png;base64,' + Buffer.alloc(MAX_ICON_BYTES).toString('base64')
  const store = new ButtonStore(path, { read: async () => image })
  await store.load()
  for (let i = 0; i < 64; i++)
    await store.add({ ...link, label: 'Tên nút tiếng Việt '.repeat(3), imageRef: 'a'.repeat(64) })
  const serialized = JSON.stringify({ type: 'button_layout', buttons: store.layout() })
  assert.ok(Buffer.byteLength(serialized) > 32768)
  assert.ok(Buffer.byteLength(serialized) <= MAX_LAYOUT_BYTES)
})
