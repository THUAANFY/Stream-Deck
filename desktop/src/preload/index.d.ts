import { ElectronAPI } from '@electron-toolkit/preload'
import type { UsbApi } from '../shared/usb'

declare global {
  interface Window {
    electron: ElectronAPI
    api: { usb: UsbApi }
  }
}
