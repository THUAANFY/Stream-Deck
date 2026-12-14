import { BrowserWindow, dialog, ipcMain } from 'electron'
import type { IpcMainInvokeEvent } from 'electron'
import type { ApiResult } from '../shared/buttons'
import type { ButtonStore } from './button-store'
import type { IconStore } from './icon-store'
import { validateApplicationFile } from './windows-actions'

export function registerButtonIpc(
  store: ButtonStore,
  rendererUrl: string,
  icons: IconStore,
  namespace: 'buttons' | 'music' = 'buttons'
): void {
  const expected = new URL(rendererUrl)
  const trustedWindow = (event: IpcMainInvokeEvent): BrowserWindow => {
    const window = BrowserWindow.fromWebContents(event.sender)
    const frame = event.senderFrame
    if (!window || !frame || frame !== event.sender.mainFrame)
      throw new Error('Yêu cầu cấu hình không hợp lệ.')
    const actual = new URL(frame.url)
    if (
      expected.protocol === 'file:'
        ? actual.href.split(/[?#]/)[0] !== expected.href
        : actual.origin !== expected.origin
    ) {
      throw new Error('Chỉ chỉnh cấu hình từ cửa sổ USB Deck.')
    }
    return window
  }
  const operation = async <T>(
    event: IpcMainInvokeEvent,
    action: () => Promise<T>
  ): Promise<ApiResult<T>> => {
    try {
      trustedWindow(event)
      return { ok: true, value: await action() }
    } catch (error) {
      return {
        ok: false,
        error:
          error instanceof Error ? error.message.slice(0, 240) : 'Không hoàn tất được thao tác.'
      }
    }
  }
  ipcMain.handle(`${namespace}:get`, (event) => {
    trustedWindow(event)
    return store.snapshot()
  })
  const validateApplication = async (draft: unknown): Promise<void> => {
    const action = (draft as { action?: { type?: unknown; path?: unknown } } | null)?.action
    if (action?.type === 'application' && typeof action.path === 'string')
      await validateApplicationFile(action.path)
  }
  ipcMain.handle(`${namespace}:add`, (event, draft: unknown) =>
    operation(event, async () => {
      await validateApplication(draft)
      return store.add(draft)
    })
  )
  ipcMain.handle(`${namespace}:update`, (event, id: unknown, draft: unknown) =>
    operation(event, async () => {
      await validateApplication(draft)
      return store.update(id, draft)
    })
  )
  ipcMain.handle(`${namespace}:remove`, (event, id: unknown) =>
    operation(event, () => store.remove(id))
  )
  ipcMain.handle(`${namespace}:move`, (event, id: unknown, direction: unknown) =>
    operation(event, () => store.move(id, direction))
  )
  if (namespace === 'buttons')
    ipcMain.handle('buttons:select-executable', (event) =>
      operation(event, async () => {
        const selected = await dialog.showOpenDialog(trustedWindow(event), {
          title: 'Chọn ứng dụng Windows',
          properties: ['openFile'],
          filters: [{ name: 'Ứng dụng / shortcut Windows', extensions: ['exe', 'lnk'] }]
        })
        const path = selected.canceled ? null : (selected.filePaths[0] ?? null)
        if (path) await validateApplicationFile(path)
        return path
      })
    )
  ipcMain.handle(`${namespace}:select-icon`, (event) =>
    operation(event, async () => {
      const selected = await dialog.showOpenDialog(trustedWindow(event), {
        title: 'Chọn ảnh icon',
        properties: ['openFile'],
        filters: [{ name: 'Ảnh PNG, JPG, WebP', extensions: ['png', 'jpg', 'jpeg', 'webp'] }]
      })
      return selected.canceled || !selected.filePaths[0]
        ? null
        : icons.importImage(selected.filePaths[0])
    })
  )
  if (namespace === 'buttons')
    ipcMain.handle('buttons:select-folder', (event) =>
      operation(event, async () => {
        const selected = await dialog.showOpenDialog(trustedWindow(event), {
          title: 'Chọn thư mục',
          properties: ['openDirectory']
        })
        return selected.canceled ? null : (selected.filePaths[0] ?? null)
      })
    )
  store.subscribe(() => {
    const snapshot = store.snapshot()
    for (const window of BrowserWindow.getAllWindows()) {
      if (!window.isDestroyed() && !window.webContents.isDestroyed())
        window.webContents.send(`${namespace}:changed`, snapshot)
    }
  })
}
