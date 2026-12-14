import { ElectronAPI } from '@electron-toolkit/preload'
import type { UsbApi } from '../shared/usb'
import type { ButtonsApi } from '../shared/buttons'
import type { MusicApi } from '../shared/music'

declare global {
  interface Window {
    electron: ElectronAPI
    api: { usb: UsbApi; buttons: ButtonsApi; music: MusicApi }
  }
}
