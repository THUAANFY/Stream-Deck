import { contextBridge, ipcRenderer } from 'electron'
import { electronAPI } from '@electron-toolkit/preload'
import type { UsbApi, UsbStatus } from '../shared/usb'

// Custom APIs for renderer
const usb: UsbApi = {
  getStatus: () => ipcRenderer.invoke('usb:get-status'),
  onStatus: (callback) => {
    const listener = (_event: Electron.IpcRendererEvent, status: UsbStatus): void =>
      callback(status)
    ipcRenderer.on('usb:status', listener)
    return () => ipcRenderer.removeListener('usb:status', listener)
  }
}
const api = { usb }

// Use `contextBridge` APIs to expose Electron APIs to
// renderer only if context isolation is enabled, otherwise
// just add to the DOM global.
if (process.contextIsolated) {
  try {
    contextBridge.exposeInMainWorld('electron', electronAPI)
    contextBridge.exposeInMainWorld('api', api)
  } catch (error) {
    console.error(error)
  }
} else {
  // @ts-ignore (define in dts)
  window.electron = electronAPI
  // @ts-ignore (define in dts)
  window.api = api
}
