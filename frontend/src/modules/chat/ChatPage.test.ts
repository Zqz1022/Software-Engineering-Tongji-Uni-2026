import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useChatStore } from './store'
import { Timeline, type Conversation } from './timeline'
import ChatPage from './ChatPage.vue'

const selection = {
  conversationId: 1,
  senderId: 1001,
  messages: [
    { id: 11, sequence: 1, body: '第一条 <img src=x>', createdAt: '2026-12-21T00:00:00Z' },
    { id: 99, sequence: 80, body: '末条消息', createdAt: '2026-12-21T01:00:00Z' },
  ],
}
const conversation: Conversation = {
  id: 1,
  peer: {
    id: 1001,
    displayName: '同学',
    avatarUrl: null,
    campus: null,
    membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
  },
  lastMessage: null,
  lastSequence: 100,
  readUpToSequence: 0,
  unreadCount: 100,
  canSend: true,
  blockedByMe: false,
  createdAt: '2026-12-21T00:00:00Z',
}
let wrapper: ReturnType<typeof mount>
let chat: ReturnType<typeof useChatStore>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1004, displayName: '举报人', status: 'ACTIVE' }
  chat = useChatStore()
  chat.conversations = [conversation]
  vi.spyOn(chat, 'load').mockResolvedValue()
  vi.spyOn(chat, 'read').mockResolvedValue()
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open(path = '/chat/1?reportId=7#message-11') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/chat/:conversationId?', component: ChatPage }],
  })
  await router.push(path)
  wrapper = mount(ChatPage, {
    global: { plugins: [router], stubs: { UserAvatar: true, ReportButton: true } },
  })
  await flushPromises()
  return router
}

it('renders only all selected messages and does not mark skipped messages as read', async () => {
  const get = vi.spyOn(api, 'getMyReportMessages').mockResolvedValue(selection)
  const state = new Timeline()
  state.seed({
    items: [
      {
        ...selection.messages[1]!,
        id: 100,
        sequence: 100,
        body: '未选中的最新消息',
        conversationId: 1,
        senderId: 1001,
        clientRequestId: 'request',
      },
    ],
    highWatermark: 100,
    hasMore: false,
    nextBeforeSequence: null,
    nextAfterSequence: null,
  })
  chat.timelines.set(1, state)
  const router = await open()
  expect(get).toHaveBeenCalledExactlyOnceWith(7)
  expect(wrapper.findAll('.message-bubble').map((node) => node.text())).toEqual(
    selection.messages.map((m) => m.body),
  )
  expect(wrapper.findAll('.message-row.targeted')).toHaveLength(2)
  expect(wrapper.find('img').exists()).toBe(false)
  expect(chat.read).not.toHaveBeenCalled()
  await router.push('/chat/1')
  await flushPromises()
  expect(wrapper.findAll('.message-bubble').map((node) => node.text())).toEqual([
    '未选中的最新消息',
  ])
  expect(wrapper.find('.focused-notice').exists()).toBe(false)
})

it('clears earlier report messages when the next report is deleted or inaccessible', async () => {
  vi.spyOn(api, 'getMyReportMessages')
    .mockResolvedValueOnce(selection)
    .mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', '举报记录不存在'))
  const router = await open()
  await router.push('/chat/1?reportId=8')
  await flushPromises()
  expect(wrapper.findAll('.message-row')).toHaveLength(0)
  expect(wrapper.get('[role="alert"]').text()).toContain('举报记录不存在')
})

it('rejects a report for another conversation and malformed report addresses', async () => {
  const get = vi
    .spyOn(api, 'getMyReportMessages')
    .mockResolvedValue({ ...selection, conversationId: 2 })
  const router = await open()
  expect(wrapper.findAll('.message-row')).toHaveLength(0)
  expect(wrapper.get('[role="alert"]').text()).toContain('不属于当前会话')
  await router.push('/chat/1?reportId=7&reportId=8')
  await flushPromises()
  expect(get).toHaveBeenCalledTimes(1)
  expect(wrapper.get('[role="alert"]').text()).toContain('地址无效')
})

it('ignores a late selection after switching report links', async () => {
  let resolve!: (value: typeof selection) => void
  vi.spyOn(api, 'getMyReportMessages')
    .mockImplementationOnce(
      () =>
        new Promise((done) => {
          resolve = done
        }),
    )
    .mockResolvedValueOnce({ ...selection, messages: [selection.messages[1]!] })
  const router = await open()
  await router.push('/chat/1?reportId=8')
  await flushPromises()
  resolve(selection)
  await flushPromises()
  expect(wrapper.findAll('.message-bubble').map((node) => node.text())).toEqual(['末条消息'])
})

it('marks visible rows but never advances reads while the document is hidden', async () => {
  const visible = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible')
  const state = new Timeline()
  const message = (sequence: number) => ({
    id: sequence,
    sequence,
    conversationId: 1,
    senderId: 1001,
    body: '消息' + sequence,
    clientRequestId: 'request-' + sequence,
    createdAt: '2026-12-29T00:00:00Z',
  })
  state.seed({
    items: [message(1)],
    highWatermark: 1,
    hasMore: false,
    nextBeforeSequence: null,
    nextAfterSequence: null,
  })
  chat.timelines.set(1, state)
  await open('/chat/1')
  const log = wrapper.get('[role="log"]').element as HTMLElement
  Object.defineProperty(log, 'clientHeight', { value: 300 })
  const bounds = {
    top: 100,
    bottom: 200,
    left: 0,
    right: 300,
    width: 300,
    height: 100,
    x: 0,
    y: 100,
    toJSON() {},
  }
  vi.spyOn(log, 'getBoundingClientRect').mockReturnValue({
    ...bounds,
    top: 0,
    bottom: 300,
    height: 300,
  })
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue(bounds)
  document.dispatchEvent(new Event('visibilitychange'))
  await flushPromises()
  expect(chat.read).toHaveBeenLastCalledWith(1, 1)
  vi.mocked(chat.read).mockClear()
  visible.mockReturnValue('hidden')
  chat.timelines.get(1)!.merge([message(2)])
  await flushPromises()
  expect(chat.read).not.toHaveBeenCalled()
  visible.mockReturnValue('visible')
  document.dispatchEvent(new Event('visibilitychange'))
  await flushPromises()
  expect(chat.read).toHaveBeenLastCalledWith(1, 2)
})
