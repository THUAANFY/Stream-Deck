export const BUTTON_ICONS = [
  { code: 'grid', label: 'Ô nút' },
  { code: 'app', label: 'Ứng dụng' },
  { code: 'folder', label: 'Thư mục' },
  { code: 'keyboard', label: 'Bàn phím' },
  { code: 'note', label: 'Ghi chú' },
  { code: 'browser', label: 'Trình duyệt' },
  { code: 'music', label: 'Âm nhạc' },
  { code: 'terminal', label: 'Dòng lệnh' },
  { code: 'star', label: 'Ngôi sao' }
] as const
export type ButtonIcon = (typeof BUTTON_ICONS)[number]['code']
export const MODIFIERS = ['Ctrl', 'Shift', 'Alt', 'Win'] as const
export type KeyModifier = (typeof MODIFIERS)[number]
export const SHORTCUT_KEYS = [
  ...'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split(''),
  ...'0123456789'.split(''),
  ...Array.from({ length: 12 }, (_, i) => `F${i + 1}`),
  'Enter',
  'Tab',
  'Space',
  'Escape',
  'Backspace',
  'Delete',
  'Insert',
  'Home',
  'End',
  'PageUp',
  'PageDown',
  'ArrowUp',
  'ArrowDown',
  'ArrowLeft',
  'ArrowRight'
]
export const MAX_BUTTONS = 64
export const MAX_ICON_BYTES = 48 * 1024
export const MAX_LAYOUT_BYTES = 5 * 1024 * 1024
export const imageRefPattern = /^[a-f0-9]{64}$/

export type ButtonAction =
  | { type: 'link'; url: string }
  | { type: 'explorer' }
  | { type: 'application'; path: string }
  | { type: 'folder'; path: string }
  | { type: 'shortcut'; key: string; modifiers: KeyModifier[] }
export interface ButtonDraft {
  label: string
  icon: ButtonIcon
  action: ButtonAction
  imageRef?: string
}
export interface DeckButton extends ButtonDraft {
  id: string
  order: number
}
export interface PublicButton {
  id: string
  label: string
  icon: string
  order: number
  actionType?: ButtonAction['type']
  imageData?: string
}
export interface ButtonSnapshot {
  buttons: DeckButton[]
  revision: number
  path: string
  error?: string
  images?: Record<string, string>
  imageWarning?: string
}
export type ApiResult<T> = { ok: true; value: T } | { ok: false; error: string }
export interface ButtonsApi {
  getSnapshot: () => Promise<ButtonSnapshot>
  add: (draft: ButtonDraft) => Promise<ApiResult<ButtonSnapshot>>
  update: (id: string, draft: ButtonDraft) => Promise<ApiResult<ButtonSnapshot>>
  remove: (id: string) => Promise<ApiResult<ButtonSnapshot>>
  move: (id: string, direction: 'up' | 'down') => Promise<ApiResult<ButtonSnapshot>>
  selectExecutable: () => Promise<ApiResult<string | null>>
  selectFolder: () => Promise<ApiResult<string | null>>
  selectIcon: () => Promise<ApiResult<{ ref: string; preview: string } | null>>
  onChange: (callback: (snapshot: ButtonSnapshot) => void) => () => void
}

export function shortcutError(key: unknown, modifiers: unknown): string | undefined {
  if (typeof key !== 'string' || !SHORTCUT_KEYS.includes(key)) return 'Chọn một phím chính hợp lệ.'
  if (
    !Array.isArray(modifiers) ||
    modifiers.some((m) => !MODIFIERS.includes(m)) ||
    new Set(modifiers).size !== modifiers.length
  )
    return 'Phím bổ trợ không hợp lệ.'
  if (key === 'Delete' && modifiers.includes('Ctrl') && modifiers.includes('Alt'))
    return 'Windows không hỗ trợ gửi Ctrl + Alt + Delete bằng SendInput.'
  return undefined
}

export function actionDescription(action: ButtonAction): string {
  if (action.type === 'link') return `Mở liên kết · ${action.url}`
  if (action.type === 'explorer') return 'Mở phần mềm · File Explorer'
  if (action.type === 'shortcut') return [...action.modifiers, action.key].join(' + ')
  return `${action.type === 'application' ? 'Mở phần mềm' : 'Mở thư mục'} · ${action.path}`
}

export function linkError(value: unknown): string | undefined {
  if (typeof value !== 'string' || value.length > 2048 || !/^https?:\/\/\S+$/i.test(value.trim()))
    return 'Nhập URL http:// hoặc https:// hợp lệ, ví dụ https://www.youtube.com/.'
  try {
    const url = new URL(value.trim())
    if (!url.hostname || !['http:', 'https:'].includes(url.protocol)) throw new Error('URL')
  } catch {
    return 'URL chưa hợp lệ. Kiểm tra tên miền và địa chỉ.'
  }
  return undefined
}
