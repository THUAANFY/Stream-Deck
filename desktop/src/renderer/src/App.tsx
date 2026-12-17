import { useEffect, useState } from 'react'
import { Cable, CircleAlert, Usb, LayoutGrid, Music2 } from 'lucide-react'
import type { UsbStatus } from '../../shared/usb'
import ButtonManager from './components/ButtonManager'
import AndroidInstaller from './components/AndroidInstaller'

function App(): React.JSX.Element {
  const [status, setStatus] = useState<UsbStatus>({ state: 'waiting' })
  const [tab, setTab] = useState<'buttons' | 'music'>('buttons')

  useEffect(() => {
    let active = true
    let receivedUpdate = false
    const unsubscribe = window.api.usb.onStatus((next) => {
      receivedUpdate = true
      if (active) setStatus(next)
    })
    void window.api.usb.getStatus().then(
      (initial) => {
        if (active && !receivedUpdate) setStatus(initial)
      },
      () => {
        if (active) setStatus({ state: 'error', message: 'Không đọc được trạng thái kết nối.' })
      }
    )
    return () => {
      active = false
      unsubscribe()
    }
  }, [])

  const label = {
    waiting: 'Đang chờ điện thoại',
    connected: 'Đã kết nối',
    error: 'Lỗi kết nối'
  }[status.state]

  return (
    <main className="app-shell">
      <header className="app-header">
        <div className="app-brand">
          <span className="brand-mark" aria-hidden="true">
            <Cable size={23} />
          </span>
          <h1>USB Deck</h1>
        </div>
        <nav className="workspace-tabs" aria-label="Khu vực quản lý" role="tablist">
          {(['buttons', 'music'] as const).map((value, index) => (
            <button
              key={value}
              role="tab"
              aria-selected={tab === value}
              tabIndex={tab === value ? 0 : -1}
              onClick={() => setTab(value)}
              onKeyDown={(event) => {
                if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
                event.preventDefault()
                const next =
                  event.key === 'Home'
                    ? 'buttons'
                    : event.key === 'End'
                      ? 'music'
                      : value === 'buttons'
                        ? 'music'
                        : 'buttons'
                setTab(next)
                const tabs =
                  event.currentTarget.parentElement?.querySelectorAll<HTMLButtonElement>(
                    '[role="tab"]'
                  )
                tabs?.[next === 'buttons' ? 0 : 1]?.focus()
              }}
              id={`workspace-tab-${index}`}
            >
              {value === 'buttons' ? <LayoutGrid size={16} /> : <Music2 size={16} />}
              {value === 'buttons' ? 'Điều khiển nhanh' : 'Nhạc'}
            </button>
          ))}
        </nav>
        <div className="connection-tools">
          <AndroidInstaller usbStatus={status} />
          <p className={`connection-status ${status.state}`} role="status">
            {status.state === 'error' ? <CircleAlert size={17} /> : <Usb size={17} />}
            <span>{label}</span>
          </p>
        </div>
      </header>
      {status.message && (
        <p className="connection-message" role="status">
          {status.message}
        </p>
      )}
      <ButtonManager key={tab} music={tab === 'music'} />
    </main>
  )
}

export default App
