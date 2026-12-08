import { useEffect, useState } from 'react'
import type { UsbStatus } from '../../shared/usb'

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
      <h1>USB Deck</h1>
      <p>Ứng dụng Windows đã sẵn sàng</p>
      <p className="connection-status" role="status">
        {label}
      </p>
      {status.message && <p>{status.message}</p>}
    </main>
  )
}

export default App
