import { useEffect, useState } from 'react'
import { Cable, CircleAlert, Usb } from 'lucide-react'
import type { UsbStatus } from '../../shared/usb'
import ButtonManager from './components/ButtonManager'

function App(): React.JSX.Element {
  const [status, setStatus] = useState<UsbStatus>({ state: 'waiting' })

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
        <p className={`connection-status ${status.state}`} role="status">
          {status.state === 'error' ? <CircleAlert size={17} /> : <Usb size={17} />}
          <span>{label}</span>
        </p>
      </header>
      {status.message && (
        <p className="connection-message" role="status">
          {status.message}
        </p>
      )}
      <ButtonManager />
    </main>
  )
}

export default App
