import { randomUUID } from 'node:crypto'
import { mkdir, open, readFile, rename, stat, unlink } from 'node:fs/promises'
import { dirname, win32 } from 'node:path'
import {
  BUTTON_ICONS,
  MAX_BUTTONS,
  MODIFIERS,
  shortcutError,
  linkError,
  imageRefPattern
} from '../shared/buttons.ts'
import type { IconRepository } from './icon-store.ts'
import type {
  ButtonDraft,
  ButtonSnapshot,
  DeckButton,
  KeyModifier,
  PublicButton
} from '../shared/buttons.ts'

function object(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== 'object' || Array.isArray(value))
    throw new Error('Dữ liệu nút không hợp lệ.')
  return value as Record<string, unknown>
}
export function validId(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0 && value.length <= 128
}
export function validateDraft(value: unknown): ButtonDraft {
  const draft = object(value)
  if (typeof draft.label !== 'string' || !draft.label.trim() || draft.label.trim().length > 60)
    throw new Error('Tên nút phải có từ 1 đến 60 ký tự.')
  const icon = BUTTON_ICONS.find((icon) => icon.code === draft.icon)?.code
  if (!icon) throw new Error('Chọn icon trong danh sách có sẵn.')
  if (
    draft.imageRef !== undefined &&
    (typeof draft.imageRef !== 'string' || !imageRefPattern.test(draft.imageRef))
  )
    throw new Error('Tham chiếu ảnh không hợp lệ.')
  const common = {
    label: draft.label.trim(),
    icon,
    ...(typeof draft.imageRef === 'string' ? { imageRef: draft.imageRef } : {})
  }
  const action = object(draft.action)
  if (action.type === 'link') {
    const error = linkError(action.url)
    if (error) throw new Error(error)
    return { ...common, action: { type: 'link', url: new URL((action.url as string).trim()).href } }
  }
  if (action.type === 'explorer') return { ...common, action: { type: 'explorer' } }
  if (action.type === 'application' || action.type === 'folder') {
    if (
      typeof action.path !== 'string' ||
      !action.path.trim() ||
      action.path.includes('\0') ||
      !win32.isAbsolute(action.path)
    )
      throw new Error('Chọn đường dẫn tuyệt đối trên Windows.')
    if (
      action.type === 'application' &&
      !['.exe', '.lnk'].includes(win32.extname(action.path).toLowerCase())
    )
      throw new Error('Ứng dụng phải là file .exe hoặc shortcut .lnk.')
    return { ...common, action: { type: action.type, path: action.path } }
  }
  if (action.type === 'shortcut') {
    const error = shortcutError(action.key, action.modifiers)
    if (error) throw new Error(error)
    return {
      ...common,
      action: {
        type: 'shortcut',
        key: action.key as string,
        modifiers: MODIFIERS.filter((m) => (action.modifiers as KeyModifier[]).includes(m))
      }
    }
  }
  throw new Error('Hành động không được hỗ trợ.')
}

export async function assertTargetExists(draft: ButtonDraft): Promise<void> {
  if (
    draft.action.type === 'shortcut' ||
    draft.action.type === 'link' ||
    draft.action.type === 'explorer'
  )
    return
  const { type, path } = draft.action
  const info = await stat(path).catch(() => undefined)
  if (!info || (type === 'application' ? !info.isFile() : !info.isDirectory())) {
    throw new Error(
      type === 'application'
        ? 'Không tìm thấy ứng dụng. Chọn lại file .exe hoặc .lnk trên Windows.'
        : 'Không tìm thấy thư mục. Chọn lại trên Windows.'
    )
  }
}

export function parseConfig(value: unknown, validator = validateDraft): DeckButton[] {
  const config = object(value)
  if (config.version !== 1 || !Array.isArray(config.buttons) || config.buttons.length > MAX_BUTTONS)
    throw new Error('Phiên bản hoặc danh sách nút không hợp lệ.')
  const ids = new Set<string>()
  const buttons = config.buttons
    .map((entry: unknown) => {
      const raw = object(entry)
      if (!validId(raw.id) || ids.has(raw.id) || !Number.isInteger(raw.order))
        throw new Error('ID hoặc thứ tự nút không hợp lệ.')
      ids.add(raw.id)
      return { ...validator(raw), id: raw.id, order: raw.order as number }
    })
    .sort((a, b) => a.order - b.order)
  if (buttons.some((button, index) => button.order !== index))
    throw new Error('Thứ tự nút phải liên tiếp từ 0.')
  return buttons
}

export class ButtonStore {
  private readonly path: string
  private buttons: DeckButton[] = []
  private revision = 0
  private loadError: string | undefined
  private queue: Promise<unknown> = Promise.resolve()
  private readonly listeners = new Set<() => void>()
  private readonly icons?: IconRepository
  private images: Record<string, string> = {}
  private imageWarning: string | undefined
  private readonly draftValidator: typeof validateDraft
  private readonly idPrefix: string

  constructor(path: string, icons?: IconRepository, draftValidator = validateDraft, idPrefix = '') {
    this.path = path
    this.icons = icons
    this.draftValidator = draftValidator
    this.idPrefix = idPrefix
  }

  async load(): Promise<void> {
    try {
      this.buttons = parseConfig(JSON.parse(await readFile(this.path, 'utf8')), this.draftValidator)
      const loaded = await this.readImages(
        this.buttons,
        new Set(this.buttons.map((b) => b.imageRef))
      )
      this.images = loaded.images
      this.imageWarning = loaded.warning
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code !== 'ENOENT') {
        this.loadError =
          'Không đọc được cấu hình. Tệp gốc được giữ nguyên. Sửa hoặc đổi tên tệp rồi mở lại USB Deck.'
      }
    }
  }

  snapshot(): ButtonSnapshot {
    return {
      buttons: structuredClone(this.buttons),
      revision: this.revision,
      path: this.path,
      images: { ...this.images },
      ...(this.imageWarning ? { imageWarning: this.imageWarning } : {}),
      ...(this.loadError ? { error: this.loadError } : {})
    }
  }
  layout(): PublicButton[] {
    return this.buttons.map(({ id, label, icon, order, action, imageRef }) => ({
      id,
      label,
      icon,
      order,
      actionType: action.type,
      ...(imageRef && this.images[imageRef] ? { imageData: this.images[imageRef] } : {})
    }))
  }
  find(id: string): DeckButton | undefined {
    return structuredClone(this.buttons.find((button) => button.id === id))
  }
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  async flush(): Promise<void> {
    await this.queue
  }

  private async readImages(
    buttons: DeckButton[],
    existing: Set<string | undefined>
  ): Promise<{ images: Record<string, string>; warning?: string }> {
    const images: Record<string, string> = {}
    let warning: string | undefined
    for (const ref of new Set(
      buttons.map((b) => b.imageRef).filter((ref): ref is string => !!ref)
    )) {
      try {
        if (!this.icons) throw new Error('Không có kho ảnh.')
        images[ref] = await this.icons.read(ref)
      } catch {
        if (!existing.has(ref)) throw new Error('Không đọc được ảnh đã chọn. Hãy chọn lại ảnh.')
        warning =
          'Một số ảnh icon không đọc được. Đang dùng icon mặc định; bạn có thể chọn lại ảnh khi sửa nút.'
      }
    }
    return { images, warning }
  }

  private change(
    transform: (buttons: DeckButton[]) => Promise<DeckButton[]>
  ): Promise<ButtonSnapshot> {
    const operation = this.queue.then(async () => {
      if (this.loadError) throw new Error(this.loadError)
      const next = await transform(structuredClone(this.buttons))
      const normalized = next.map((button, order) => ({ ...button, order }))
      const loaded = await this.readImages(normalized, new Set(this.buttons.map((b) => b.imageRef)))
      const temporary = this.path + '.tmp-' + randomUUID()
      try {
        await mkdir(dirname(this.path), { recursive: true })
        const file = await open(temporary, 'wx')
        try {
          await file.writeFile(
            JSON.stringify({ version: 1, buttons: normalized }, null, 2) + '\n',
            'utf8'
          )
          await file.sync()
        } finally {
          await file.close()
        }
        await rename(temporary, this.path)
      } catch (error) {
        throw new Error(
          `Không lưu được cấu hình (${(error as NodeJS.ErrnoException).code ?? 'lỗi ghi tệp'}). Bản đang dùng chưa thay đổi.`,
          { cause: error }
        )
      } finally {
        await unlink(temporary).catch(() => {})
      }
      this.buttons = normalized
      this.images = loaded.images
      this.imageWarning = loaded.warning
      this.revision++
      for (const listener of this.listeners) {
        try {
          listener()
        } catch {
          console.error('Không gửi được cập nhật cấu hình tới một cửa sổ/kết nối.')
        }
      }
      return this.snapshot()
    })
    this.queue = operation.catch(() => {})
    return operation
  }

  add(value: unknown): Promise<ButtonSnapshot> {
    return this.change(async (buttons) => {
      if (buttons.length >= MAX_BUTTONS) throw new Error(`Chỉ hỗ trợ tối đa ${MAX_BUTTONS} nút.`)
      const draft = this.draftValidator(value)
      await assertTargetExists(draft)
      return [...buttons, { ...draft, id: this.idPrefix + randomUUID(), order: buttons.length }]
    })
  }
  update(id: unknown, value: unknown): Promise<ButtonSnapshot> {
    return this.change(async (buttons) => {
      const index = buttons.findIndex((button) => button.id === id)
      if (index < 0) throw new Error('Nút không còn tồn tại.')
      const draft = this.draftValidator(value)
      await assertTargetExists(draft)
      buttons[index] = { ...draft, id: buttons[index].id, order: index }
      return buttons
    })
  }
  remove(id: unknown): Promise<ButtonSnapshot> {
    return this.change(async (buttons) => {
      if (!buttons.some((button) => button.id === id)) throw new Error('Nút không còn tồn tại.')
      return buttons.filter((button) => button.id !== id)
    })
  }
  move(id: unknown, direction: unknown): Promise<ButtonSnapshot> {
    return this.change(async (buttons) => {
      if (direction !== 'up' && direction !== 'down') throw new Error('Hướng sắp xếp không hợp lệ.')
      const index = buttons.findIndex((button) => button.id === id)
      if (index < 0) throw new Error('Nút không còn tồn tại.')
      const target = index + (direction === 'up' ? -1 : 1)
      if (target >= 0 && target < buttons.length)
        [buttons[index], buttons[target]] = [buttons[target], buttons[index]]
      return buttons
    })
  }
}
