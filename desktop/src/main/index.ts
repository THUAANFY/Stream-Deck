import { app, shell, BrowserWindow, ipcMain } from 'electron'
import { join } from 'path'
import { electronApp, optimizer, is } from '@electron-toolkit/utils'
import icon from '../../resources/icon.png?asset'
import { startUsbServer } from './usb-server'
import type { UsbStatus } from '../shared/usb'
import { VolumeService, volumeHelperPath } from './volume-service'
import { SystemService } from './system-service'
import { SpectrumService } from './spectrum-service'
import { PerformanceService } from './performance-service'
import { pathToFileURL } from 'node:url'
import { ButtonStore } from './button-store'
import { MusicStore } from './music-store'
import { createActionController } from './action-runner'
import { registerButtonIpc } from './button-ipc'
import { IconStore } from './icon-store'
import { createThumbnail } from './native-images'
import { openApplicationShortcut } from './windows-actions'
import { createOverviewShortcuts } from './overview-shortcuts'
import { AdbService, adbExecutablePath, type AdbStatus } from './adb-service'
import { AndroidInstaller, androidApkPath } from './android-installer'
import { registerAndroidInstallerIpc } from './android-installer-ipc'

let usbStatus: UsbStatus = { state: 'waiting' }
let serverStatus: UsbStatus = { state: 'waiting' }
let adbStatus: AdbStatus | undefined
let adbService: AdbService | undefined
let androidInstaller: AndroidInstaller | undefined
function publishUsbStatus(): void {
  usbStatus =
    serverStatus.state !== 'waiting' || !adbStatus
      ? serverStatus
      : { state: adbStatus.state === 'error' ? 'error' : 'waiting', message: adbStatus.message }
  for (const window of BrowserWindow.getAllWindows()) {
    if (!window.isDestroyed()) window.webContents.send('usb:status', usbStatus)
  }
}
let usbServer: ReturnType<typeof startUsbServer> | undefined
let quitting = false
let volumeService: VolumeService | undefined
let microphoneService: VolumeService | undefined
let systemService: SystemService | undefined
let spectrumService: SpectrumService | undefined
let performanceService: PerformanceService | undefined
let buttonStore: ButtonStore | undefined
let musicStore: MusicStore | undefined
const primaryInstance = app.requestSingleInstanceLock()
if (!primaryInstance) app.quit()
else
  app.on('second-instance', () => {
    const window = BrowserWindow.getAllWindows()[0]
    if (window) {
      if (window.isMinimized()) window.restore()
      window.show()
      window.focus()
    }
  })

function createWindow(): void {
  // Create the browser window.
  const mainWindow = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 480,
    minHeight: 480,
    title: 'USB Deck',
    backgroundColor: '#0B0E0C',
    show: false,
    autoHideMenuBar: true,
    ...(process.platform === 'linux' ? { icon } : {}),
    webPreferences: {
      preload: join(__dirname, '../preload/index.js'),
      sandbox: false
    }
  })

  mainWindow.on('ready-to-show', () => {
    mainWindow.show()
  })

  mainWindow.webContents.setWindowOpenHandler((details) => {
    shell.openExternal(details.url)
    return { action: 'deny' }
  })

  // HMR for renderer base on electron-vite cli.
  // Load the remote URL for development or the local html file for production.
  if (is.dev && process.env['ELECTRON_RENDERER_URL']) {
    mainWindow.loadURL(process.env['ELECTRON_RENDERER_URL'])
  } else {
    mainWindow.loadFile(join(__dirname, '../renderer/index.html'))
  }
}

// This method will be called when Electron has finished
// initialization and is ready to create browser windows.
// Some APIs can only be used after this event occurs.
if (primaryInstance)
  app.whenReady().then(async () => {
    // Set app user model id for windows
    electronApp.setAppUserModelId('com.phi.usbdeck')

    // Default open or close DevTools by F12 in development
    // and ignore CommandOrControl + R in production.
    // see https://github.com/alex8088/electron-toolkit/tree/master/packages/utils
    app.on('browser-window-created', (_, window) => {
      optimizer.watchWindowShortcuts(window)
    })

    ipcMain.handle('usb:get-status', () => usbStatus)
    volumeService = new VolumeService(
      volumeHelperPath(app.isPackaged, app.getAppPath(), process.resourcesPath)
    )
    systemService = new SystemService(
      volumeHelperPath(app.isPackaged, app.getAppPath(), process.resourcesPath)
    )
    microphoneService = new VolumeService(
      volumeHelperPath(app.isPackaged, app.getAppPath(), process.resourcesPath),
      true
    )
    const icons = new IconStore(join(app.getPath('userData'), 'button-icons'), createThumbnail)
    spectrumService = new SpectrumService(
      volumeHelperPath(app.isPackaged, app.getAppPath(), process.resourcesPath)
    )
    performanceService = new PerformanceService(
      volumeHelperPath(app.isPackaged, app.getAppPath(), process.resourcesPath)
    )
    buttonStore = new ButtonStore(join(app.getPath('userData'), 'buttons.json'), icons)
    await buttonStore.load()
    registerButtonIpc(
      buttonStore,
      is.dev && process.env.ELECTRON_RENDERER_URL
        ? process.env.ELECTRON_RENDERER_URL
        : pathToFileURL(join(__dirname, '../renderer/index.html')).href,
      icons
    )
    const musicIcons = new IconStore(join(app.getPath('userData'), 'music-icons'), createThumbnail)
    musicStore = new MusicStore(join(app.getPath('userData'), 'music.json'), musicIcons)
    await musicStore.load()
    registerButtonIpc(
      musicStore,
      is.dev && process.env.ELECTRON_RENDERER_URL
        ? process.env.ELECTRON_RENDERER_URL
        : pathToFileURL(join(__dirname, '../renderer/index.html')).href,
      musicIcons,
      'music'
    )
    const actions = createActionController(
      buttonStore,
      (path) => shell.openPath(path),
      (key, modifiers) => volumeService!.sendShortcut(key, modifiers),
      undefined,
      { openUrl: (url) => shell.openExternal(url), openShortcut: openApplicationShortcut }
    )
    usbServer = startUsbServer(
      (status) => {
        serverStatus = status
        publishUsbStatus()
      },
      undefined,
      volumeService,
      actions,
      systemService,
      createOverviewShortcuts((key, modifiers) => volumeService!.sendShortcut(key, modifiers)),
      createActionController(
        musicStore,
        (path) => shell.openPath(path),
        (key, modifiers) => volumeService!.sendShortcut(key, modifiers),
        undefined,
        { openUrl: (url) => shell.openExternal(url), openShortcut: openApplicationShortcut }
      ),
      spectrumService,
      microphoneService,
      performanceService
    )

    if (process.platform === 'win32') {
      androidInstaller = new AndroidInstaller({
        adbPath: adbExecutablePath(app.isPackaged, app.getAppPath(), process.resourcesPath),
        apkPath: androidApkPath(app.isPackaged, app.getAppPath(), process.resourcesPath),
        settingsPath: join(app.getPath('userData'), 'android-install-settings.json'),
        beforeInstall: async () => {
          await adbService?.refresh()
        }
      })
      await androidInstaller.load()
      registerAndroidInstallerIpc(
        androidInstaller,
        is.dev && process.env.ELECTRON_RENDERER_URL
          ? process.env.ELECTRON_RENDERER_URL
          : pathToFileURL(join(__dirname, '../renderer/index.html')).href
      )
      adbService = new AdbService(
        (args) => androidInstaller!.runAdb(args),
        (status) => {
          adbStatus = status
          publishUsbStatus()
        },
        {
          selectedSerial: () => androidInstaller!.selectedSerial,
          paused: () => androidInstaller!.busy
        }
      )
      adbService.start()
    }

    createWindow()

    app.on('activate', function () {
      // On macOS it's common to re-create a window in the app when the
      // dock icon is clicked and there are no other windows open.
      if (BrowserWindow.getAllWindows().length === 0) createWindow()
    })
  })

// Quit when all windows are closed, except on macOS. There, it's common
// for applications and their menu bar to stay active until the user quits
// explicitly with Cmd + Q.
app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') {
    app.quit()
  }
})

app.on('before-quit', (event) => {
  if (usbServer && !quitting) {
    event.preventDefault()
    quitting = true
    void Promise.all([usbServer.close(), adbService?.close(), androidInstaller?.close()])
      .then(() => spectrumService?.close())
      .then(() => performanceService?.close())
      .then(() => buttonStore?.flush())
      .then(() => musicStore?.flush())
      .then(() => volumeService?.close())
      .then(() => microphoneService?.close())
      .then(() => systemService?.close())
      .finally(() => app.quit())
  }
})

// In this file you can include the rest of your app's specific main process
// code. You can also put them in separate files and require them here.
