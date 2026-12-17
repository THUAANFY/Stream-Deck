import { BrowserWindow, dialog, ipcMain, shell } from 'electron'
import type { IpcMainInvokeEvent } from 'electron'
import type { AndroidInstaller } from './android-installer'
import { PLATFORM_TOOLS_URL } from '../shared/android-installer'
import type { ApiResult } from '../shared/buttons'

export function registerAndroidInstallerIpc(
  installer: AndroidInstaller,
  rendererUrl: string
): void {
  const expected = new URL(rendererUrl)
  const trusted = (event: IpcMainInvokeEvent): BrowserWindow => {
    const window = BrowserWindow.fromWebContents(event.sender)
    const frame = event.senderFrame
    if (!window || !frame || frame !== event.sender.mainFrame)
      throw new Error('Yêu cầu cài đặt không hợp lệ.')
    const actual = new URL(frame.url)
    if (
      expected.protocol === 'file:'
        ? actual.href.split(/[?#]/)[0] !== expected.href
        : actual.origin !== expected.origin
    )
      throw new Error('Chỉ cài Android từ cửa sổ USB Deck.')
    return window
  }
  const operation = async <T>(
    event: IpcMainInvokeEvent,
    action: () => Promise<T>
  ): Promise<ApiResult<T>> => {
    try {
      trusted(event)
      return { ok: true, value: await action() }
    } catch (error) {
      return {
        ok: false,
        error:
          error instanceof Error
            ? error.message.slice(0, 400)
            : 'Không hoàn tất được thao tác Android.'
      }
    }
  }
  ipcMain.handle('android-install:get', (event) => {
    trusted(event)
    return installer.snapshot()
  })
  ipcMain.handle('android-install:inspect', (event) => operation(event, () => installer.inspect()))
  ipcMain.handle('android-install:select-device', (event, serial: unknown) =>
    operation(event, () => installer.selectDevice(serial))
  )
  ipcMain.handle('android-install:install', (event, serial: unknown) =>
    operation(event, () => installer.install(serial))
  )
  ipcMain.handle('android-install:setup-usb', (event, serial: unknown) =>
    operation(event, () => installer.setupUsb(serial))
  )
  ipcMain.handle('android-install:launch', (event, serial: unknown) =>
    operation(event, () => installer.launch(serial))
  )
  ipcMain.handle('android-install:select-adb', (event) =>
    operation(event, async () => {
      if (installer.busy) throw new Error('Đang cài Android. Vui lòng chờ.')
      const selected = await dialog.showOpenDialog(trusted(event), {
        title: 'Chọn adb.exe từ Android SDK Platform-Tools',
        properties: ['openFile'],
        filters: [{ name: 'Android Debug Bridge', extensions: ['exe'] }]
      })
      return selected.canceled || !selected.filePaths[0]
        ? installer.snapshot()
        : installer.selectAdb(selected.filePaths[0])
    })
  )
  ipcMain.handle('android-install:platform-tools', (event) =>
    operation(event, async () => {
      await shell.openExternal(PLATFORM_TOOLS_URL)
      return null
    })
  )
  installer.subscribe((state) => {
    for (const window of BrowserWindow.getAllWindows())
      if (!window.isDestroyed() && !window.webContents.isDestroyed())
        window.webContents.send('android-install:changed', state)
  })
}
