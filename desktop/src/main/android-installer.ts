import { createHash } from 'node:crypto'
import { readFile, stat, writeFile, rename } from 'node:fs/promises'
import { basename, isAbsolute, join } from 'node:path'
import { adbRunner } from './adb-service.ts'
import { ANDROID_APP_ID, ANDROID_SIGNER_SHA256 } from '../shared/android-installer.ts'
import type {
  AndroidInstallSnapshot,
  AndroidApkInfo,
  InstallDevice
} from '../shared/android-installer'

export function androidApkPath(packaged: boolean, appPath: string, resourcesPath: string): string {
  return join(
    packaged ? resourcesPath : join(appPath, 'resources'),
    'android',
    'usb-deck-android.apk'
  )
}
export function parseUsbDevices(output: string): InstallDevice[] {
  const devices = new Map<string, InstallDevice>()
  for (const line of output.split(/\r?\n/)) {
    const [serial, state, ...details] = line.trim().split(/\s+/)
    if (
      !serial ||
      !state ||
      !/^[a-z0-9][a-z0-9._-]{0,199}$/i.test(serial) ||
      serial.startsWith('emulator-') ||
      serial.includes('._adb-tls') ||
      !['device', 'unauthorized', 'offline', 'recovery', 'sideload', 'no'].includes(state)
    )
      continue
    const model = details
      .find((value) => value.startsWith('model:'))
      ?.slice(6)
      .replaceAll('_', ' ')
    devices.set(serial, { serial, state, name: model || serial })
  }
  return [...devices.values()]
}
export function installError(error: unknown): string {
  const message = error instanceof Error ? error.message : String(error)
  const code = message.match(/INSTALL_(?:FAILED|PARSE_FAILED)_[A-Z0-9_]+/)?.[0]
  if (/UPDATE_INCOMPATIBLE|INCONSISTENT_CERTIFICATES|SHARED_USER_INCOMPATIBLE/.test(message))
    return `Xung đột chữ ký (${code || 'certificate mismatch'}). Giữ nguyên app và dữ liệu; cần APK cùng khóa ký với bản đã cài.`
  if (/VERSION_DOWNGRADE/.test(message))
    return 'APK có phiên bản thấp hơn bản trên điện thoại (INSTALL_FAILED_VERSION_DOWNGRADE). Không hạ phiên bản hoặc xóa dữ liệu.'
  if (/INSUFFICIENT_STORAGE/.test(message))
    return 'Điện thoại không đủ dung lượng để cài ứng dụng (INSTALL_FAILED_INSUFFICIENT_STORAGE).'
  if (/USER_RESTRICTED/.test(message))
    return 'Điện thoại đã chặn cài qua USB (INSTALL_FAILED_USER_RESTRICTED). Mở khóa và kiểm tra thông báo/quyền cài USB của thiết bị.'
  if (/OLDER_SDK/.test(message))
    return 'Điện thoại không đáp ứng phiên bản Android tối thiểu của APK (INSTALL_FAILED_OLDER_SDK).'
  if (/unauthorized/i.test(message))
    return 'Điện thoại chưa cấp quyền. Mở khóa và xác nhận “Cho phép gỡ lỗi USB”, rồi kiểm tra lại.'
  if (/offline|device.*not found|no devices/i.test(message))
    return 'Điện thoại đã mất kết nối hoặc đang offline. Kiểm tra cáp rồi kiểm tra lại.'
  if (/timed? ?out|killed|ETIMEDOUT/i.test(message))
    return 'Quá thời gian chờ ADB xác nhận. Kiểm tra màn hình điện thoại trước khi thử lại; chưa xác nhận cài thành công.'
  return code
    ? `Không cài được APK: ${code}. App và dữ liệu hiện có không bị xóa.`
    : message.slice(0, 350)
}

type Run = (executable: string, args: string[], timeoutMs?: number) => Promise<string>
interface Options {
  adbPath: string
  apkPath: string
  settingsPath: string
  run?: Run
  beforeInstall?: () => Promise<void>
}
export class AndroidInstaller {
  private readonly options: Options
  private override: string | null = null
  private active?: Promise<AndroidInstallSnapshot>
  private closed = false
  private readonly listeners = new Set<(snapshot: AndroidInstallSnapshot) => void>()
  private state: AndroidInstallSnapshot = {
    phase: 'idle',
    busy: false,
    adbAvailable: false,
    apk: null,
    devices: [],
    selectedSerial: null,
    installed: false,
    usbReady: false,
    message: 'Cắm cáp USB dữ liệu, mở khóa điện thoại và bật USB debugging.'
  }
  constructor(options: Options) {
    this.options = options
  }
  async load(): Promise<void> {
    try {
      const value = JSON.parse(await readFile(this.options.settingsPath, 'utf8'))
      if (
        typeof value.adbPath === 'string' &&
        isAbsolute(value.adbPath) &&
        basename(value.adbPath).toLowerCase() === 'adb.exe'
      )
        this.override = value.adbPath
    } catch {
      /* Missing/invalid optional setting never replaces the bundled ADB. */
    }
  }
  snapshot(): AndroidInstallSnapshot {
    return structuredClone(this.state)
  }
  get busy(): boolean {
    return this.state.busy
  }
  get selectedSerial(): string | null {
    return this.state.selectedSerial
  }
  subscribe(listener: (snapshot: AndroidInstallSnapshot) => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }
  private update(patch: Partial<AndroidInstallSnapshot>): void {
    this.state = { ...this.state, ...patch }
    for (const listener of this.listeners) {
      try {
        listener(this.snapshot())
      } catch {
        console.warn('[USB Deck Android] subscriber failed')
      }
    }
  }
  private async executable(): Promise<string> {
    for (const path of [this.override, this.options.adbPath]) {
      if (path)
        try {
          if ((await stat(path)).isFile()) return path
        } catch {
          /* Try bundled copy. */
        }
    }
    this.update({ adbAvailable: false })
    throw new Error(
      'Không tìm thấy ADB. Tải Android SDK Platform-Tools từ Google, giải nén đầy đủ rồi chọn adb.exe.'
    )
  }
  async runAdb(args: string[], timeoutMs = 5000): Promise<string> {
    const path = await this.executable()
    return this.options.run
      ? this.options.run(path, args, timeoutMs)
      : adbRunner(path, timeoutMs)(args)
  }
  private async bundle(): Promise<AndroidApkInfo> {
    try {
      const metadata = JSON.parse(
        await readFile(join(this.options.apkPath, '..', 'bundle.json'), 'utf8')
      )
      if (
        metadata.applicationId !== ANDROID_APP_ID ||
        metadata.certificateSha256 !== ANDROID_SIGNER_SHA256 ||
        typeof metadata.sha256 !== 'string' ||
        !/^[a-f0-9]{64}$/.test(metadata.sha256) ||
        typeof metadata.versionName !== 'string' ||
        !metadata.versionName ||
        metadata.versionName.length > 40 ||
        !Number.isSafeInteger(metadata.versionCode) ||
        metadata.versionCode < 1 ||
        !Number.isSafeInteger(metadata.minSdk) ||
        metadata.minSdk < 26 ||
        typeof metadata.debug !== 'boolean'
      )
        throw new Error()
      const file = await stat(this.options.apkPath)
      if (!file.isFile() || file.size > 128 * 1024 * 1024) throw new Error()
      const hash = createHash('sha256')
        .update(await readFile(this.options.apkPath))
        .digest('hex')
      if (hash !== metadata.sha256) throw new Error()
      return {
        versionName: metadata.versionName,
        versionCode: metadata.versionCode,
        minSdk: metadata.minSdk,
        debug: metadata.debug
      }
    } catch {
      this.update({ apk: null })
      throw new Error(
        'APK đi kèm bị thiếu hoặc không hợp lệ. Cài lại bộ Windows có APK đúng chữ ký; không thay đổi app trên điện thoại.'
      )
    }
  }
  private async devices(): Promise<InstallDevice[]> {
    await this.runAdb(['start-server'])
    const devices = parseUsbDevices(await this.runAdb(['devices', '-l']))
    const previous = this.state.selectedSerial
    const selectedSerial = devices.some((device) => device.serial === previous)
      ? previous
      : devices.length === 1
        ? devices[0].serial
        : null
    this.update({
      adbAvailable: true,
      devices,
      selectedSerial,
      ...(selectedSerial !== previous ? { installed: false, usbReady: false } : {})
    })
    return devices
  }
  private async authorized(serial: unknown): Promise<string> {
    if (typeof serial !== 'string' || !/^[a-z0-9][a-z0-9._-]{0,199}$/i.test(serial))
      throw new Error('Chọn điện thoại USB hợp lệ trước khi cài.')
    const devices = await this.devices()
    const device = devices.find((value) => value.serial === serial)
    if (!device) throw new Error('Không còn thấy điện thoại đã chọn. Cắm cáp và kiểm tra lại.')
    if (device.state === 'unauthorized')
      throw new Error('Điện thoại unauthorized. Mở khóa và cho phép gỡ lỗi USB.')
    if (device.state !== 'device')
      throw new Error(`Điện thoại ${device.state}; chưa thể cài ứng dụng.`)
    if (this.state.selectedSerial !== serial)
      this.update({ selectedSerial: serial, installed: false, usbReady: false })
    return serial
  }
  private operation(action: () => Promise<void>): Promise<AndroidInstallSnapshot> {
    if (this.closed) return Promise.reject(new Error('Ứng dụng đang đóng.'))
    if (this.busy) return Promise.reject(new Error('Đang có thao tác Android. Vui lòng chờ.'))
    this.update({ busy: true, error: undefined })
    const task = (async () => {
      try {
        await action()
      } catch (error) {
        this.update({ phase: 'error', error: installError(error) })
        throw new Error(installError(error))
      } finally {
        this.update({ busy: false })
        this.active = undefined
      }
      return this.snapshot()
    })()
    this.active = task
    return task
  }
  inspect(): Promise<AndroidInstallSnapshot> {
    if (this.busy) return Promise.resolve(this.snapshot())
    return this.operation(async () => {
      this.update({ phase: 'checking', message: 'Đang kiểm tra APK và điện thoại USB…' })
      const apk = await this.bundle()
      this.update({ apk })
      const devices = await this.devices()
      const selected = devices.find((device) => device.serial === this.state.selectedSerial)
      const message = !devices.length
        ? 'Chưa thấy điện thoại USB. Kiểm tra cáp dữ liệu, mở khóa và bật USB debugging.'
        : devices.length > 1 && !selected
          ? 'Có nhiều điện thoại USB. Chọn đúng thiết bị trước khi cài.'
          : selected?.state === 'unauthorized'
            ? 'Mở khóa điện thoại và xác nhận “Cho phép gỡ lỗi USB”, rồi kiểm tra lại.'
            : selected?.state !== 'device'
              ? `Điện thoại đang ${selected?.state || 'chưa sẵn sàng'}. Kiểm tra lại kết nối USB.`
              : 'Điện thoại đã cấp quyền. Có thể cài hoặc cập nhật app Android.'
      this.update({
        phase: this.state.installed && this.state.usbReady ? 'complete' : 'ready',
        message
      })
    })
  }
  selectDevice(serial: unknown): Promise<AndroidInstallSnapshot> {
    return this.operation(async () => {
      if (
        typeof serial !== 'string' ||
        !this.state.devices.some((device) => device.serial === serial)
      )
        throw new Error('Thiết bị không có trong danh sách. Hãy kiểm tra lại.')
      if (serial !== this.state.selectedSerial)
        this.update({
          selectedSerial: serial,
          installed: false,
          usbReady: false,
          phase: 'ready',
          message: 'Đã chọn điện thoại. Kiểm tra trạng thái cấp quyền trước khi cài.'
        })
    })
  }
  install(serial: unknown): Promise<AndroidInstallSnapshot> {
    return this.operation(async () => {
      this.update({ phase: 'checking', message: 'Đang kiểm tra điện thoại và APK trước khi cài…' })
      await this.options.beforeInstall?.()
      const apk = await this.bundle()
      this.update({ apk })
      const target = await this.authorized(serial)
      this.update({
        installed: false,
        usbReady: false,
        phase: 'installing',
        message: 'Đang cài app Android… Giữ cáp ổn định và xác nhận trên điện thoại nếu được hỏi.'
      })
      const output = await this.runAdb(
        ['-s', target, 'install', '-r', '--no-streaming', this.options.apkPath],
        180000
      )
      if (/Failure\s*\[|INSTALL_(?:FAILED|PARSE_FAILED)_/.test(output)) throw new Error(output)
      if (!/^\s*Success\s*$/m.test(output))
        throw new Error(output.trim() || 'ADB chưa xác nhận cài thành công.')
      this.update({ installed: true })
      await this.reverse(target)
    })
  }
  private async reverse(serial: string): Promise<void> {
    this.update({
      phase: 'setting-usb',
      usbReady: false,
      message: 'Đã cài app. Đang thiết lập USB…'
    })
    await this.runAdb(['-s', serial, 'reverse', 'tcp:8765', 'tcp:8765'])
    const mappings = await this.runAdb(['-s', serial, 'reverse', '--list'])
    if (
      !mappings.split(/\r?\n/).some((line) => {
        const parts = line.trim().split(/\s+/)
        return parts.at(-2) === 'tcp:8765' && parts.at(-1) === 'tcp:8765'
      })
    )
      throw new Error('Đã cài app nhưng chưa xác nhận được thiết lập USB. Bấm “Thiết lập USB lại”.')
    this.update({
      usbReady: true,
      phase: 'complete',
      message: 'Đã cài app và thiết lập USB. Mở USB Deck trên điện thoại rồi bấm “Kết nối USB”.'
    })
  }
  setupUsb(serial: unknown): Promise<AndroidInstallSnapshot> {
    return this.operation(async () => {
      const target = await this.authorized(serial)
      await this.reverse(target)
    })
  }
  launch(serial: unknown): Promise<AndroidInstallSnapshot> {
    return this.operation(async () => {
      const target = await this.authorized(serial)
      const output = await this.runAdb(
        ['-s', target, 'shell', 'am', 'start', '-W', '-n', `${ANDROID_APP_ID}/.MainActivity`],
        15000
      )
      if (/Error:|Exception|unable to resolve/i.test(output))
        throw new Error('Không mở được USB Deck trên điện thoại. Hãy mở app từ màn hình ứng dụng.')
      this.update({ message: 'Đã yêu cầu mở app Android. Bấm “Kết nối USB” trên điện thoại.' })
    })
  }
  selectAdb(path: string): Promise<AndroidInstallSnapshot> {
    return this.operation(async () => {
      if (
        !isAbsolute(path) ||
        basename(path).toLowerCase() !== 'adb.exe' ||
        !(await stat(path)).isFile()
      )
        throw new Error('Chọn đúng adb.exe trong thư mục Platform-Tools đã giải nén.')
      const output = this.options.run
        ? await this.options.run(path, ['version'], 5000)
        : await adbRunner(path)(['version'])
      if (!/Android Debug Bridge version/i.test(output))
        throw new Error('File đã chọn không phải Android SDK Platform-Tools adb.exe hợp lệ.')
      const temporary = this.options.settingsPath + '.tmp'
      await writeFile(temporary, JSON.stringify({ adbPath: path }) + '\n', 'utf8')
      await rename(temporary, this.options.settingsPath)
      this.override = path
      this.update({
        adbAvailable: true,
        phase: 'ready',
        message: 'Đã chọn ADB. Bấm “Kiểm tra lại” để tìm điện thoại.'
      })
    })
  }
  async close(): Promise<void> {
    this.closed = true
    await this.active?.catch(() => {})
    this.listeners.clear()
  }
}
