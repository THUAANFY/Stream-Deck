import assert from 'node:assert/strict'
import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { basename, dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import test from 'node:test'
import { expect } from '@playwright/test'
import { _electron as electron } from 'playwright'

const root = fileURLToPath(new URL('../../', import.meta.url))

// The real preload/IPC/store run against a disposable profile. Native dialogs return
// existing fixture files; no user configuration, screenshots or artwork are generated.
test(
  'dashboard: real IPC, editing, 24 slots, persistence and narrow windows',
  { timeout: 120000 },
  async (t) => {
    const directory = await mkdtemp(join(tmpdir(), 'usb-deck-dashboard-'))
    const profile = join(directory, 'profile')
    await mkdir(profile)
    const harness = join(directory, 'launch.cjs')
    await writeFile(
      harness,
      `const { app } = require('electron');
app.setPath('userData', ${JSON.stringify(profile)});
app.setAppPath(${JSON.stringify(root)});
require(${JSON.stringify(join(root, 'out/main/index.js'))});`
    )
    let application
    let page
    const launch = async (scale) => {
      application = await electron.launch({
        args: [harness, ...(scale ? [`--force-device-scale-factor=${scale}`] : [])],
        timeout: 20000
      })
      page = await application.firstWindow()
      page.setDefaultTimeout(6000)
      await page.waitForLoadState('domcontentloaded')
      await expect(page.locator('.slot-count')).toBeVisible()
      await page.evaluate(() => document.fonts.ready)
      await application.evaluate(
        ({ dialog }, files) => {
          dialog.showOpenDialog = async (_window, options) => ({
            canceled: false,
            filePaths: [options.title.includes('ảnh') ? files.icon : files.executable]
          })
        },
        {
          icon: join(root, 'build/icon.png'),
          executable: join(process.env.SystemRoot, 'System32/notepad.exe')
        }
      )
    }
    const snapshot = () => page.evaluate(() => window.api.buttons.getSnapshot())
    const assertFits = async () => {
      await page.evaluate(() => document.fonts.ready)
      const issues = await page.evaluate(() => {
        const issues = []
        for (const element of [
          document.documentElement,
          document.body,
          ...document.querySelectorAll(
            '.app-shell, .button-manager, .dashboard-workspace, .preview-panel, .grid-viewport, .editor-panel, .button-editor, .editor-fields'
          )
        ]) {
          if (!element.getClientRects().length) continue
          if (
            element.scrollWidth > element.clientWidth + 1 ||
            element.scrollHeight > element.clientHeight + 1
          ) {
            issues.push(
              `${element.className || element.tagName}: scroll ${element.scrollWidth}x${element.scrollHeight}, client ${element.clientWidth}x${element.clientHeight}`
            )
          }
          if (['hidden', 'clip', 'scroll', 'auto'].includes(getComputedStyle(element).overflowY))
            issues.push(`${element.className}: overflow workaround`)
        }
        for (const element of document.querySelectorAll(
          'button, input, select, .panel-heading, .deck-grid, .editor-feedback, .field-popover:popover-open'
        )) {
          if (!element.getClientRects().length || element.closest('[inert]')) continue
          const box = element.getBoundingClientRect()
          if (
            box.left < -1 ||
            box.top < -1 ||
            box.right > innerWidth + 1 ||
            box.bottom > innerHeight + 1
          ) {
            issues.push(
              `${element.className || element.tagName}: outside viewport ${innerWidth}x${innerHeight}: ${JSON.stringify(box.toJSON())}`
            )
          }
        }
        return issues
      })
      assert.deepEqual(issues, [])
    }
    try {
      await launch()
      await t.test('empty dashboard contains exactly 24 placeholders', async () => {
        await expect(page.locator('.empty-key')).toHaveCount(24)
        await expect(page.getByText('Chọn một nút để chỉnh sửa', { exact: true })).toBeVisible()
        await expect(page.locator('.slot-count')).toHaveText('0/24')
        const columns = await page
          .locator('.deck-grid')
          .evaluate((grid) => getComputedStyle(grid).gridTemplateColumns.split(' ').length)
        assert.equal(columns, 8)
      })
      await t.test(
        'custom action select and field states support mouse, keyboard and inline errors',
        async () => {
          await page.getByRole('button', { name: 'Thêm nút', exact: true }).click()
          const name = page.getByRole('textbox', { name: 'Tên nút', exact: true })
          const url = page.getByLabel('URL', { exact: true })
          const type = page.getByRole('combobox', { name: 'Loại hành động', exact: true })
          await expect(name).toHaveAttribute('aria-invalid', 'false')
          await expect(url).toHaveAttribute('aria-invalid', 'false')
          await expect(page.locator('.field-group [role="alert"]')).toHaveCount(0)
          const pristineUrl = await url.boundingBox()
          await type.click()
          await expect(page.getByRole('listbox')).toBeVisible()
          assert.deepEqual(await url.boundingBox(), pristineUrl)
          await expect(name).toHaveAttribute('aria-invalid', 'false')
          await type.press('Escape')
          const initial = await type.boundingBox()
          assert.equal(Math.round(initial.height), Math.round((await name.boundingBox()).height))
          await page.getByRole('button', { name: 'Lưu', exact: true }).click()
          await expect(name).toHaveAttribute('aria-invalid', 'true')
          await expect(url).toHaveAttribute('aria-invalid', 'true')
          assert.equal((await snapshot()).buttons.length, 0)
          await expect(name).toBeFocused()
          const errorFocus = await name.evaluate((element) => ({
            border: getComputedStyle(element).borderColor,
            outline: getComputedStyle(element).outlineStyle
          }))
          await expect(name).toHaveCSS('border-color', 'rgb(207, 140, 123)')
          assert.equal(errorFocus.outline, 'none')
          for (const field of [name, url]) {
            const input = await field.boundingBox()
            const message = await field.locator('..').locator('[role="alert"]').boundingBox()
            assert.ok(message.y >= input.y + input.height)
          }
          await name.fill('Thử select')
          await url.fill('https://example.com/')
          await name.hover()
          await name.focus()
          await expect(name).toHaveCSS('border-color', 'rgb(77, 232, 136)')
          await type.hover()
          await type.focus()
          await expect(type).toHaveCSS('border-color', 'rgb(77, 232, 136)')
          const before = await url.boundingBox()
          await type.press('Enter')
          const menu = page.getByRole('listbox', { name: 'Loại hành động', exact: true })
          await expect(menu).toBeVisible()
          await menu.evaluate((element) =>
            Promise.all(element.getAnimations().map((animation) => animation.finished))
          )
          const popup = await menu.boundingBox()
          const trigger = await type.boundingBox()
          assert.ok(Math.abs(popup.width - trigger.width) < 1)
          assert.ok(Math.abs(popup.y - trigger.y - trigger.height - 5) < 1)
          assert.deepEqual(await url.boundingBox(), before)
          await expect(
            page.getByRole('option', { name: 'Mở liên kết', exact: true })
          ).toHaveAttribute('aria-selected', 'true')
          await type.press('Enter') // Selecting the current option must preserve its URL.
          await expect(url).toHaveValue('https://example.com/')
          await expect(type).toBeFocused()
          await type.press('Space')
          await type.press('ArrowDown')
          await type.press('Enter')
          await expect(
            page.getByRole('button', { name: 'Chọn ứng dụng', exact: true })
          ).toBeVisible()
          await expect(type).toBeFocused()
          await type.press('Space')
          await type.press('ArrowUp')
          await type.press('Escape')
          await expect(type).toContainText('Mở phần mềm')
          await expect(type).toBeFocused()
          await expect(menu).toBeHidden()
          await type.click()
          await page.getByRole('option', { name: 'Mở liên kết', exact: true }).click()
          await url.fill('https://example.com/')
          await type.click()
          await url.click()
          await expect(menu).toBeHidden()
          await expect(url).toBeFocused()
          await page.emulateMedia({ reducedMotion: 'reduce' })
          await type.click()
          assert.equal(
            await menu.evaluate((element) => getComputedStyle(element).animationName),
            'none'
          )
          await type.press('Escape')
          await page.emulateMedia({ reducedMotion: 'no-preference' })
          await page.getByRole('button', { name: 'Hủy', exact: true }).click()
        }
      )
      await t.test('create link, validate URL and import an existing image', async () => {
        await page.getByRole('button', { name: 'Thêm nút · ô 12', exact: true }).click()
        await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('YouTube')
        await page.getByLabel('URL', { exact: true }).fill('file:///bad')
        await page.getByRole('button', { name: 'Lưu', exact: true }).click()
        await expect(page.getByLabel('URL', { exact: true })).toHaveAttribute(
          'aria-invalid',
          'true'
        )
        assert.equal((await snapshot()).buttons.length, 0)
        await page.getByLabel('URL', { exact: true }).fill('https://www.youtube.com/')
        await page.getByRole('button', { name: 'Chọn ảnh', exact: true }).click()
        await expect(page.locator('.editor-artwork img')).toBeVisible()
        await page.getByRole('button', { name: 'Lưu', exact: true }).click()
        await expect(page.getByRole('button', { name: 'Sửa YouTube', exact: true })).toBeVisible()
        await expect(page.locator('.empty-key')).toHaveCount(23)
        const saved = await snapshot()
        assert.equal(saved.buttons[0].action.url, 'https://www.youtube.com/')
        assert.ok(saved.buttons[0].imageRef)
        assert.ok(saved.images[saved.buttons[0].imageRef].startsWith('data:image/'))
      })
      await t.test('create software button using existing file selection API', async () => {
        await page.getByRole('button', { name: 'Thêm nút', exact: true }).click()
        await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('Notepad')
        await page.getByRole('combobox', { name: 'Loại hành động', exact: true }).click()
        await page.getByRole('option', { name: 'Mở phần mềm', exact: true }).click()
        await expect(page.getByLabel('URL', { exact: true })).toHaveCount(0)
        await page.getByRole('button', { name: 'Chọn ứng dụng', exact: true }).click()
        await expect(page.locator('.chosen-file')).toHaveText('notepad.exe')
        await page.getByRole('button', { name: 'Lưu', exact: true }).click()
        await expect(page.locator('.deck-key:not(.empty-key)')).toHaveCount(2)
        assert.equal((await snapshot()).buttons[1].action.type, 'application')
      })
      await t.test(
        'software select shares styling and preserves both action values with mouse and keyboard',
        async () => {
          const original = (await snapshot()).buttons[1]
          await page.getByRole('button', { name: 'Sửa Notepad', exact: true }).click()
          const software = page.getByRole('combobox', { name: 'Phần mềm', exact: true })
          const type = page.getByRole('combobox', { name: 'Loại hành động', exact: true })
          const menu = page.getByRole('listbox', { name: 'Phần mềm', exact: true })
          const style = (element) => ({
            height: element.getBoundingClientRect().height,
            font: getComputedStyle(element).fontFamily,
            radius: getComputedStyle(element).borderRadius,
            padding: getComputedStyle(element).padding
          })
          assert.deepEqual(await software.evaluate(style), await type.evaluate(style))
          const fields = await page.locator('.editor-fields').boundingBox()
          await software.click()
          await expect(menu).toBeVisible()
          assert.deepEqual(await page.locator('.editor-fields').boundingBox(), fields)
          await expect(
            page.getByRole('option', { name: 'Ứng dụng trên máy', exact: true })
          ).toHaveAttribute('aria-selected', 'true')
          await page.getByRole('option', { name: 'Ứng dụng trên máy', exact: true }).click()
          await expect(page.locator('.chosen-file')).toHaveText('notepad.exe')
          await software.click()
          await page.getByRole('option', { name: 'File Explorer', exact: true }).click()
          await expect(
            page.getByRole('button', { name: 'Chọn ứng dụng', exact: true })
          ).toHaveCount(0)
          await software.click()
          await page.getByRole('option', { name: 'Ứng dụng trên máy', exact: true }).click()
          await expect(page.locator('.chosen-file')).toHaveText('Chưa chọn ứng dụng')
          await page.getByRole('button', { name: 'Chọn ứng dụng', exact: true }).click()
          await expect(page.locator('.chosen-file')).toHaveText('notepad.exe')
          await software.focus()
          await software.press('Enter')
          await software.press('ArrowDown')
          await software.press('Escape')
          await expect(software).toContainText('Ứng dụng trên máy')
          await expect(software).toBeFocused()
          await expect(page.locator('.chosen-file')).toHaveText('notepad.exe')
          await software.press('Space')
          await software.press('ArrowDown')
          await software.press('Enter')
          await expect(software).toContainText('File Explorer')
          await expect(software).toBeFocused()
          await expect(menu).toBeHidden()
          await page.getByRole('button', { name: 'Lưu', exact: true }).click()
          await expect
            .poll(async () => (await snapshot()).buttons[1].action)
            .toEqual({ type: 'explorer' })
          assert.equal((await snapshot()).buttons[1].id, original.id)
          await page.getByRole('button', { name: 'Sửa Notepad', exact: true }).click()
          await software.focus()
          await software.press('Space')
          await software.press('ArrowUp')
          await software.press('Enter')
          await expect(
            page.getByRole('button', { name: 'Chọn ứng dụng', exact: true })
          ).toBeVisible()
          await page.getByRole('button', { name: 'Chọn ứng dụng', exact: true }).click()
          await page.getByRole('button', { name: 'Lưu', exact: true }).click()
          await expect
            .poll(async () => (await snapshot()).buttons[1].action)
            .toEqual(original.action)
        }
      )
      await t.test('rename, change/remove image, reorder and cancel edits', async () => {
        await page.getByRole('button', { name: 'Sửa YouTube', exact: true }).click()
        const id = (await snapshot()).buttons[0].id
        await page.getByRole('button', { name: 'Đổi ảnh', exact: true }).click()
        await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('Video của tôi')
        await page.getByRole('button', { name: 'Lưu', exact: true }).click()
        await page.getByRole('button', { name: 'Sửa Video của tôi', exact: true }).click()
        await page.getByRole('button', { name: 'Đưa nút xuống', exact: true }).click()
        await expect(page.locator('.deck-grid > li').nth(1)).toContainText('Video của tôi')
        assert.equal((await snapshot()).buttons[1].id, id)
        await page.getByRole('button', { name: 'Xóa ảnh', exact: true }).click()
        await expect(page.locator('.editor-artwork img')).toHaveCount(0)
        await page.getByRole('button', { name: 'Hủy', exact: true }).click()
        assert.ok((await snapshot()).buttons[1].imageRef)
      })
      await t.test('saved configuration and copied icon survive reopening Electron', async () => {
        const before = await snapshot()
        await application.close()
        await launch()
        assert.deepEqual((await snapshot()).buttons, before.buttons)
        await expect(page.locator('.deck-grid > li').nth(1).locator('img')).toBeVisible()
        assert.deepEqual(
          JSON.parse(await readFile(join(profile, 'buttons.json'), 'utf8')).buttons,
          before.buttons
        )
      })
      await t.test('24 real buttons remain 8 by 3, with accessible long names', async () => {
        await page.evaluate(async () => {
          for (let i = 2; i < 24; i++) {
            const result = await window.api.buttons.add({
              label:
                i === 23 ? 'Tên nút tiếng Việt rất dài để kiểm tra dấu ba chấm' : `Nút ${i + 1}`,
              icon: 'folder',
              action: { type: 'explorer' }
            })
            if (!result.ok) throw new Error(result.error)
          }
        })
        await expect(page.locator('.slot-count')).toHaveText('24/24')
        await expect(page.locator('.empty-key')).toHaveCount(0)
        const boxes = await page.locator('.deck-grid > li').evaluateAll((cells) =>
          cells.map((cell) => {
            const rect = cell.getBoundingClientRect()
            return { x: rect.x, y: rect.y, width: rect.width, height: rect.height }
          })
        )
        assert.equal(boxes.length, 24)
        assert.equal(new Set(boxes.map((box) => Math.round(box.y))).size, 3)
        assert.equal(new Set(boxes.map((box) => Math.round(box.x))).size, 8)
        assert.ok(boxes.every((box) => Math.abs(box.width - box.height) < 1))
        await expect(page.locator('.deck-grid > li').last().locator('button')).toHaveAttribute(
          'aria-label',
          /Tên nút tiếng Việt rất dài/
        )
      })
      await t.test(
        'USB state and overlay preserve configuration; save/cancel stay inside viewport',
        async () => {
          await application.evaluate(({ BrowserWindow }) =>
            BrowserWindow.getAllWindows()[0].webContents.send('usb:status', { state: 'connected' })
          )
          await expect(page.getByRole('status').filter({ hasText: 'Đã kết nối' })).toBeVisible()
          await application.evaluate(({ BrowserWindow }) =>
            BrowserWindow.getAllWindows()[0].webContents.send('usb:status', { state: 'waiting' })
          )
          await expect(
            page.getByRole('status').filter({ hasText: 'Đang chờ điện thoại' })
          ).toBeVisible()
          await expect(page.locator('.deck-key:not(.empty-key)')).toHaveCount(24)
          await application.evaluate(({ BrowserWindow }) =>
            BrowserWindow.getAllWindows()[0].setSize(560, 550)
          )
          await page.getByRole('button', { name: 'Sửa Notepad', exact: true }).click()
          await expect(page.getByRole('dialog')).toBeVisible()
          await assertFits()
          await page.getByRole('button', { name: 'Hủy', exact: true }).click()
          await page.getByRole('button', { name: 'Sửa Notepad', exact: true }).click()
          await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('Ứng dụng thử')
          await page.getByRole('button', { name: 'Lưu', exact: true }).click()
          await expect(
            page.getByRole('button', { name: 'Sửa Ứng dụng thử', exact: true })
          ).toBeVisible()
          await page.getByRole('button', { name: 'Sửa Ứng dụng thử', exact: true }).click()
          await page.getByRole('button', { name: 'Xóa nút', exact: true }).click()
          await expect(page.locator('.empty-key')).toHaveCount(1)
        }
      )
      await t.test(
        'all 24 cells and both forms fit laptop, desktop and small renderer viewports',
        async () => {
          await page.evaluate(async () => {
            const result = await window.api.buttons.add({
              label: 'Phần mềm thử',
              icon: 'app',
              action: { type: 'application', path: 'C:\\Windows\\System32\\notepad.exe' }
            })
            if (!result.ok) throw new Error(result.error)
          })
          const sizes = [
            [1366, 768],
            [1920, 1080],
            [1100, 480],
            [900, 600],
            [640, 480],
            [480, 440]
          ]
          for (const [width, height] of sizes) {
            await application.evaluate(
              ({ BrowserWindow }, size) => BrowserWindow.getAllWindows()[0].setContentSize(...size),
              [width, height]
            )
            await page.waitForFunction(
              () => document.querySelector('.grid-viewport').clientHeight > 0
            )
            await assertFits()
            const dimensions = await page.evaluate(() => ({
              width: innerWidth,
              height: innerHeight,
              scale: devicePixelRatio
            }))
            console.log('VIEWPORT', dimensions)
            const boxes = await page.locator('.deck-grid > li').evaluateAll((cells) =>
              cells.map((cell) => {
                const box = cell.getBoundingClientRect()
                return { x: box.x, y: box.y, width: box.width, height: box.height }
              })
            )
            assert.equal(boxes.length, 24)
            assert.equal(new Set(boxes.map((box) => Math.round(box.y))).size, 3)
            assert.equal(new Set(boxes.map((box) => Math.round(box.x))).size, 8)
            assert.ok(
              boxes.every(
                (box) => box.width > 20 && Math.abs(box.width - box.height) < 1 && box.width <= 111
              )
            )
            for (const name of ['Video của tôi', 'Phần mềm thử']) {
              await page.getByRole('button', { name: `Sửa ${name}`, exact: true }).click()
              const type = page.getByRole('combobox', { name: 'Loại hành động', exact: true })
              const fieldsBefore = await page.locator('.editor-fields').boundingBox()
              await type.press('Enter')
              await expect(page.getByRole('listbox')).toBeVisible()
              await assertFits()
              assert.deepEqual(await page.locator('.editor-fields').boundingBox(), fieldsBefore)
              await type.press('Escape')
              await expect(page.locator('.button-editor')).toBeVisible()
              await expect(type).toBeFocused()
              await assertFits()
              if (name === 'Phần mềm thử') {
                const software = page.getByRole('combobox', { name: 'Phần mềm', exact: true })
                const before = await page.locator('.editor-fields').boundingBox()
                await software.press('Space')
                await expect(
                  page.getByRole('listbox', { name: 'Phần mềm', exact: true })
                ).toBeVisible()
                assert.deepEqual(await page.locator('.editor-fields').boundingBox(), before)
                await assertFits()
                await software.press('Escape')
                await expect(software).toBeFocused()
              }
              await expect(page.getByRole('button', { name: 'Lưu', exact: true })).toBeInViewport({
                ratio: 1
              })
              await expect(page.getByRole('button', { name: 'Hủy', exact: true })).toBeInViewport({
                ratio: 1
              })
              if (name === 'Video của tôi') {
                const url = page.getByLabel('URL', { exact: true })
                await url.fill('bad')
                await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('')
                await page.getByRole('button', { name: 'Lưu', exact: true }).click()
                await assertFits()
                await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill(name)
                await url.fill('https://www.youtube.com/')
              }
              for (let tab = 0; tab < 14; tab++) {
                await page.keyboard.press('Tab')
                await assertFits()
                if (await page.getByRole('dialog').count()) {
                  assert.equal(
                    await page.evaluate(() => !!document.activeElement.closest('.editor-panel')),
                    true
                  )
                }
              }
              await page.getByRole('button', { name: 'Hủy', exact: true }).click()
            }
          }
        }
      )
      await t.test(
        'action menu flips upward without panel clipping or viewport scrolling',
        async () => {
          await page.getByRole('button', { name: 'Sửa Video của tôi', exact: true }).click()
          const type = page.getByRole('combobox', { name: 'Loại hành động', exact: true })
          // Isolate the collision case by placing the trigger near the viewport edge.
          await type.evaluate((element) =>
            Object.assign(element.style, {
              position: 'fixed',
              bottom: '12px',
              left: '24px',
              width: '240px'
            })
          )
          await type.click()
          const menu = page.getByRole('listbox')
          await expect(menu).toHaveAttribute('data-placement', 'top')
          await menu.evaluate((element) =>
            Promise.all(element.getAnimations().map((animation) => animation.finished))
          )
          const bounds = await menu.boundingBox()
          const trigger = await type.boundingBox()
          assert.ok(bounds.y >= 0 && bounds.y + bounds.height <= trigger.y - 4)
          assert.ok(Math.abs(bounds.width - trigger.width) < 1)
          await type.press('Escape')
          await type.evaluate((element) => element.removeAttribute('style'))
          await assertFits()
          await page.getByRole('button', { name: 'Hủy', exact: true }).click()
        }
      )
      await t.test('draft and focus survive resizing between side panel and modal', async () => {
        await application.evaluate(({ BrowserWindow }) =>
          BrowserWindow.getAllWindows()[0].setContentSize(1366, 768)
        )
        await page.getByRole('button', { name: 'Sửa Video của tôi', exact: true }).click()
        await page.getByRole('textbox', { name: 'Tên nút', exact: true }).fill('Draft không bị mất')
        await page.getByLabel('URL', { exact: true }).fill('https://example.com/draft')
        await application.evaluate(({ BrowserWindow }) =>
          BrowserWindow.getAllWindows()[0].setContentSize(600, 480)
        )
        await expect(page.getByRole('dialog')).toBeVisible()
        await expect(page.getByRole('textbox', { name: 'Tên nút', exact: true })).toHaveValue(
          'Draft không bị mất'
        )
        await expect(page.getByLabel('URL', { exact: true })).toHaveValue(
          'https://example.com/draft'
        )
        await assertFits()
        await application.evaluate(({ BrowserWindow }) =>
          BrowserWindow.getAllWindows()[0].setContentSize(1366, 768)
        )
        await expect(page.getByRole('dialog')).toHaveCount(0)
        await expect(page.getByRole('textbox', { name: 'Tên nút', exact: true })).toHaveValue(
          'Draft không bị mất'
        )
        await page.getByRole('button', { name: 'Hủy', exact: true }).click()
      })
      await t.test(
        '150 percent device scale uses actual renderer bounds without scrolling',
        async () => {
          await application.close()
          await launch(1.5)
          await application.evaluate(({ BrowserWindow }) =>
            BrowserWindow.getAllWindows()[0].setContentSize(910, 512)
          )
          console.log(
            'DPI_VIEWPORT',
            await page.evaluate(() => ({
              width: innerWidth,
              height: innerHeight,
              scale: devicePixelRatio
            }))
          )
          await page.getByRole('button', { name: 'Sửa Phần mềm thử', exact: true }).click()
          await expect(page.getByRole('dialog')).toBeVisible()
          await assertFits()
          await page.getByRole('button', { name: 'Hủy', exact: true }).click()
          await assertFits()
        }
      )
    } finally {
      await application?.close().catch(() => {})
      // Only remove the temp directory created by this test.
      assert.equal(resolve(dirname(directory)), resolve(tmpdir()))
      assert.ok(basename(directory).startsWith('usb-deck-dashboard-'))
      await rm(directory, { recursive: true, force: true, maxRetries: 3 })
    }
  }
)
