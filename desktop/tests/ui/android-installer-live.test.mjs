import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { readFile } from 'node:fs/promises'
import { createHash } from 'node:crypto'
import { join } from 'node:path'
import test from 'node:test'
import { expect } from '@playwright/test'
import { _electron as electron } from 'playwright'

test(
  'installed Windows app updates the authorized real phone using only packaged APK/ADB',
  { skip: process.env.USB_DECK_INSTALL_LIVE !== '1', timeout: 210000 },
  async () => {
    const root = join(process.env.LOCALAPPDATA, 'Programs', 'usb-deck')
    const adb = join(root, 'resources', 'platform-tools', 'adb.exe')
    const run = (args) =>
      execFileSync(adb, args, { encoding: 'utf8', windowsHide: true, timeout: 15000 })
    const devices = run(['devices', '-l'])
      .split(/\r?\n/)
      .map((line) => line.trim().split(/\s+/))
      .filter(
        (parts) =>
          parts[1] === 'device' && !parts[0].includes(':') && !parts[0].startsWith('emulator-')
      )
    assert.equal(devices.length, 1, 'Live test requires exactly one authorized USB phone')
    const serial = devices[0][0]
    const before = run(['-s', serial, 'shell', 'dumpsys', 'package', 'com.phi.usbdeck'])
    const firstInstalled = before.match(/firstInstallTime=(.+)/)?.[1]?.trim()
    assert.ok(firstInstalled, 'Update test must preserve an existing installation')
    const bundle = JSON.parse(
      await readFile(join(root, 'resources', 'android', 'bundle.json'), 'utf8')
    )
    const apk = await readFile(join(root, 'resources', 'android', 'usb-deck-android.apk'))
    assert.equal(createHash('sha256').update(apk).digest('hex'), bundle.sha256)
    const environment = { ...process.env }
    delete environment.ELECTRON_RUN_AS_NODE
    delete environment.ELECTRON_RENDERER_URL
    const application = await electron.launch({
      executablePath: join(root, 'USB Deck.exe'),
      args: [],
      env: environment,
      timeout: 25000
    })
    try {
      const runtime = await application.evaluate(({ app }) => ({
        packaged: app.isPackaged,
        appPath: app.getAppPath()
      }))
      assert.equal(runtime.packaged, true)
      assert.ok(runtime.appPath.includes('resources'))
      const page = await application.firstWindow()
      page.setDefaultTimeout(12000)
      await page.waitForLoadState('domcontentloaded')
      assert.ok((await page.url()).includes('app.asar'))
      await page.getByRole('button', { name: 'Cài app Android qua USB', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: 'Cài app Android qua USB' })
      await expect(dialog.getByRole('combobox', { name: 'Điện thoại USB' })).toContainText(serial)
      await expect(
        dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true })
      ).toBeEnabled()
      await dialog.getByRole('button', { name: 'Cài / Cập nhật', exact: true }).click()
      await expect(dialog.getByRole('button', { name: 'Mở app Android', exact: true })).toBeEnabled(
        { timeout: 180000 }
      )
      const state = await page.evaluate(() => window.api.androidInstaller.getSnapshot())
      assert.equal(state.selectedSerial, serial)
      assert.equal(state.installed, true)
      assert.equal(state.usbReady, true)
      assert.equal(state.busy, false)
      assert.equal(state.error, undefined)
      assert.ok(run(['-s', serial, 'reverse', '--list']).includes('tcp:8765 tcp:8765'))
      const after = run(['-s', serial, 'shell', 'dumpsys', 'package', 'com.phi.usbdeck'])
      assert.equal(after.match(/firstInstallTime=(.+)/)?.[1]?.trim(), firstInstalled)
      assert.notEqual(
        after.match(/lastUpdateTime=(.+)/)?.[1]?.trim(),
        before.match(/lastUpdateTime=(.+)/)?.[1]?.trim()
      )
      await dialog.getByRole('button', { name: 'Mở app Android', exact: true }).click()
      await expect(dialog.getByRole('status')).toContainText('Đã yêu cầu mở app Android')
      console.log(
        'PACKAGED_ANDROID_INSTALL_PASS',
        JSON.stringify({
          runtime,
          serial,
          firstInstallPreserved: true,
          apkVersion: bundle.versionName,
          certificate: bundle.certificateSha256,
          sha256: bundle.sha256,
          installed: true,
          usbReady: true
        })
      )
    } finally {
      await application.close()
    }
  }
)
