import { ButtonStore, validateDraft } from './button-store.ts'
import type { IconRepository } from './icon-store.ts'
import type { ButtonDraft } from '../shared/buttons.ts'
import { musicSource, type PublicMusic } from '../shared/music.ts'

export function validateMusicDraft(value: unknown): ButtonDraft {
  const draft = validateDraft(value)
  if (draft.action.type !== 'link') throw new Error('Nhạc chỉ hỗ trợ liên kết HTTP/HTTPS.')
  // Preserve the pasted share URL and its query, only removing outer whitespace.
  const url = (value as { action: { url: string } }).action.url.trim()
  if (musicSource(url).length > 253) throw new Error('Tên miền trong URL quá dài.')
  return { ...draft, icon: 'music', action: { type: 'link', url } }
}

/** Separate file, UUID namespace, revision, atomic write queue and listeners. No migration. */
export class MusicStore extends ButtonStore {
  constructor(path: string, icons: IconRepository) {
    super(path, icons, validateMusicDraft, 'music-')
  }
  override layout(): PublicMusic[] {
    return super.layout().map((item) => {
      const action = this.find(item.id)!.action
      return { ...item, source: action.type === 'link' ? musicSource(action.url) : '' }
    })
  }
}
