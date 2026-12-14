import { api, ApiError } from '../../api/client'

export interface ChatEvent {
  eventId: string
  type: string
  occurredAt: string
  payload: unknown
}

/** Owns one read-only socket. HTTP remains the authority for persistence and recovery. */
export class Realtime {
  private socket?: WebSocket
  private retry?: ReturnType<typeof setTimeout>
  private watchdog?: ReturnType<typeof setInterval>
  private stopped = true
  private attempt = 0
  private lastSeen = Date.now()
  private generation = 0
  private connecting = false
  constructor(
    private event: (event: ChatEvent) => void,
    private connected: () => Promise<void>,
    private status: (status: string) => void,
    private denied: (code: number) => void,
  ) {}

  start() {
    this.stopped = false
    window.addEventListener('online', this.online)
    this.watchdog = setInterval(() => {
      if (this.socket?.readyState === WebSocket.OPEN && Date.now() - this.lastSeen > 45_000)
        this.socket.close()
    }, 5_000)
    void this.connect()
  }
  stop() {
    this.stopped = true
    this.generation++
    clearTimeout(this.retry)
    clearInterval(this.watchdog)
    window.removeEventListener('online', this.online)
    this.socket?.close(1000)
  }
  private online = () => {
    if (
      !this.stopped &&
      !this.connecting &&
      (!this.socket || this.socket.readyState === WebSocket.CLOSED)
    ) {
      clearTimeout(this.retry)
      this.attempt = 0
      void this.connect()
    }
  }
  private again() {
    if (this.stopped) return
    this.status('连接中断，正在重连')
    const delay = Math.min(30_000, 1000 * 2 ** Math.min(this.attempt++, 5)) + Math.random() * 500
    this.retry = setTimeout(() => void this.connect(), delay)
  }
  private async connect() {
    if (this.stopped || this.connecting) return
    this.connecting = true
    const generation = this.generation
    this.status('正在连接')
    try {
      const ticket = await api.socketTicket()
      if (this.stopped || generation !== this.generation) return
      const url = new URL(ticket.webSocketPath, location.href)
      url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
      url.searchParams.set('ticket', ticket.ticket)
      const socket = new WebSocket(url, 'campus-chat.v1')
      this.socket = socket
      const active = () => !this.stopped && generation === this.generation && this.socket === socket
      socket.onmessage = (frame) => {
        if (!active()) return
        this.lastSeen = Date.now()
        try {
          this.event(JSON.parse(frame.data) as ChatEvent)
        } catch {
          /* malformed event is repaired by HTTP */
        }
      }
      socket.onopen = async () => {
        if (!active()) return
        this.attempt = 0
        this.lastSeen = Date.now()
        this.status('正在补齐消息')
        try {
          await this.connected()
          if (active() && socket.readyState === WebSocket.OPEN) this.status('已连接')
        } catch (error) {
          if (!active()) return
          if (error instanceof ApiError && [401, 403].includes(error.status)) {
            this.stop()
            this.denied(error.status)
          } else socket.close()
        }
      }
      socket.onclose = (event) => {
        if (!active()) return
        if ([1008, 4401, 4403].includes(event.code)) {
          this.stop()
          this.status(event.code === 1008 ? '连接协议错误，请刷新重试' : '账号会话不可用')
          if (event.code !== 1008) this.denied(event.code === 4401 ? 401 : 403)
        } else this.again()
      }
    } catch (error) {
      if (this.stopped || generation !== this.generation) return
      if (error instanceof ApiError && [401, 403].includes(error.status)) {
        this.stop()
        this.denied(error.status)
      } else this.again()
    } finally {
      this.connecting = false
    }
  }
}
