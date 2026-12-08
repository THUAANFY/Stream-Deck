import { spawn } from 'node:child_process'
import { win32 } from 'node:path'
import { assertTargetExists } from './button-store.ts'
import type { ButtonStore } from './button-store.ts'
import type { KeyModifier, PublicButton } from '../shared/buttons.ts'

export interface ActionController {
  layout: () => PublicButton[]
  subscribe: (listener: () => void) => () => void
  run: (id: string) => Promise<void>
}

export function launchApplication(path: string): Promise<void> {
  return new Promise((resolve, reject) => {
    const child = spawn(path, [], { shell: false, stdio: 'ignore' })
    child.once('error', (error: NodeJS.ErrnoException) =>
      reject(new Error(`Không mở được ứng dụng (${error.code ?? 'lỗi tiến trình'}).`))
    )
    child.once('spawn', () => {
      child.unref()
      resolve()
    })
  })
}

export function createActionController(
  store: ButtonStore,
  openFolder: (path: string) => Promise<string>,
  sendShortcut: (key: string, modifiers: KeyModifier[]) => Promise<void>,
  launch: (path: string) => Promise<void> = launchApplication,
  external?: {
    openUrl: (url: string) => Promise<void>
    openShortcut: (path: string) => Promise<void>
  }
): ActionController {
  return {
    layout: () => store.layout(),
    subscribe: (listener) => store.subscribe(listener),
    run: async (id) => {
      const button = store.find(id)
      if (!button) throw new Error('Nút đã bị xóa hoặc không còn tồn tại.')
      await assertTargetExists(button)
      if (button.action.type === 'link') {
        if (!external) throw new Error('Dịch vụ mở liên kết chưa sẵn sàng.')
        try {
          await external.openUrl(button.action.url)
        } catch {
          throw new Error('Không mở được liên kết bằng trình duyệt mặc định.')
        }
      } else if (button.action.type === 'explorer') await launch('explorer.exe')
      else if (button.action.type === 'application') {
        if (win32.extname(button.action.path).toLowerCase() === '.lnk') {
          if (!external) throw new Error('Dịch vụ mở shortcut chưa sẵn sàng.')
          await external.openShortcut(button.action.path)
        } else await launch(button.action.path)
      } else if (button.action.type === 'folder') {
        const error = await openFolder(button.action.path)
        if (error) throw new Error('Không mở được thư mục. Hãy kiểm tra lại trên Windows.')
      } else await sendShortcut(button.action.key, button.action.modifiers)
    }
  }
}
