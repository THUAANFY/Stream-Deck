import assert from 'node:assert/strict'
import { mkdir, mkdtemp, readFile, rename, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import test from 'node:test'
import { expect, _electron as electron } from '@playwright/test'

const root = fileURLToPath(new URL('../../', import.meta.url))
test(
  'music library uses separate IPC, persists icons, paginates and keeps drafts in compact overlays',
  { timeout: 120000 },
  async (t) => {
    const directory = await mkdtemp(join(tmpdir(), 'usbdeck-music-ui-'))
    const profile = join(directory, 'profile')
    await mkdir(profile)
    const legacy = {
      version: 1,
      buttons: Array.from({ length: 24 }, (_, order) => ({
        id: `old-${order}`,
        order,
        label: `Cũ ${order}`,
        icon: order === 0 ? 'browser' : 'app',
        action:
          order === 0
            ? { type: 'link', url: 'https://www.youtube.com/watch?v=old&si=keep' }
            : { type: 'explorer' }
      }))
    }
    const legacyBytes = JSON.stringify(legacy)
    await writeFile(join(profile, 'buttons.json'), legacyBytes)
    const firstImage = join(directory, 'first.png')
    await writeFile(firstImage, await readFile(join(root, 'build/icon.png')))
    const secondImage = join(
      root,
      'node_modules/app-builder-lib/templates/icons/electron-linux/48x48.png'
    )
    const harness = join(directory, 'launch.cjs')
    await writeFile(
      harness,
      `const {app}=require('electron'); app.setPath('userData',${JSON.stringify(profile)}); app.setAppPath(${JSON.stringify(root)}); require(${JSON.stringify(join(root, 'out/main/index.js'))});`
    )
    let application, page
    const launch = async () => {
      const env = { ...process.env }
      delete env.ELECTRON_RUN_AS_NODE
      application = await electron.launch({ args: [harness], env, timeout: 20000 })
      page = await application.firstWindow()
      page.setDefaultTimeout(6000)
      await page.waitForLoadState('domcontentloaded')
      await expect(page.locator('.slot-count')).toHaveText('24/24')
    }
    const snapshot = () => page.evaluate(() => window.api.music.getSnapshot())
    const fits = async () => {
      await page.evaluate(() => document.fonts.ready)
      await expect
        .poll(() =>
          page.evaluate(() => {
            const problems = []
            for (const e of [
              document.documentElement,
              document.body,
              ...document.querySelectorAll(
                '.app-shell,.button-manager,.dashboard-workspace,.music-library,.music-list,.editor-panel,.button-editor,.editor-fields'
              )
            ]) {
              if (!e.getClientRects().length) continue
              if (e.scrollHeight > e.clientHeight + 1 || e.scrollWidth > e.clientWidth + 1)
                problems.push(
                  `${e.className || e.tagName}: overflow ${e.scrollWidth}x${e.scrollHeight} / ${e.clientWidth}x${e.clientHeight}`
                )
            }
            for (const e of document.querySelectorAll(
              'button,input,.music-item,.editor-feedback'
            )) {
              if (!e.getClientRects().length || e.closest('[inert]')) continue
              const r = e.getBoundingClientRect()
              if (
                r.left < -1 ||
                r.top < -1 ||
                r.right > innerWidth + 1 ||
                r.bottom > innerHeight + 1
              )
                problems.push(`${e.className || e.tagName}: outside viewport`)
            }
            return problems
          })
        )
        .toEqual([])
    }
    const create = async (label, url, image) => {
      await application.evaluate(({ dialog }, path) => {
        dialog.showOpenDialog = async () => ({ canceled: false, filePaths: [path] })
      }, image)
      await page.getByRole('button', { name: 'Thêm nhạc', exact: true }).click()
      await page.getByLabel('Tên nút', { exact: true }).fill(label)
      await page.getByLabel('URL', { exact: true }).fill(url)
      await page.getByRole('button', { name: 'Chọn ảnh', exact: true }).click()
      await expect(page.getByRole('button', { name: 'Đổi ảnh', exact: true })).toBeVisible()
      await page.getByRole('button', { name: 'Lưu', exact: true }).click()
      await expect(
        page.getByRole('button', { name: `Sửa nhạc ${label}`, exact: true })
      ).toBeVisible()
    }
    try {
      await launch()
      await page.getByRole('tab', { name: 'Nhạc', exact: true }).click()
      assert.deepEqual((await snapshot()).buttons, [])
      await expect(page.getByText('Thêm liên kết nhạc đầu tiên', { exact: true })).toBeVisible()
      const songUrl = 'https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=share'
      await create('Bài hát', songUrl, firstImage)
      await create(
        'Playlist',
        'https://music.youtube.com/playlist?list=PLtest&si=keep',
        secondImage
      )
      let saved = await snapshot()
      assert.notEqual(saved.buttons[0].imageRef, saved.buttons[1].imageRef)
      const songId = saved.buttons[0].id
      const listId = saved.buttons[1].id
      await rename(firstImage, firstImage + '.moved')
      await page.getByRole('button', { name: 'Sửa nhạc Playlist', exact: true }).click()
      await page.getByRole('button', { name: 'Đưa nút lên', exact: true }).click()
      await expect.poll(async () => (await snapshot()).buttons[0].id).toBe(listId)
      await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('Playlist đã sửa')
      await page.getByRole('button', { name: 'Lưu', exact: true }).click()
      await page.getByRole('tab', { name: 'Điều khiển nhanh', exact: true }).click()
      await expect(page.locator('.slot-count')).toHaveText('24/24')
      assert.equal(await readFile(join(profile, 'buttons.json'), 'utf8'), legacyBytes)
      await application.close()
      await launch()
      await page.getByRole('tab', { name: 'Nhạc', exact: true }).click()
      saved = await snapshot()
      assert.deepEqual(
        saved.buttons.map((b) => b.id),
        [listId, songId]
      )
      assert.equal(saved.buttons[1].action.url, songUrl)
      assert.equal(Object.keys(saved.images).length, 2)
      for (let index = 0; index < 25; index++) {
        const result = await page.evaluate(
          (index) =>
            window.api.music.add({
              label: `Nhạc bổ sung ${index}`,
              icon: 'music',
              action: { type: 'link', url: `https://example.com/music/${index}?si=keep` }
            }),
          index
        )
        assert.equal(result.ok, true)
      }
      for (const [width, height] of [
        [1366, 768],
        [1920, 1080],
        [1100, 480],
        [640, 480],
        [480, 440]
      ]) {
        await application
          .browserWindow(page)
          .then((window) =>
            window.evaluate((w, size) => w.setContentSize(...size), [width, height])
          )
        await expect
          .poll(async () => Math.abs((await page.evaluate(() => innerWidth)) - width))
          .toBeLessThanOrEqual(3)
        await fits()
        await page.getByRole('button', { name: 'Nhạc nhóm sau', exact: true }).click()
        await page.getByRole('button', { name: 'Nhạc nhóm trước', exact: true }).click()
        await page.getByRole('button', { name: 'Sửa nhạc Playlist đã sửa', exact: true }).click()
        await page
          .getByRole('textbox', { name: 'Tên nút', exact: true })
          .fill('Bản nháp còn nguyên')
        await fits()
        await page.getByRole('button', { name: 'Hủy', exact: true }).click()
      }
      await page.getByRole('button', { name: 'Sửa nhạc Playlist đã sửa', exact: true }).click()
      await page
        .getByRole('textbox', { name: 'Tên nút', exact: true })
        .fill('Nháp khi đổi kích thước')
      const window = await application.browserWindow(page)
      await window.evaluate((w) => w.setContentSize(1366, 768))
      await expect(page.getByLabel('Tên nút', { exact: true })).toHaveValue(
        'Nháp khi đổi kích thước'
      )
      await fits()
      await page.getByRole('button', { name: 'Xóa nhạc', exact: true }).click()
      await expect
        .poll(async () => (await snapshot()).buttons.some((b) => b.id === listId))
        .toBe(false)
      assert.equal(await readFile(join(profile, 'buttons.json'), 'utf8'), legacyBytes)
    } finally {
      await application?.close()
      await rm(directory, { recursive: true, force: true })
    }
  }
)
