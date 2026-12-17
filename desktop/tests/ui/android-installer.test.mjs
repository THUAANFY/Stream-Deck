import assert from 'node:assert/strict'
import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import test from 'node:test'
import { expect } from '@playwright/test'
import { _electron as electron } from 'playwright'

const root = fileURLToPath(new URL('../../', import.meta.url))
test(
  'Android install dialog: authorization, devices, busy/error states, keyboard and compact viewport',
  { timeout: 90000 },
  async (t) => {
    const directory = await mkdtemp(join(tmpdir(), 'usb-deck-installer-ui-'))
    const profile = join(directory, 'profile')
    await mkdir(profile)
    const harness = join(directory, 'launch.cjs')
    await writeFile(
      harness,
      `const {app}=require('electron'); app.setPath('userData', ${JSON.stringify(profile)}); app.setAppPath(${JSON.stringify(root)}); require(${JSON.stringify(join(root, 'out/main/index.js'))});`
    )
    let application
    try {
      application = await electron.launch({ args: [harness], timeout: 20000 })
      const page = await application.firstWindow()
      page.setDefaultTimeout(6000)
      await page.waitForLoadState('domcontentloaded')
      await expect(page.locator('.slot-count')).toBeVisible()
      // Hardware cases below are deliberate UI fixtures; real main/controller behavior
      // is tested separately, and the packaged executable is tested with a real phone.
      await application.evaluate(({ ipcMain, BrowserWindow, shell }) => {
        global.installFixture = {
          phase: 'ready',
          busy: false,
          adbAvailable: true,
          apk: { versionName: '1.0', versionCode: 1, minSdk: 26, debug: true },
          devices: [],
          selectedSerial: null,
          installed: false,
          usbReady: false,
          message: 'Chưa thấy điện thoại USB. Cắm cáp và kiểm tra lại.'
        }
        global.installCalls = 0
        const publish = () => {
          for (const win of BrowserWindow.getAllWindows())
            win.webContents.send('android-install:changed', global.installFixture)
        }
        global.publishInstallFixture = publish
        const handle = (name, fn) => {
          ipcMain.removeHandler('android-install:' + name)
          ipcMain.handle('android-install:' + name, fn)
        }
        handle('get', () => global.installFixture)
        handle('inspect', () => {
          publish()
          return { ok: true, value: global.installFixture }
        })
        handle('select-device', (_event, serial) => {
          global.installFixture.selectedSerial = serial
          publish()
          return { ok: true, value: global.installFixture }
        })
        handle('install', () => {
          global.installCalls++
          Object.assign(global.installFixture, {
            phase: 'installing',
            busy: true,
            error: undefined,
            message: 'Đang cài app Android… Giữ cáp ổn định.'
          })
          publish()
          return new Promise((resolve) => {
            global.finishInstall = (failure) => {
              Object.assign(
                global.installFixture,
                failure
                  ? {
                      phase: 'error',
                      busy: false,
                      installed: false,
                      usbReady: false,
                      error: failure
                    }
                  : {
                      phase: 'complete',
                      busy: false,
                      installed: true,
                      usbReady: true,
                      message: 'Đã cài app và thiết lập USB. Mở app Android.'
                    }
              )
              publish()
              resolve(
                failure ? { ok: false, error: failure } : { ok: true, value: global.installFixture }
              )
            }
          })
        })
        shell.openExternal = async (url) => {
          global.platformToolsUrl = url
        }
      })
      await page.getByRole('button', { name: 'Cài app Android qua USB', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: 'Cài app Android qua USB' })
      await expect(dialog).toBeVisible()
      await expect(
        dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true })
      ).toBeDisabled()
      await expect(dialog.getByRole('status')).toContainText('Chưa thấy')
      const fixture = async (patch) => {
        await application.evaluate((_electron, patch) => {
          Object.assign(global.installFixture, patch)
          global.publishInstallFixture()
        }, patch)
      }
      const checkFits = async () => {
        const issues = await page.evaluate(() => {
          const dialog = document.querySelector('.android-install-dialog')
          const issues = []
          if (dialog.scrollHeight > dialog.clientHeight + 1) issues.push('dialog overflow')
          for (const element of [
            dialog,
            ...dialog.querySelectorAll(
              'button, [role="alert"], .installer-feedback, .installer-actions'
            )
          ]) {
            if (!element.getClientRects().length) continue
            const box = element.getBoundingClientRect()
            if (
              box.left < 0 ||
              box.top < 0 ||
              box.right > innerWidth + 1 ||
              box.bottom > innerHeight + 1
            )
              issues.push(element.className || element.tagName)
          }
          return issues
        })
        assert.deepEqual(issues, [])
      }
      await fixture({
        devices: [{ serial: 'phone-a', name: 'Phone A', state: 'unauthorized' }],
        selectedSerial: 'phone-a',
        message: 'Mở khóa và xác nhận Cho phép gỡ lỗi USB.'
      })
      await expect(dialog.getByRole('combobox', { name: 'Điện thoại USB' })).toContainText(
        'Chưa cấp quyền'
      )
      await expect(
        dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true })
      ).toBeDisabled()
      await fixture({
        devices: [
          { serial: 'phone-a', name: 'Phone A', state: 'device' },
          { serial: 'phone-b', name: 'Phone B', state: 'device' }
        ],
        selectedSerial: null,
        message: 'Chọn điện thoại USB.'
      })
      const picker = dialog.getByRole('combobox', { name: 'Điện thoại USB' })
      await picker.focus()
      await picker.press('Space')
      await picker.press('ArrowDown')
      await picker.press('Enter')
      await expect(picker).toContainText('Phone B')
      await dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true }).click()
      await expect(dialog.locator('progress')).toBeVisible()
      await expect(dialog.getByRole('button', { name: 'Đóng cài đặt Android' })).toBeDisabled()
      await expect(dialog.getByRole('button', { name: 'Kiểm tra lại' })).toBeDisabled()
      await dialog.locator('.installer-main-actions button').evaluate((element) => element.click())
      assert.equal(await application.evaluate(() => global.installCalls), 1)
      await application.evaluate(() =>
        global.finishInstall(
          'Xung đột chữ ký (INSTALL_FAILED_UPDATE_INCOMPATIBLE). App và dữ liệu được giữ nguyên.'
        )
      )
      await expect(dialog.getByRole('alert')).toContainText('INSTALL_FAILED_UPDATE_INCOMPATIBLE')
      await application.evaluate(({ BrowserWindow }) =>
        BrowserWindow.getAllWindows()[0].setSize(520, 480)
      )
      await checkFits()
      await fixture({
        phase: 'error',
        adbAvailable: false,
        error:
          'Không tìm thấy ADB. Tải Android SDK Platform-Tools chính thức từ Google, giải nén đầy đủ và chọn adb.exe.'
      })
      await expect(
        dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true })
      ).toBeDisabled()
      await dialog.getByRole('button', { name: 'Tải Platform-Tools' }).click()
      assert.equal(
        await application.evaluate(() => global.platformToolsUrl),
        'https://developer.android.com/tools/releases/platform-tools'
      )
      await checkFits()
      await fixture({ phase: 'ready', adbAvailable: true, error: undefined })
      await dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true }).click()
      await application.evaluate(() => global.finishInstall(null))
      await expect(dialog.getByRole('button', { name: 'Mở app Android' })).toBeEnabled()
      await expect(dialog.locator('.installer-checkpoints .done')).toHaveCount(2)
      await checkFits()
      await dialog.getByRole('button', { name: 'Đóng cài đặt Android' }).click()
      await expect(dialog).not.toBeVisible()
      await expect(
        page.getByRole('button', { name: 'Cài app Android qua USB', exact: true })
      ).toBeFocused()
    } finally {
      if (application) {
        await application
          .evaluate(() => {
            global.finishInstall?.('Test cleanup')
          })
          .catch(() => {})
        await application.close()
      }
      await rm(directory, { recursive: true, force: true })
    }
  }
)
