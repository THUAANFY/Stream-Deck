import { execFile, spawn } from 'node:child_process'
import { join } from 'node:path'

export interface AdbStatus {
  state: 'waiting' | 'ready' | 'unauthorized' | 'offline' | 'multiple' | 'error'
  message: string
}

type RunAdb = (args: string[]) => Promise<string>

export function adbExecutablePath(
  packaged: boolean,
  appPath: string,
  resourcesPath: string
): string {
  return join(packaged ? resourcesPath : join(appPath, 'resources'), 'platform-tools', 'adb.exe')
}

export function adbRunner(executable: string, timeoutMs = 5000): RunAdb {
  return (args) => {
    // The daemon must not inherit execFile's capture pipes. On Windows those handles
    // can keep startup pending until its timeout, disrupting the newly opened tunnel.
    if (args.length === 1 && args[0] === 'start-server')
      return new Promise((resolve, reject) => {
        const child = spawn(executable, args, {
          windowsHide: true,
          shell: false,
          detached: true,
          stdio: 'ignore'
        })
        const timer = setTimeout(() => {
          child.kill()
          reject(new Error('ADB startup timeout'))
        }, 8000)
        child.once('error', (error) => {
          clearTimeout(timer)
          reject(error)
        })
        child.once('exit', (code) => {
          clearTimeout(timer)
          if (code === 0) resolve('')
          else reject(new Error(`ADB startup failed (${code})`))
        })
      })
    return new Promise((resolve, reject) => {
      execFile(
        executable,
        args,
        { windowsHide: true, shell: false, timeout: timeoutMs, maxBuffer: 128 * 1024 },
        (error, stdout, stderr) => {
          if (error)
            reject(
              new Error(
                `${error.killed ? 'ADB timeout: ' : ''}${error.message}\n${stdout}\n${stderr}`
              )
            )
          else resolve(stdout)
        }
      )
    })
  }
}

/** USB-only selection via -d; never reset the shared ADB server or unrelated mappings. */
export class AdbService {
  private stopped = false
  private timer?: ReturnType<typeof setTimeout>
  private inFlight?: Promise<void>
  private lastStatus = ''
  private readonly run: RunAdb
  private readonly publish: (status: AdbStatus) => void
  private readonly options: { selectedSerial?: () => string | null; paused?: () => boolean }

  constructor(
    run: RunAdb,
    publish: (status: AdbStatus) => void,
    options: { selectedSerial?: () => string | null; paused?: () => boolean } = {}
  ) {
    this.run = run
    this.publish = publish
    this.options = options
  }

  start(): void {
    if (this.timer || this.inFlight || this.stopped) return
    const poll = async (): Promise<void> => {
      await this.refresh()
      if (!this.stopped)
        this.timer = setTimeout(() => {
          this.timer = undefined
          void poll()
        }, 1000)
    }
    void poll()
  }

  refresh(): Promise<void> {
    if (this.stopped) return Promise.resolve()
    if (this.inFlight) return this.inFlight
    this.inFlight = this.scan().finally(() => {
      this.inFlight = undefined
    })
    return this.inFlight
  }

  private status(state: AdbStatus['state'], message: string): void {
    if (this.stopped) return
    const next = JSON.stringify({ state, message })
    if (next === this.lastStatus) return
    this.lastStatus = next
    this.publish({ state, message })
  }

  private async scan(): Promise<void> {
    if (this.options.paused?.()) return
    try {
      await this.run(['start-server'])
      if (this.stopped) return
      const serial =
        this.options.selectedSerial?.() || (await this.run(['-d', 'get-serialno'])).trim()
      if (this.stopped) return
      if (!serial || serial === 'unknown') {
        this.status('waiting', 'Cắm cáp USB dữ liệu và bật USB debugging trên điện thoại.')
        return
      }
      const devices = await this.run(['devices', '-l'])
      if (this.stopped) return
      const device = devices
        .split(/\r?\n/)
        .map((line) => line.trim().split(/\s+/))
        .find((parts) => parts[0] === serial)
      if (device?.[1] === 'unauthorized') {
        this.status('unauthorized', 'Mở khóa điện thoại và chấp nhận cho phép USB debugging.')
        return
      }
      if (device?.[1] !== 'device') {
        this.status('offline', 'Điện thoại chưa sẵn sàng. Kiểm tra cáp và USB debugging.')
        return
      }
      const mappings = await this.run(['-s', serial, 'reverse', '--list'])
      if (this.stopped) return
      const mapped = mappings.split(/\r?\n/).some((line) => {
        const fields = line.trim().split(/\s+/)
        return fields.length === 3 && fields[1] === 'tcp:8765' && fields[2] === 'tcp:8765'
      })
      if (!mapped) {
        await this.run(['-s', serial, 'reverse', 'tcp:8765', 'tcp:8765'])
        if (this.stopped) return
        console.info('[USB Deck USB] Đã tạo kết nối USB cho', serial)
      }
      this.status('ready', 'USB đã sẵn sàng. Bấm “Kết nối USB” trên điện thoại.')
    } catch (error) {
      const message = error instanceof Error ? error.message : ''
      if (/more than one|multiple devices/i.test(message))
        this.status(
          'multiple',
          'Chọn điện thoại trong “Cài app Android qua USB”, hoặc chỉ cắm một điện thoại.'
        )
      else if (/unauthorized/i.test(message))
        this.status('unauthorized', 'Mở khóa điện thoại và chấp nhận cho phép USB debugging.')
      else if (/offline/i.test(message))
        this.status('offline', 'Điện thoại đang offline. Kiểm tra cáp và USB debugging.')
      else if (/no devices|no device|device.*not found/i.test(message))
        this.status('waiting', 'Cắm cáp USB dữ liệu và bật USB debugging trên điện thoại.')
      else {
        if (
          this.lastStatus !==
          JSON.stringify({
            state: 'error',
            message: 'Không khởi tạo được USB. Thử đóng và mở lại USB Deck.'
          })
        )
          console.error('[USB Deck USB]', message.slice(0, 600))
        this.status('error', 'Không khởi tạo được USB. Thử đóng và mở lại USB Deck.')
      }
    }
  }

  async close(): Promise<void> {
    this.stopped = true
    if (this.timer) clearTimeout(this.timer)
    this.timer = undefined
    await this.inFlight
    // Do not kill-server: Android Studio and other apps may be using the same daemon.
  }
}
