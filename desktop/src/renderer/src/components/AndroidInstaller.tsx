import { useEffect, useRef, useState } from 'react'
import { Check, Download, ExternalLink, LoaderCircle, RefreshCw, Smartphone, X } from 'lucide-react'
import type { AndroidInstallSnapshot } from '../../../shared/android-installer'
import type { ApiResult } from '../../../shared/buttons'
import type { UsbStatus } from '../../../shared/usb'
import FieldSelect from './FieldSelect'

const initial: AndroidInstallSnapshot = {
  phase: 'idle',
  busy: false,
  adbAvailable: false,
  apk: null,
  devices: [],
  selectedSerial: null,
  installed: false,
  usbReady: false,
  message: 'Cắm điện thoại qua cáp USB dữ liệu để cài ứng dụng.'
}
const deviceLabel = (state: string): string =>
  ({ device: 'Đã cấp quyền', unauthorized: 'Chưa cấp quyền', offline: 'Offline' })[state] || state

export default function AndroidInstaller({
  usbStatus
}: {
  usbStatus: UsbStatus
}): React.JSX.Element {
  const [state, setState] = useState(initial)
  const [open, setOpen] = useState(false)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const dialog = useRef<HTMLDialogElement>(null)
  const trigger = useRef<HTMLButtonElement>(null)
  const mounted = useRef(true)
  const requestPending = useRef(false)
  useEffect(() => {
    mounted.current = true
    let received = false
    const unsubscribe = window.api.androidInstaller.onChange((next) => {
      received = true
      if (mounted.current) setState(next)
    })
    void window.api.androidInstaller.getSnapshot().then(
      (value) => {
        if (mounted.current && !received) setState(value)
      },
      () => {}
    )
    return () => {
      mounted.current = false
      unsubscribe()
    }
  }, [])
  useEffect(() => {
    if (open && !dialog.current?.open) dialog.current?.showModal()
    else if (!open && dialog.current?.open) dialog.current.close()
  }, [open])
  async function act(action: () => Promise<ApiResult<AndroidInstallSnapshot>>): Promise<void> {
    if (requestPending.current || state.busy) return
    requestPending.current = true
    setPending(true)
    setError('')
    try {
      const result = await action()
      if (mounted.current) {
        if (result.ok) setState(result.value)
        else setError(result.error)
      }
    } catch {
      if (mounted.current) setError('Không nhận được phản hồi từ app Windows. Hãy thử lại.')
    } finally {
      requestPending.current = false
      if (mounted.current) setPending(false)
    }
  }
  const busy = pending || state.busy
  const selected = state.devices.find((device) => device.serial === state.selectedSerial)
  const ready = selected?.state === 'device' && state.adbAvailable && !!state.apk
  // The existing protocol identifies a connection, not an ADB serial. Only attribute it
  // to this device when it is the sole USB phone in the inspected list.
  const connected = state.usbReady && state.devices.length === 1 && usbStatus.state === 'connected'
  const close = (): void => {
    if (!busy) {
      setOpen(false)
      dialog.current?.close()
      trigger.current?.focus()
    }
  }
  return (
    <>
      <button
        ref={trigger}
        className="android-install-trigger"
        aria-label="Cài app Android qua USB"
        title="Cài app Android qua USB"
        onClick={() => {
          setOpen(true)
          void act(() => window.api.androidInstaller.inspect())
        }}
      >
        {state.busy ? (
          <LoaderCircle size={16} className="installer-spinner" />
        ) : (
          <Smartphone size={16} />
        )}
        <span>Cài app Android qua USB</span>
      </button>
      <dialog
        ref={dialog}
        className="android-install-dialog"
        aria-labelledby="android-install-title"
        onCancel={(event) => {
          event.preventDefault()
          close()
        }}
        onClose={() => setOpen(false)}
      >
        <header className="installer-heading">
          <div>
            <h2 id="android-install-title">Cài app Android qua USB</h2>
            <p>
              {state.apk
                ? `USB Deck ${state.apk.versionName} · ${state.apk.debug ? 'APK debug' : 'APK đã ký'} · Android 8.0+`
                : 'APK đi kèm bộ cài Windows'}
            </p>
          </div>
          <button onClick={close} disabled={busy} aria-label="Đóng cài đặt Android">
            <X size={18} />
          </button>
        </header>
        <p className="installer-instructions">
          Cắm cáp có truyền dữ liệu, mở khóa điện thoại và bật <strong>USB debugging</strong>. Xác
          nhận <strong>“Cho phép gỡ lỗi USB”</strong> nếu Android hỏi.
        </p>
        <div className="installer-device">
          <label htmlFor="android-install-device">Điện thoại USB</label>
          <FieldSelect
            id="android-install-device"
            label="Điện thoại USB"
            value={state.selectedSerial || ''}
            options={state.devices.map((device) => ({
              value: device.serial,
              label: `${device.name} · ${deviceLabel(device.state)} · ${device.serial}`
            }))}
            placeholder={state.devices.length ? 'Chọn điện thoại để cài' : 'Chưa tìm thấy thiết bị'}
            disabled={busy || !state.devices.length}
            onChange={(serial) => {
              void act(() => window.api.androidInstaller.selectDevice(serial))
            }}
          />
        </div>
        <section className="installer-feedback" aria-live="polite" aria-busy={busy}>
          <ol className="installer-checkpoints">
            {[
              [state.installed, 'Đã cài app', 'Cài / cập nhật'],
              [state.usbReady, 'Đã thiết lập USB', 'Thiết lập USB'],
              [connected, 'Đã kết nối', 'Kết nối trong app']
            ].map(([done, complete, waiting], index) => (
              <li key={index} className={done ? 'done' : ''}>
                <Check size={14} aria-hidden="true" />
                <span>{done ? complete : waiting}</span>
              </li>
            ))}
          </ol>
          {busy && <progress aria-label={state.message} />}
          {!error && !state.error && <p role="status">{state.message}</p>}
          {(error || state.error) && (
            <p className="installer-error" role="alert">
              {error || state.error}
            </p>
          )}
          {!state.adbAvailable && !busy && !state.error?.includes('Platform-Tools') && (
            <p>
              Thiếu ADB? Tải Platform-Tools chính thức từ Google, giải nén cả thư mục rồi chọn{' '}
              <strong>adb.exe</strong>.
            </p>
          )}
        </section>
        <footer className="installer-actions">
          <div className="installer-main-actions">
            {state.installed && state.usbReady ? (
              <>
                <button
                  className="primary"
                  disabled={busy || !ready}
                  onClick={() => {
                    void act(() => window.api.androidInstaller.launch(state.selectedSerial!))
                  }}
                >
                  <Smartphone size={16} />
                  Mở app Android
                </button>
                <button
                  disabled={busy || !ready}
                  onClick={() => {
                    void act(() => window.api.androidInstaller.install(state.selectedSerial!))
                  }}
                >
                  Cài / cập nhật lại
                </button>
              </>
            ) : state.installed ? (
              <button
                className="primary"
                disabled={busy || !ready}
                onClick={() => {
                  void act(() => window.api.androidInstaller.setupUsb(state.selectedSerial!))
                }}
              >
                Thiết lập USB lại
              </button>
            ) : (
              <button
                className="primary"
                disabled={busy || !ready}
                onClick={() => {
                  void act(() => window.api.androidInstaller.install(state.selectedSerial!))
                }}
              >
                <Download size={16} />
                {state.phase === 'installing' ? 'Đang cài…' : 'Cài / Cập nhật'}
              </button>
            )}
          </div>
          <div className="installer-tools">
            <button
              disabled={busy}
              onClick={() => {
                void act(() => window.api.androidInstaller.inspect())
              }}
            >
              <RefreshCw size={14} />
              Kiểm tra lại
            </button>
            <button
              disabled={busy}
              onClick={() => {
                void act(() => window.api.androidInstaller.selectAdb())
              }}
            >
              Chọn adb.exe
            </button>
            <button
              disabled={busy}
              onClick={() => {
                void window.api.androidInstaller.openPlatformTools().then(
                  (result) => {
                    if (!result.ok) setError(result.error)
                  },
                  () => setError('Không mở được trang tải Google.')
                )
              }}
            >
              <ExternalLink size={14} />
              Tải Platform-Tools
            </button>
          </div>
        </footer>
      </dialog>
    </>
  )
}
