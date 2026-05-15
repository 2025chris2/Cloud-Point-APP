import { APP_CONFIG } from '../config'

let socket: WebSocket | null = null

export function connectTaskWs(onMessage: (data: any) => void) {
  const base = APP_CONFIG.WS_BASE
  if (socket && socket.readyState <= 1) return
  socket = new WebSocket(base)
  socket.onmessage = (event) => {
    try {
      const data = JSON.parse(event.data)
      onMessage(data)
    } catch {
      onMessage(event.data)
    }
  }
}

export function closeTaskWs() {
  if (socket) {
    socket.close()
    socket = null
  }
}
