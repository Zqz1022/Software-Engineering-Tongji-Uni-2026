import { afterEach, expect, it, vi } from 'vitest'
import { api } from '../../api/client'
import { Realtime } from './realtime'

class Socket {
  static OPEN = 1
  static CLOSED = 3
  static instances: Socket[] = []
  readyState = 1
  onopen?: () => Promise<void>
  onmessage?: (data: { data: string }) => void
  onclose?: (data: { code: number }) => void
  constructor() {
    Socket.instances.push(this)
  }
  close() {
    this.readyState = 3
  }
}
afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  Socket.instances = []
})
it('退出后旧连接的消息和open回调不进入新账号', async () => {
  vi.stubGlobal('WebSocket', Socket)
  vi.spyOn(api, 'socketTicket').mockResolvedValue({
    ticket: 'test',
    expiresAt: '',
    webSocketPath: '/api/v1/chat/events',
  })
  const event = vi.fn(),
    connected = vi.fn().mockResolvedValue(undefined),
    status = vi.fn(),
    denied = vi.fn()
  const realtime = new Realtime(event, connected, status, denied)
  realtime.start()
  for (let i = 0; i < 5; i++) await Promise.resolve()
  const socket = Socket.instances[0]!
  realtime.stop()
  status.mockClear()
  socket.onmessage!({
    data: JSON.stringify({ type: 'message.created', payload: { body: '旧私聊' } }),
  })
  await socket.onopen!()
  socket.onclose!({ code: 4401 })
  expect(event).not.toHaveBeenCalled()
  expect(connected).not.toHaveBeenCalled()
  expect(status).not.toHaveBeenCalled()
  expect(denied).not.toHaveBeenCalled()
})
