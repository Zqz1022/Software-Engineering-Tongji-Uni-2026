import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { api } from '../../api/client'
import { useChatStore } from './store'
import type { ChatEvent } from './realtime'
import type { Conversation, Message } from './timeline'

const hooks = vi.hoisted(() => ({ event: undefined as ((event: ChatEvent) => void) | undefined }))
vi.mock('./realtime', () => ({
  Realtime: class {
    constructor(event: (event: ChatEvent) => void) {
      hooks.event = event
    }
    start() {}
    stop() {}
  },
}))
const conversation: Conversation = {
  id: 1,
  peer: {
    id: 1002,
    displayName: '同学',
    avatarUrl: null,
    campus: null,
    membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
  },
  lastMessage: null,
  lastSequence: 0,
  readUpToSequence: 0,
  unreadCount: 0,
  canSend: true,
  blockedByMe: false,
  createdAt: '2026-12-29T00:00:00Z',
}
const message = (key: string, body = '原文 😀\n第二行'): Message => ({
  id: 1,
  sequence: 1,
  conversationId: 1,
  senderId: 1001,
  clientRequestId: key,
  body,
  createdAt: '2026-12-29T00:00:00Z',
})
async function settle() {
  for (let i = 0; i < 20; i++) await Promise.resolve()
}
let chat: ReturnType<typeof useChatStore>
beforeEach(() => {
  setActivePinia(createPinia())
  chat = useChatStore()
  chat.start(1001)
  chat.conversations = [{ ...conversation }]
  vi.spyOn(api, 'conversation').mockResolvedValue({ ...conversation, lastSequence: 1 })
})
afterEach(() => {
  chat.stop()
  vi.restoreAllMocks()
})

it('keeps the original key, conversation and exact body across failure and retries', async () => {
  const send = vi
    .spyOn(api, 'sendMessage')
    .mockRejectedValueOnce(new Error('网络中断'))
    .mockImplementationOnce(async (_id, input) => message(input.clientRequestId, input.body))
  const key = chat.enqueue(1, '原文 😀\n第二行')
  await settle()
  expect(chat.pending[0]).toMatchObject({ key, status: 'failed', error: '网络中断' })
  await chat.retryPending(key)
  expect(send.mock.calls).toEqual([
    [1, { clientRequestId: key, body: '原文 😀\n第二行' }],
    [1, { clientRequestId: key, body: '原文 😀\n第二行' }],
  ])
  expect(chat.pending).toEqual([])
})
it('coalesces concurrent retry clicks into one request', async () => {
  let resolve!: (value: Message) => void
  const send = vi.spyOn(api, 'sendMessage').mockReturnValue(
    new Promise((done) => {
      resolve = done
    }),
  )
  const key = chat.enqueue(1, '原文 😀\n第二行')
  const first = chat.retryPending(key)
  const second = chat.retryPending(key)
  expect(send).toHaveBeenCalledOnce()
  resolve(message(key))
  await Promise.all([first, second])
  expect(chat.pending).toEqual([])
})
it('clears queues on account change and ignores a late failure', async () => {
  let reject!: (cause: Error) => void
  vi.spyOn(api, 'sendMessage')
    .mockReturnValueOnce(
      new Promise((_done, fail) => {
        reject = fail
      }),
    )
    .mockRejectedValueOnce(new Error('新账号失败'))
  const old = chat.enqueue(1, '旧账号私密内容')
  chat.start(1003)
  expect(chat.pending).toEqual([])
  const current = chat.enqueue(1, '新账号内容')
  reject(new Error('旧账号迟到失败'))
  await settle()
  expect(chat.pending).toHaveLength(1)
  expect(chat.pending[0]).toMatchObject({ key: current, body: '新账号内容', error: '新账号失败' })
  await chat.retryPending(old)
  expect(api.sendMessage).toHaveBeenCalledTimes(2)
  chat.stop()
  expect(chat.pending).toEqual([])
})
it('accepts a committed WebSocket message before the failed HTTP acknowledgement', async () => {
  let reject!: (cause: Error) => void
  vi.spyOn(api, 'sendMessage').mockReturnValue(
    new Promise((_done, fail) => {
      reject = fail
    }),
  )
  const key = chat.enqueue(1, '原文 😀\n第二行')
  hooks.event!({
    type: 'message.created',
    eventId: 'event',
    occurredAt: '2026-12-29T00:00:00Z',
    payload: message(key),
  })
  expect(chat.pending).toEqual([])
  reject(new Error('确认丢失'))
  await settle()
  expect(chat.pending).toEqual([])
})
it('reconciles a failed item when history proves it was already committed', async () => {
  vi.spyOn(api, 'sendMessage').mockRejectedValue(new Error('确认丢失'))
  const key = chat.enqueue(1, '原文 😀\n第二行')
  await settle()
  vi.spyOn(api, 'messages').mockResolvedValue({
    items: [message(key)],
    highWatermark: 1,
    hasMore: false,
    nextBeforeSequence: null,
    nextAfterSequence: null,
  })
  await chat.load(1)
  expect(chat.pending).toEqual([])
  expect(chat.timelines.get(1)!.displayed()).toHaveLength(1)
  expect(api.sendMessage).toHaveBeenCalledOnce()
})
it('does not remove a queued item for another sender or mismatched body', async () => {
  vi.spyOn(api, 'sendMessage').mockRejectedValue(new Error('发送失败'))
  const key = chat.enqueue(1, '原文 😀\n第二行')
  await settle()
  hooks.event!({
    type: 'message.created',
    eventId: 'other',
    occurredAt: '2026-12-29T00:00:00Z',
    payload: { ...message(key), senderId: 1002 },
  })
  expect(chat.pending).toHaveLength(1)
  hooks.event!({
    type: 'message.created',
    eventId: 'mismatch',
    occurredAt: '2026-12-29T00:00:00Z',
    payload: message(key, '不同正文'),
  })
  expect(chat.pending).toHaveLength(1)
})
