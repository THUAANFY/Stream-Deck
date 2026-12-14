import { contextBridge, ipcRenderer } from 'electron'
import { electronAPI } from '@electron-toolkit/preload'
import type { UsbApi, UsbStatus } from '../shared/usb'
import type { ButtonsApi, ButtonSnapshot } from '../shared/buttons'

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
const buttons: ButtonsApi = {
  getSnapshot: () => ipcRenderer.invoke('buttons:get'),
  add: (draft) => ipcRenderer.invoke('buttons:add', draft),
  update: (id, draft) => ipcRenderer.invoke('buttons:update', id, draft),
  remove: (id) => ipcRenderer.invoke('buttons:remove', id),
  move: (id, direction) => ipcRenderer.invoke('buttons:move', id, direction),
  selectExecutable: () => ipcRenderer.invoke('buttons:select-executable'),
  selectFolder: () => ipcRenderer.invoke('buttons:select-folder'),
  selectIcon: () => ipcRenderer.invoke('buttons:select-icon'),
  onChange: (callback) => {
    const listener = (_event: Electron.IpcRendererEvent, snapshot: ButtonSnapshot): void =>
      callback(snapshot)
    ipcRenderer.on('buttons:changed', listener)
    return () => ipcRenderer.removeListener('buttons:changed', listener)
  }
}
const music = {
  getSnapshot: () => ipcRenderer.invoke('music:get'),
  add: (draft: Parameters<ButtonsApi['add']>[0]) => ipcRenderer.invoke('music:add', draft),
  update: (id: string, draft: Parameters<ButtonsApi['update']>[1]) =>
    ipcRenderer.invoke('music:update', id, draft),
  remove: (id: string) => ipcRenderer.invoke('music:remove', id),
  move: (id: string, direction: 'up' | 'down') => ipcRenderer.invoke('music:move', id, direction),
  selectIcon: () => ipcRenderer.invoke('music:select-icon'),
  onChange: (callback: (snapshot: ButtonSnapshot) => void) => {
    const listener = (_event: Electron.IpcRendererEvent, snapshot: ButtonSnapshot): void =>
      callback(snapshot)
    ipcRenderer.on('music:changed', listener)
    return () => ipcRenderer.removeListener('music:changed', listener)
  }
}
const api = { usb, buttons, music }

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
