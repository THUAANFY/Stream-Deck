import assert from 'node:assert/strict'
import { mkdtemp, readFile, writeFile, rename, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import test from 'node:test'
import { ButtonStore } from '../src/main/button-store.ts'
import { MusicStore, validateMusicDraft } from '../src/main/music-store.ts'
import { IconStore } from '../src/main/icon-store.ts'
import { createThumbnail } from '../src/main/native-images.ts'
import { createActionController } from '../src/main/action-runner.ts'
import { musicSource } from '../src/shared/music.ts'

const draft = (label, url) => ({ label, icon: 'music', action: { type: 'link', url } })
test('music is a separate durable library; legacy shortcuts, URLs, IDs and positions never migrate', async (t) => {
  const directory = await mkdtemp(join(tmpdir(), 'usbdeck-music-'))
  t.after(() => rm(directory, { recursive: true, force: true }))
  const legacyPath = join(directory, 'buttons.json')
  const legacy = {
    version: 1,
    buttons: Array.from({ length: 24 }, (_, order) => ({
      ...draft(`Nút cũ ${order}`, 'https://www.youtube.com/watch?v=old&si=keep'),
      id: `old-${order}`,
      order
    }))
  }
  const legacyBytes = JSON.stringify(legacy)
  await writeFile(legacyPath, legacyBytes)
  const buttons = new ButtonStore(legacyPath)
  await buttons.load()
  const icons = new IconStore(join(directory, 'music-icons'), createThumbnail)
  const path = join(directory, 'music.json')
  const music = new MusicStore(path, icons)
  await music.load()
  assert.deepEqual(music.layout(), [])
  assert.equal(buttons.layout().length, 24)
  const source = join(directory, 'source.png')
  await writeFile(source, await readFile(new URL('../build/icon.png', import.meta.url)))
  const image = await icons.importImage(source)
  const trackUrl = 'https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=keep-me'
  const track = (await music.add({ ...draft('Bài hát', ` ${trackUrl} `), imageRef: image.ref }))
    .buttons[0]
  const playlist = (
    await music.add(draft('Playlist', 'https://music.youtube.com/playlist?list=PLsample&si=share'))
  ).buttons[1]
  assert.match(track.id, /^music-/)
  await rename(source, join(directory, 'moved-source.png'))
  await music.update(track.id, { ...track, label: 'Bài hát đã sửa' })
  await music.move(playlist.id, 'up')
  assert.deepEqual(
    music.layout().map((item) => item.id),
    [playlist.id, track.id]
  )
  assert.equal(music.find(track.id).action.url, trackUrl)
  assert.equal(music.layout()[0].source, 'YouTube Music')
  assert.equal(music.layout()[1].source, 'Spotify')
  assert.equal(music.layout()[1].imageData, image.preview)
  assert.ok(!JSON.stringify(music.layout()).includes(trackUrl))
  const reopened = new MusicStore(
    path,
    new IconStore(join(directory, 'music-icons'), createThumbnail)
  )
  await reopened.load()
  assert.deepEqual(reopened.snapshot().buttons, music.snapshot().buttons)
  assert.deepEqual(reopened.layout(), music.layout())
  const opened = []
  const actions = createActionController(
    reopened,
    async () => '',
    async () => {},
    undefined,
    { openUrl: async (url) => opened.push(url), openShortcut: async () => {} }
  )
  await actions.run(track.id)
  assert.deepEqual(opened, [trackUrl])
  await assert.rejects(actions.run('old-0'), /xóa|tồn tại/)
  await reopened.remove(playlist.id)
  await reopened.remove(track.id)
  assert.deepEqual(reopened.layout(), [])
  assert.equal(await readFile(legacyPath, 'utf8'), legacyBytes)
  assert.deepEqual(buttons.snapshot().buttons, legacy.buttons)
})

test('music accepts HTTP/HTTPS sharing links and rejects other actions and invalid URLs', () => {
  for (const url of [
    'https://open.spotify.com/album/a?si=x',
    'http://example.com/music?q=1#part',
    'https://youtu.be/abc?si=share'
  ]) {
    assert.equal(validateMusicDraft(draft('Nhạc', ` ${url} `)).action.url, url)
  }
  for (const action of [
    { type: 'explorer' },
    { type: 'shortcut', key: 'F', modifiers: [] },
    { type: 'link', url: 'spotify:track:abc' },
    { type: 'link', url: 'javascript:alert(1)' }
  ]) {
    assert.throws(() => validateMusicDraft({ label: 'Sai', icon: 'music', action }))
  }
  assert.equal(
    musicSource('https://open.spotify.com.evil.example/track/a'),
    'open.spotify.com.evil.example'
  )
  assert.equal(musicSource('https://example.com/?q=spotify.com'), 'example.com')
})

test('corrupt music configuration stays on disk and cannot replace or alter quick controls', async (t) => {
  const directory = await mkdtemp(join(tmpdir(), 'usbdeck-music-invalid-'))
  t.after(() => rm(directory, { recursive: true, force: true }))
  const path = join(directory, 'music.json')
  const corrupt = JSON.stringify({
    version: 1,
    buttons: [{ id: 'bad', label: 'bad', icon: 'app', order: 0, action: { type: 'explorer' } }]
  })
  await writeFile(path, corrupt)
  const store = new MusicStore(path, { read: async () => '' })
  await store.load()
  assert.ok(store.snapshot().error)
  assert.deepEqual(store.layout(), [])
  await assert.rejects(store.add(draft('Mới', 'https://example.com/')), /cấu hình/)
  assert.equal(await readFile(path, 'utf8'), corrupt)
})
