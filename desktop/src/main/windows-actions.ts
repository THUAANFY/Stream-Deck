import { shell } from 'electron'
import { stat } from 'node:fs/promises'
import { win32 } from 'node:path'

export async function validateApplicationFile(path: string): Promise<void> {
  if (
    !['.exe', '.lnk'].includes(win32.extname(path).toLowerCase()) ||
    !win32.isAbsolute(path) ||
    !(await stat(path).catch(() => undefined))?.isFile()
  )
    throw new Error('Ứng dụng không còn tồn tại. Hãy chọn lại file .exe hoặc .lnk.')
  if (win32.extname(path).toLowerCase() !== '.lnk') return
  try {
    const shortcut = shell.readShortcutLink(path)
    const target = shortcut.target.replace(
      /%([^%]+)%/g,
      (match, name: string) => process.env[name] ?? match
    )
    if (!target || !(await stat(target)).isFile()) throw new Error('Missing target')
  } catch {
    throw new Error('Shortcut hỏng hoặc phần mềm đã bị di chuyển/gỡ. Hãy chọn lại ứng dụng.')
  }
}

export async function openApplicationShortcut(path: string): Promise<void> {
  await validateApplicationFile(path)
  const error = await shell.openPath(path)
  if (error) throw new Error('Không mở được shortcut. Hãy chọn lại ứng dụng trên Windows.')
}
