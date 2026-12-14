import type { ButtonsApi, PublicButton } from './buttons'

export const MAX_MUSIC = 64
export type MusicApi = Pick<
  ButtonsApi,
  'getSnapshot' | 'add' | 'update' | 'remove' | 'move' | 'selectIcon' | 'onChange'
>
export interface PublicMusic extends PublicButton {
  source: string
}

/** Only a display name crosses USB; the destination remains in the Windows store. */
export function musicSource(url: string): string {
  try {
    const host = new URL(url.trim()).hostname.toLowerCase()
    if (host === 'open.spotify.com' || host === 'spotify.com' || host.endsWith('.spotify.com'))
      return 'Spotify'
    if (host === 'music.youtube.com') return 'YouTube Music'
    if (host === 'youtu.be' || host === 'youtube.com' || host.endsWith('.youtube.com'))
      return 'YouTube'
    return host
  } catch {
    return ''
  }
}
