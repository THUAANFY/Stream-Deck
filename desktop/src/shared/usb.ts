export interface UsbStatus {
  state: 'waiting' | 'connected' | 'error'
  message?: string
}

export interface UsbApi {
  getStatus: () => Promise<UsbStatus>
  onStatus: (callback: (status: UsbStatus) => void) => () => void
}
