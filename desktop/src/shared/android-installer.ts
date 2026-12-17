import type { ApiResult } from './buttons'

export const ANDROID_APP_ID = 'com.phi.usbdeck'
// Public certificate fingerprint of the Android build already distributed to this phone.
export const ANDROID_SIGNER_SHA256 =
  '47bf178c0e2e9639ce3896d80e6200eac7d9de795cd2d89c5c51a49ed342562e'
export const PLATFORM_TOOLS_URL = 'https://developer.android.com/tools/releases/platform-tools'
export interface InstallDevice {
  serial: string
  name: string
  state: string
}
export interface AndroidApkInfo {
  versionName: string
  versionCode: number
  minSdk: number
  debug: boolean
}
export interface AndroidInstallSnapshot {
  phase: 'idle' | 'checking' | 'ready' | 'installing' | 'setting-usb' | 'complete' | 'error'
  busy: boolean
  adbAvailable: boolean
  apk: AndroidApkInfo | null
  devices: InstallDevice[]
  selectedSerial: string | null
  installed: boolean
  usbReady: boolean
  message: string
  error?: string
}
export interface AndroidInstallerApi {
  getSnapshot(): Promise<AndroidInstallSnapshot>
  inspect(): Promise<ApiResult<AndroidInstallSnapshot>>
  selectDevice(serial: string): Promise<ApiResult<AndroidInstallSnapshot>>
  install(serial: string): Promise<ApiResult<AndroidInstallSnapshot>>
  setupUsb(serial: string): Promise<ApiResult<AndroidInstallSnapshot>>
  launch(serial: string): Promise<ApiResult<AndroidInstallSnapshot>>
  selectAdb(): Promise<ApiResult<AndroidInstallSnapshot>>
  openPlatformTools(): Promise<ApiResult<null>>
  onChange(callback: (state: AndroidInstallSnapshot) => void): () => void
}
