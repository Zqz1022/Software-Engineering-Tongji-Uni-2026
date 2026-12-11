import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError } from '../../api/client'
import { useChatStore } from './store'
import type { Conversation, Message } from './timeline'
import type { ChatEvent } from './realtime'
const hooks = vi.hoisted(() => ({ event: undefined as ((e: ChatEvent) => void) | undefined }))
vi.mock('./realtime', () => ({
  Realtime: class {
    constructor(event: (e: ChatEvent) => void) {
      hooks.event = event
    }
    start() {}
    stop() {}
  },
}))
const m = (sequence: number): Message => ({
  id: sequence,
  conversationId: 1,
  sequence,
  senderId: 1001,
  clientRequestId: `00000000-0000-4000-8000-${String(sequence).padStart(12, '0')}`,
  body: `消息${sequence}`,
  createdAt: '2026-12-11T10:00:00Z',
})
const c = (last = 100, read = 0): Conversation => ({
  id: 1,
  peer: {
    id: 1001,
    displayName: '同学',
    avatarUrl: null,
    campus: null,
    membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
  },
  lastMessage: m(last),
  lastSequence: last,
  readUpToSequence: read,
  unreadCount: last - read,
  canSend: true,
  blockedByMe: false,
  createdAt: '2026-12-11T10:00:00Z',
})
function windowOf(from: number, to: number) {
  return {
    items: Array.from({ length: Math.max(0, to - from + 1) }, (_, i) => m(from + i)),
    highWatermark: to,
    hasMore: false,
    nextBeforeSequence: null,
    nextAfterSequence: null,
  }
}
function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((done, fail) => {
    resolve = done
    reject = fail
  })
  return { promise, resolve, reject }
}
const flush = async () => {
  for (let i = 0; i < 12; i++) await Promise.resolve()
}
let store: ReturnType<typeof useChatStore>
beforeEach(() => {
  setActivePinia(createPinia())
  store = useChatStore()
  store.start(1002)
})
afterEach(() => {
  store.stop()
  vi.restoreAllMocks()
})
describe('私聊账号隔离和权威未读水位', () => {
  it('旧账号迟到401也转为过期请求，不按新账号认证失败处理', async () => {
    const response = deferred<Awaited<ReturnType<typeof api.conversations>>>()
    vi.spyOn(api, 'conversations').mockReturnValue(response.promise)
    const recovering = store.recover()
    const rejected = expect(recovering).rejects.toThrow('会话已切换')
    store.stop()
    store.start(1003)
    response.reject(new ApiError(401, 'UNAUTHENTICATED', '旧会话失效'))
    await rejected
    expect(store.error).toBe('')
    expect(store.conversations).toEqual([])
  })
  it('恢复缓冲7先于6重放时，以完整服务端计数修正未读', async () => {
    vi.spyOn(api, 'conversation').mockResolvedValue(c(5))
    const history = vi.spyOn(api, 'messages').mockResolvedValue(windowOf(1, 5))
    await store.load(1)
    vi.spyOn(api, 'conversations').mockResolvedValue({
      items: [c(5)],
      page: 1,
      size: 100,
      total: 1,
    })
    const response = deferred<ReturnType<typeof windowOf>>()
    history.mockReturnValueOnce(response.promise)
    const recovering = store.recover()
    await flush()
    for (const sequence of [7, 6])
      hooks.event!({
        eventId: String(sequence),
        type: 'message.created',
        occurredAt: '',
        payload: m(sequence),
      })
    response.resolve(windowOf(6, 7))
    await recovering
    await flush()
    expect(store.totalUnread).toBe(7)
  })
  it('旧账号详情响应迟到不能进入新账号', async () => {
    const response = deferred<Conversation>()
    vi.spyOn(api, 'conversation').mockReturnValue(response.promise)
    const result = store.load(1)
    store.stop()
    store.start(1003)
    response.resolve(c())
    await expect(result).rejects.toThrow('会话已切换')
    expect(store.conversations).toEqual([])
    expect(store.timelines.size).toBe(0)
  })
  it('旧账号打开会话响应迟到也不能进入新账号', async () => {
    const response = deferred<Conversation>()
    vi.spyOn(api, 'openConversation').mockReturnValue(response.promise)
    const result = store.open(1001)
    store.stop()
    store.start(1003)
    response.resolve(c())
    await expect(result).rejects.toThrow('会话已切换')
    expect(store.conversations).toEqual([])
  })
  it('100条未读只加载最近50条时，跨标签标读20仍保留80条未读', async () => {
    vi.spyOn(api, 'conversation').mockResolvedValueOnce(c()).mockResolvedValueOnce(c(100, 20))
    vi.spyOn(api, 'messages').mockResolvedValue(windowOf(51, 100))
    await store.load(1)
    hooks.event!({
      eventId: 'read',
      type: 'read.updated',
      occurredAt: '',
      payload: { conversationId: 1, readUpToSequence: 20, unreadCount: 80 },
    })
    await flush()
    expect(store.totalUnread).toBe(80)
    expect(store.conversations[0]!.readUpToSequence).toBe(20)
  })
  it('列表快照后的新消息即使被历史先补齐，缓冲重放仍计入未读', async () => {
    vi.spyOn(api, 'conversation').mockResolvedValue(c(5))
    const history = vi.spyOn(api, 'messages').mockResolvedValue(windowOf(1, 5))
    await store.load(1)
    vi.spyOn(api, 'conversations').mockResolvedValue({
      items: [c(5)],
      page: 1,
      size: 100,
      total: 1,
    })
    const response = deferred<ReturnType<typeof windowOf>>()
    history.mockReturnValueOnce(response.promise)
    const recovering = store.recover()
    await flush()
    hooks.event!({ eventId: 'six', type: 'message.created', occurredAt: '', payload: m(6) })
    response.resolve(windowOf(6, 6))
    await recovering
    expect(store.totalUnread).toBe(6)
    expect(store.timelines.get(1)!.messages).toHaveLength(6)
  })
  it('早于本地最新窗口的重复推送不重复计数', async () => {
    vi.spyOn(api, 'conversation').mockResolvedValue(c())
    vi.spyOn(api, 'messages').mockResolvedValue(windowOf(51, 100))
    await store.load(1)
    hooks.event!({ eventId: 'old', type: 'message.created', occurredAt: '', payload: m(1) })
    expect(store.totalUnread).toBe(100)
  })
  it('已读HTTP响应在新消息之后到达，仍保留新消息未读', async () => {
    vi.spyOn(api, 'conversation').mockResolvedValue(c(30))
    vi.spyOn(api, 'messages').mockResolvedValue(windowOf(1, 30))
    await store.load(1)
    const response = deferred<Conversation>()
    vi.spyOn(api, 'markRead').mockReturnValue(response.promise)
    const reading = store.read(1, 20)
    hooks.event!({ eventId: 'new', type: 'message.created', occurredAt: '', payload: m(31) })
    response.resolve(c(30, 20))
    await reading
    expect(store.totalUnread).toBe(11)
    expect(store.conversations[0]!.lastSequence).toBe(31)
  })
})
