import { computed, reactive, ref } from 'vue'
import { defineStore } from 'pinia'
import { api, ApiError } from '../../api/client'
import { Realtime, type ChatEvent } from './realtime'
import { Timeline, type Conversation, type Message } from './timeline'

class StaleChatRequest extends Error {}

export type PendingMessage = {
  key: string
  body: string
  conversation: number
  status: 'sending' | 'failed'
  error: string
}

export const useChatStore = defineStore('chat', () => {
  const conversations = ref<Conversation[]>([])
  const timelines = reactive(new Map<number, Timeline>())
  const connection = ref('正在连接')
  const error = ref('')
  const pending = ref<PendingMessage[]>([])
  const sending = new Map<string, Promise<void>>()
  const totalUnread = computed(() => conversations.value.reduce((n, c) => n + c.unreadCount, 0))
  let realtime: Realtime | undefined
  let polling: ReturnType<typeof setInterval> | undefined
  let owner = 0
  let generation = 0
  let recovery: Promise<void> | undefined
  let buffered: ChatEvent[] = []
  const catchingUp = new Map<number, Promise<void>>()
  const refreshing = new Map<number, Promise<void>>()
  const desiredReads = new Map<number, number>()

  function current(epoch: number) {
    if (epoch !== generation) throw new StaleChatRequest('会话已切换')
  }
  async function checked<T>(epoch: number, request: Promise<T>): Promise<T> {
    try {
      const result = await request
      current(epoch)
      return result
    } catch (failure) {
      current(epoch)
      throw failure
    }
  }
  function denied(code: number) {
    error.value = code === 401 ? '登录已失效，请重新登录。' : '账号暂不可用。'
    if (code === 401) window.location.assign('/login')
  }
  function timeline(id: number) {
    if (!timelines.has(id)) timelines.set(id, new Timeline())
    return timelines.get(id)!
  }
  function confirmPending(messages: Message[]) {
    if (!pending.value.length) return
    pending.value = pending.value.filter(
      (item) =>
        !messages.some(
          (message) =>
            message.senderId === owner &&
            message.conversationId === item.conversation &&
            message.clientRequestId === item.key &&
            message.body === item.body,
        ),
    )
  }
  // Server counts include all history, including records outside the loaded window.
  // Only locally received sequences above that snapshot's watermark are extra.
  function mergeView(server: Conversation): Conversation {
    const previous = conversations.value.find((c) => c.id === server.id)
    const state = timelines.get(server.id)
    if (previous && previous.readUpToSequence > server.readUpToSequence) {
      server.readUpToSequence = previous.readUpToSequence
      server.unreadCount = previous.unreadCount
    } else {
      server.unreadCount +=
        state?.messages.filter(
          (m) =>
            m.sequence > server.lastSequence &&
            m.sequence > server.readUpToSequence &&
            m.senderId !== owner,
        ).length ?? 0
    }
    if (previous && previous.lastSequence > server.lastSequence) {
      server.lastSequence = previous.lastSequence
      server.lastMessage = previous.lastMessage
    }
    const index = conversations.value.findIndex((c) => c.id === server.id)
    if (index < 0) conversations.value.push(server)
    else conversations.value[index] = server
    return server
  }
  function catchUp(id: number): Promise<void> {
    const existing = catchingUp.get(id)
    if (existing) return existing
    const epoch = generation
    const operation = (async () => {
      const state = timeline(id)
      if (!state.initialized) {
        const window = await checked(epoch, api.messages(id))
        current(epoch)
        state.seed(window)
        confirmPending(window.items)
        return
      }
      let window = await checked(epoch, api.messages(id, { afterSequence: state.contiguous }))
      current(epoch)
      const high = window.highWatermark
      state.merge(window.items)
      confirmPending(window.items)
      while (window.hasMore) {
        window = await checked(
          epoch,
          api.messages(id, {
            afterSequence: window.nextAfterSequence!,
            throughSequence: high,
          }),
        )
        current(epoch)
        state.merge(window.items)
        confirmPending(window.items)
      }
    })().finally(() => {
      if (epoch === generation) catchingUp.delete(id)
    })
    catchingUp.set(id, operation)
    return operation
  }
  function refreshConversation(id: number): Promise<void> {
    const existing = refreshing.get(id)
    if (existing) return existing
    const epoch = generation
    const operation = (async () => {
      for (;;) {
        const server = await checked(epoch, api.conversation(id))
        current(epoch)
        const position = server.readUpToSequence
        mergeView(server)
        if (position >= (desiredReads.get(id) ?? 0)) break
      }
    })().finally(() => {
      if (epoch === generation) refreshing.delete(id)
    })
    refreshing.set(id, operation)
    return operation
  }
  function apply(event: ChatEvent) {
    if (event.type === 'message.created') {
      const m = event.payload as Message
      if (!m || !Number.isSafeInteger(m.id) || !Number.isSafeInteger(m.sequence)) return
      const c = conversations.value.find((c) => c.id === m.conversationId)
      if (!c) {
        void recover().catch(handleError)
        return
      }
      const state = timeline(c.id)
      const newer = m.sequence > c.lastSequence
      state.merge([m])
      confirmPending([m])
      if (newer) {
        c.lastSequence = m.sequence
        c.lastMessage = m
      }
      if (newer && m.senderId !== owner && m.sequence > c.readUpToSequence) c.unreadCount++
      // Pushes may be reversed even after history has filled the gap. Reconcile the
      // complete server count; the per-conversation flight coalesces a burst.
      void refreshConversation(c.id).catch(handleError)
      if (m.sequence > state.contiguous) void recover().catch(handleError)
    } else if (event.type === 'read.updated') {
      const p = event.payload as { conversationId: number; readUpToSequence: number }
      const c = conversations.value.find((c) => c.id === p.conversationId)
      if (c && p.readUpToSequence > c.readUpToSequence) {
        desiredReads.set(c.id, Math.max(desiredReads.get(c.id) ?? 0, p.readUpToSequence))
        void refreshConversation(c.id).catch(handleError)
      }
    } else if (event.type === 'conversation.changed') void recover().catch(handleError)
  }
  function handleError(failure: unknown) {
    if (failure instanceof StaleChatRequest) return
    if (failure instanceof ApiError && [401, 403].includes(failure.status)) denied(failure.status)
    else error.value = failure instanceof Error ? failure.message : '消息同步失败，请重试。'
  }
  function recover(): Promise<void> {
    if (recovery) return recovery
    const epoch = generation
    recovery = (async () => {
      const all: Conversation[] = []
      for (let page = 1; ; page++) {
        const result = await checked(epoch, api.conversations(page))
        current(epoch)
        all.push(...result.items)
        if (all.length >= result.total || result.items.length === 0) break
      }
      for (const c of all) mergeView(c)
      for (const c of all) {
        await catchUp(c.id)
        current(epoch)
      }
      error.value = ''
    })().finally(() => {
      if (epoch !== generation) return
      recovery = undefined
      const events = buffered
      buffered = []
      for (const event of events) apply(event)
    })
    return recovery
  }
  function start(userId: number) {
    if (owner === userId) return
    stop()
    owner = userId
    const epoch = generation
    realtime = new Realtime(
      (event) => {
        if (epoch !== generation) return
        if (recovery) buffered.push(event)
        else apply(event)
      },
      recover,
      (status) => {
        if (epoch === generation) connection.value = status
      },
      (code) => {
        if (epoch === generation) denied(code)
      },
    )
    realtime.start()
    polling = setInterval(() => void recover().catch(handleError), 30_000)
  }
  function stop() {
    generation++
    owner = 0
    realtime?.stop()
    clearInterval(polling)
    realtime = undefined
    recovery = undefined
    buffered = []
    catchingUp.clear()
    refreshing.clear()
    desiredReads.clear()
    pending.value = []
    sending.clear()
    conversations.value = []
    timelines.clear()
    error.value = ''
  }
  async function open(target: number) {
    const epoch = generation
    const c = await checked(epoch, api.openConversation(target))
    current(epoch)
    mergeView(c)
    await catchUp(c.id)
    current(epoch)
    return c
  }
  async function load(id: number) {
    const epoch = generation
    await refreshConversation(id)
    current(epoch)
    await catchUp(id)
    current(epoch)
  }
  async function older(id: number) {
    const epoch = generation
    const state = timeline(id)
    if (state.before == null) return
    const window = await checked(epoch, api.messages(id, { beforeSequence: state.before }))
    current(epoch)
    state.merge(window.items)
    confirmPending(window.items)
    state.before = window.nextBeforeSequence
  }
  async function send(id: number, clientRequestId: string, body: string) {
    const epoch = generation
    const saved = await checked(epoch, api.sendMessage(id, { clientRequestId, body }))
    current(epoch)
    const event = {
      type: 'message.created',
      eventId: saved.clientRequestId,
      occurredAt: saved.createdAt,
      payload: saved,
    }
    if (recovery) buffered.push(event)
    else apply(event)
    return saved
  }
  async function read(id: number, sequence: number) {
    const epoch = generation
    const existing = conversations.value.find((c) => c.id === id)
    if (!existing || sequence <= existing.readUpToSequence) return
    const result = await checked(epoch, api.markRead(id, sequence))
    current(epoch)
    mergeView(result)
  }
  function retryPending(key: string): Promise<void> {
    const existing = sending.get(key)
    if (existing) return existing
    const item = pending.value.find((candidate) => candidate.key === key)
    if (!item || !owner) return Promise.resolve()
    const epoch = generation
    item.status = 'sending'
    item.error = ''
    const operation = (async () => {
      try {
        await send(item.conversation, item.key, item.body)
        current(epoch)
        pending.value = pending.value.filter((candidate) => candidate.key !== key)
      } catch (failure) {
        if (epoch !== generation) return
        item.status = 'failed'
        item.error =
          failure instanceof TypeError
            ? '网络连接失败，请检查网络后重试。'
            : failure instanceof Error
              ? failure.message
              : '发送失败，请重试。'
      } finally {
        if (epoch === generation) sending.delete(key)
      }
    })()
    sending.set(key, operation)
    return operation
  }
  function enqueue(id: number, body: string) {
    if (!owner) throw new Error('请登录后再发送消息。')
    const key = crypto.randomUUID()
    pending.value.push({ key, body, conversation: id, status: 'failed', error: '' })
    void retryPending(key)
    return key
  }
  return {
    conversations,
    timelines,
    connection,
    error,
    pending,
    enqueue,
    retryPending,
    totalUnread,
    start,
    stop,
    recover,
    open,
    load,
    older,
    send,
    read,
  }
})
