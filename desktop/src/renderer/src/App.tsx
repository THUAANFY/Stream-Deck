import { useEffect, useState } from 'react'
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
    <main>
      <header className="app-header">
        <div>
          <h1>USB Deck</h1>
          <p>Ứng dụng Windows đã sẵn sàng</p>
        </div>
        <p className="connection-status" role="status">
          {label}
        </p>
      </header>
      {status.message && <p>{status.message}</p>}
      <ButtonManager />
    </main>
  )
}

export default App
