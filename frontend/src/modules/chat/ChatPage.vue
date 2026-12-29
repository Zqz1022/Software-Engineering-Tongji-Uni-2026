<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import UserAvatar from '../../components/UserAvatar.vue'
import { useSessionStore } from '../auth/session'
import ReportButton from '../moderation/ReportButton.vue'
import { useChatStore } from './store'
import VipNickname from '../membership/VipNickname.vue'
import type { Message } from './timeline'
import { captureAnchor, nearBottom, restoreAnchor, visibleSequence } from './viewport'
const chat = useChatStore()
const session = useSessionStore()
const route = useRoute()
const router = useRouter()
const id = computed(() => Number(route.params.conversationId) || undefined)
const selected = computed(() => chat.conversations.find((c) => c.id === id.value))
const state = computed(() => (id.value ? chat.timelines.get(id.value) : undefined))
const reportFocus = computed(() => route.query.reportId !== undefined)
const focusMode = computed(() => reportFocus.value || route.query.messageSequence !== undefined)
const focusSequence = computed(() => Number(route.query.messageSequence))
type LocatedMessage = Omit<Message, 'clientRequestId'> & { clientRequestId?: string }
const focusedMessages = ref<LocatedMessage[]>([])
const messages = computed(() =>
  focusMode.value ? focusedMessages.value : (state.value?.displayed() ?? []),
)
let loadVersion = 0
const sorted = computed(() =>
  [...chat.conversations].sort((a, b) =>
    (b.lastMessage?.createdAt ?? b.createdAt).localeCompare(
      a.lastMessage?.createdAt ?? a.createdAt,
    ),
  ),
)
const reporting = ref(false)
const reportIds = ref<number[]>([])
function toggleReporting() {
  reporting.value = !reporting.value
  reportIds.value = []
}
const draft = ref('')
const target = ref('')
const localError = ref('')
const loading = ref(false)
const opening = ref(false)
const blocking = ref(false)
const pending = ref<
  { key: string; body: string; conversation: number; status: 'sending' | 'failed' }[]
>([])
const log = ref<HTMLElement>()
const following = ref(true)
const newMessages = ref(false)
let restoringHistory = false
let readFrame: number | undefined
const length = computed(() => [...draft.value].length)
let mounted = true
function failure(error: unknown) {
  localError.value = error instanceof Error ? error.message : '操作失败，请重试。'
}
async function open() {
  if (opening.value) return
  const user = Number(target.value)
  if (!Number.isSafeInteger(user) || user < 1) {
    localError.value = '请输入有效的账号编号。'
    return
  }
  opening.value = true
  localError.value = ''
  try {
    const c = await chat.open(user)
    await router.push(`/chat/${c.id}`)
    target.value = ''
  } catch (error) {
    failure(error)
  } finally {
    opening.value = false
  }
}
async function load() {
  const version = ++loadVersion
  following.value = true
  newMessages.value = false
  restoringHistory = false
  focusedMessages.value = []
  loading.value = false
  localError.value = ''
  if (!id.value) return
  const requested = id.value
  const sequence = focusSequence.value
  const focusing = focusMode.value
  const hash = route.hash
  const reportId = route.query.reportId
  loading.value = true
  try {
    await chat.load(requested)
    if (version !== loadVersion) return
    if (reportId !== undefined) {
      const report = Number(reportId)
      if (Array.isArray(reportId) || !Number.isSafeInteger(report) || report < 1)
        throw new Error('举报消息地址无效。')
      const selection = await api.getMyReportMessages(report)
      if (version !== loadVersion) return
      if (selection.conversationId !== requested) throw new Error('举报消息不属于当前会话。')
      focusedMessages.value = selection.messages.map((message) => ({
        ...message,
        conversationId: selection.conversationId,
        senderId: selection.senderId,
      }))
    } else if (focusing) {
      if (!Number.isSafeInteger(sequence) || sequence < 1) throw new Error('消息定位地址无效。')
      const window = await api.messages(requested, {
        afterSequence: Math.max(0, sequence - 10),
        throughSequence: sequence,
        limit: 10,
      })
      if (version !== loadVersion) return
      const target = window.items.find((message) => message.sequence === sequence)
      if (!target || hash !== '#message-' + target.id) throw new Error('原消息已不可查看。')
      focusedMessages.value = window.items
    }
  } catch (error) {
    if (version === loadVersion) failure(error)
  } finally {
    if (version === loadVersion) loading.value = false
  }
}
async function readVisible() {
  if (
    !mounted ||
    !id.value ||
    !log.value ||
    document.visibilityState !== 'visible' ||
    loading.value ||
    restoringHistory ||
    reportFocus.value
  )
    return
  const sequence = visibleSequence(log.value)
  if (sequence == null) return
  const requested = id.value
  const version = loadVersion
  try {
    await chat.read(requested, sequence)
  } catch (error) {
    if (mounted && version === loadVersion) failure(error)
  }
}
function scheduleRead() {
  if (readFrame !== undefined) return
  readFrame = requestAnimationFrame(() => {
    readFrame = undefined
    void readVisible()
  })
}
function scrolled() {
  if (!log.value || loading.value || restoringHistory) return
  following.value = nearBottom(log.value)
  if (following.value) newMessages.value = false
  scheduleRead()
}
async function showAndRead() {
  await nextTick()
  if (
    !mounted ||
    !id.value ||
    document.visibilityState !== 'visible' ||
    loading.value ||
    restoringHistory
  )
    return
  if (focusMode.value) {
    const first = reportFocus.value
      ? 'message-' + focusedMessages.value[0]?.id
      : route.hash.slice(1)
    document.getElementById(first)?.scrollIntoView({ block: 'center' })
    // A report may skip intervening messages; viewing it must not mark them as read.
    if (reportFocus.value) return
  } else if (following.value && log.value) {
    log.value.scrollTop = log.value.scrollHeight
    newMessages.value = false
  }
  await readVisible()
}
async function latest() {
  following.value = true
  newMessages.value = false
  await showAndRead()
}
async function older() {
  if (!id.value || loading.value || !log.value) return
  const version = loadVersion
  const anchor = captureAnchor(log.value)
  following.value = false
  restoringHistory = true
  loading.value = true
  try {
    await chat.older(id.value)
  } catch (error) {
    if (version === loadVersion) failure(error)
  } finally {
    if (mounted && version === loadVersion) {
      loading.value = false
      await nextTick()
      if (version === loadVersion && log.value) restoreAnchor(log.value, anchor)
    }
    if (version === loadVersion) {
      restoringHistory = false
      await readVisible()
    }
  }
}
async function transmit(item: (typeof pending.value)[number]) {
  item.status = 'sending'
  try {
    await chat.send(item.conversation, item.key, item.body)
    pending.value = pending.value.filter((p) => p.key !== item.key)
  } catch (error) {
    item.status = 'failed'
    failure(error)
  }
}
function send() {
  if (!id.value || !selected.value?.canSend || !draft.value.trim() || length.value > 2000) return
  const item = {
    key: crypto.randomUUID(),
    body: draft.value,
    conversation: id.value,
    status: 'sending' as const,
  }
  pending.value.push(item)
  draft.value = ''
  localError.value = ''
  void transmit(pending.value[pending.value.length - 1]!)
}
async function toggleBlock() {
  if (!selected.value || blocking.value) return
  if (
    !selected.value.blockedByMe &&
    !window.confirm('拉黑后双方都不能发送新消息，历史消息会保留。确认拉黑？')
  )
    return
  blocking.value = true
  try {
    const c = selected.value
    if (c.blockedByMe) await api.unblock(c.peer.id)
    else await api.block(c.peer.id)
    await chat.load(c.id)
  } catch (error) {
    failure(error)
  } finally {
    blocking.value = false
  }
}
function time(value: string) {
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  })
}
watch(
  [id, () => route.query.reportId, () => route.query.messageSequence, () => route.hash],
  () => {
    draft.value = ''
    reporting.value = false
    reportIds.value = []
    void load()
  },
  { immediate: true },
)
watch(
  () =>
    [
      messages.value.at(-1)?.sequence ?? 0,
      messages.value.length,
      state.value?.contiguous,
      loading.value,
    ] as const,
  (current, previous) => {
    if (!focusMode.value && !following.value && previous && current[0] > previous[0])
      newMessages.value = true
    void showAndRead()
  },
)
onMounted(() => {
  document.addEventListener('visibilitychange', showAndRead)
  window.addEventListener('resize', scheduleRead)
  window.addEventListener('scroll', scheduleRead, { passive: true })
})
onBeforeUnmount(() => {
  mounted = false
  loadVersion++
  document.removeEventListener('visibilitychange', showAndRead)
  window.removeEventListener('resize', scheduleRead)
  window.removeEventListener('scroll', scheduleRead)
  if (readFrame !== undefined) cancelAnimationFrame(readFrame)
})
</script>

<template>
  <section class="chat-page" aria-labelledby="chat-title">
    <header class="chat-heading">
      <div>
        <h1 id="chat-title">校园私信</h1>
        <p>从一次讨论，开始新的交流。</p>
      </div>
      <RouterLink to="/chat/blocks">拉黑管理</RouterLink>
      <span class="connection" role="status">{{ chat.connection }}</span>
    </header>
    <p v-if="localError || chat.error" class="chat-error" role="alert">
      {{ localError || chat.error }}
      <button type="button" @click="chat.recover().catch(failure)">重新同步</button>
    </p>
    <div class="chat-workspace" :class="{ 'has-selection': id }">
      <aside class="conversation-sidebar" aria-label="会话列表">
        <form class="start-chat" @submit.prevent="open">
          <label for="chat-target">发起私聊</label>
          <div>
            <input
              id="chat-target"
              v-model="target"
              inputmode="numeric"
              placeholder="对方账号编号"
              required
            /><button type="submit" :disabled="opening">{{ opening ? '打开中' : '打开' }}</button>
          </div>
        </form>
        <p class="muted small sidebar-hint">也可从作者的「私聊」入口进入。</p>
        <div class="conversation-list">
          <RouterLink
            v-for="c in sorted"
            :key="c.id"
            :to="`/chat/${c.id}`"
            class="conversation-item"
            :class="{ selected: c.id === id }"
            :data-conversation-id="c.id"
          >
            <UserAvatar :src="c.peer.avatarUrl" :alt="c.peer.displayName + '头像'" />
            <div class="conversation-copy">
              <VipNickname
                tag="strong"
                :name="c.peer.displayName"
                :membership="c.peer.membership"
              /><span>{{ c.lastMessage?.body ?? '还没有消息，打个招呼吧' }}</span>
            </div>
            <span v-if="c.unreadCount" class="unread" :aria-label="`${c.unreadCount} 条未读`">{{
              c.unreadCount
            }}</span>
          </RouterLink>
          <p v-if="!chat.conversations.length" class="empty-conversations">
            还没有私信。找到想交流的同学，开启第一段对话。
          </p>
        </div>
      </aside>
      <section v-if="selected" class="conversation-panel" aria-label="当前会话">
        <header class="conversation-header">
          <RouterLink class="mobile-back" to="/chat">返回会话</RouterLink
          ><UserAvatar :src="selected.peer.avatarUrl" />
          <div>
            <VipNickname
              tag="h2"
              :name="selected.peer.displayName"
              :membership="selected.peer.membership"
            />
            <span class="muted small">账号 {{ selected.peer.id }}</span>
          </div>
          <button class="block-button" :disabled="blocking" @click="toggleBlock">
            {{ selected.blockedByMe ? '解除拉黑' : '拉黑' }}
          </button>
        </header>
        <div v-if="focusMode" class="focused-notice" role="status">
          {{
            reportFocus
              ? '本次举报的私信（' + focusedMessages.length + ' 条）'
              : '正在查看举报关联的消息'
          }}
          <RouterLink :to="'/chat/' + id">返回最新消息</RouterLink>
        </div>
        <div class="report-selection">
          <button type="button" @click="toggleReporting">
            {{ reporting ? '取消选择' : '举报消息' }}
          </button>
          <template v-if="reporting">
            <span>选择收到的消息（{{ reportIds.length }} / 20）</span>
            <ReportButton
              :key="id"
              target-type="MESSAGE"
              :target-id="reportIds[0] ?? 0"
              :message-ids="reportIds"
              :disabled="!reportIds.length"
              label="举报所选消息"
            />
          </template>
        </div>
        <div
          ref="log"
          class="message-log"
          role="log"
          aria-label="消息记录"
          aria-live="polite"
          :aria-busy="loading"
          @scroll.passive="scrolled"
        >
          <button
            v-if="!focusMode && state?.before != null"
            class="older-button"
            :disabled="loading"
            @click="older"
          >
            加载更早消息
          </button>
          <p v-if="!messages.length" class="empty-conversations">
            {{
              loading
                ? '正在读取消息…'
                : focusMode
                  ? '没有可展示的举报消息。'
                  : '暂无消息，发送第一句问候。'
            }}
          </p>
          <article
            v-for="m in messages"
            :key="m.id"
            class="message-row"
            :class="{
              mine: m.senderId === session.user?.id,
              targeted: reportFocus || (focusMode && m.sequence === focusSequence),
            }"
            :id="'message-' + m.id"
            :data-message-id="m.id"
            :data-request-id="m.clientRequestId"
            :data-sequence="m.sequence"
          >
            <label v-if="reporting && m.senderId !== session.user?.id" class="evidence-choice">
              <input
                v-model="reportIds"
                type="checkbox"
                :value="m.id"
                :disabled="reportIds.length >= 20 && !reportIds.includes(m.id)"
                :aria-label="'选择消息 ' + m.body"
              />选择为举报证据
            </label>
            <div class="message-bubble">{{ m.body }}</div>
            <time :datetime="m.createdAt">{{ time(m.createdAt) }}</time>
          </article>
          <article
            v-for="item in pending.filter(
              (p) =>
                !focusMode &&
                p.conversation === id &&
                !messages.some((m) => m.clientRequestId === p.key),
            )"
            :key="item.key"
            class="message-row mine pending"
          >
            <div class="message-bubble">{{ item.body }}</div>
            <span v-if="item.status === 'sending'" class="small">发送中</span
            ><button v-else class="retry-button" @click="transmit(item)">发送失败，点击重试</button>
          </article>
        </div>
        <button v-if="newMessages && !focusMode" class="latest-button" @click="latest">
          有新消息，回到最新
        </button>
        <p v-if="!selected.canSend" class="send-unavailable">
          当前无法发送新消息，历史记录仍可查看。{{
            selected.blockedByMe ? '解除拉黑后可重新尝试。' : ''
          }}
        </p>
        <form class="message-composer" @submit.prevent="send">
          <label class="sr-only" for="message-body">消息内容</label
          ><textarea
            id="message-body"
            v-model="draft"
            placeholder="写下想说的话…"
            :disabled="!selected.canSend"
            rows="3"
            @keydown.ctrl.enter.prevent="send"
            @keydown.meta.enter.prevent="send"
          />
          <div class="composer-actions">
            <span :class="{ 'chat-error': length > 2000 }"
              >{{ length }} / 2000 <span class="keyboard-hint"> · Ctrl / ⌘ + Enter 发送</span></span
            ><button type="submit" :disabled="!selected.canSend || !draft.trim() || length > 2000">
              发送消息
            </button>
          </div>
        </form>
      </section>
      <div v-else class="chat-empty">
        <h2>{{ id ? '正在读取会话' : '让交流继续' }}</h2>
        <p>选择一段会话，或向同学发送第一条私信。</p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.latest-button {
  align-self: center;
  margin: 0.4rem;
  background: #e9f1f6;
}
.focused-notice {
  margin: 0;
  padding: 0.75rem 1rem;
  background: #fff5dc;
  font-size: 0.85rem;
}
.focused-notice a {
  margin-left: 0.5rem;
}
.message-row.targeted .message-bubble {
  border-color: #bf861d;
  background: #fff5dc;
}
.report-selection {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.5rem;
  padding: 0.6rem 1rem;
  font-size: 0.8rem;
  border-bottom: 1px solid #e2e8ec;
}
.evidence-choice {
  font-size: 0.8rem;
  margin-bottom: 0.4rem;
  color: #607583;
}
.chat-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.5rem;
}
.chat-heading h1 {
  font-size: 2rem;
  margin-bottom: 0.4rem;
}
.chat-heading p {
  color: #607583;
  margin: 0;
}
.connection {
  font-size: 0.82rem;
  color: #326c64;
  background: #e5f1ec;
  padding: 0.5rem 0.8rem;
  border-radius: 4px;
}
.chat-workspace {
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  min-height: 560px;
  height: calc(100dvh - 300px);
  max-height: 850px;
  border: 1px solid #d9e3e8;
  background: white;
  border-radius: 10px;
  overflow: hidden;
}
.conversation-sidebar {
  min-height: 0;
  border-right: 1px solid #e2e8ec;
  display: flex;
  flex-direction: column;
  background: #fbfcfd;
}
.start-chat {
  padding: 1.2rem 1.2rem 0.5rem;
}
.start-chat label {
  display: block;
  font-weight: 650;
  margin-bottom: 0.6rem;
}
.start-chat div {
  display: flex;
  gap: 0.4rem;
}
.start-chat input {
  min-width: 0;
  width: 100%;
  padding: 0.6rem;
  border: 1px solid #bccdd7;
  border-radius: 4px;
}
button {
  cursor: pointer;
  border: 1px solid #bccdd7;
  background: white;
  border-radius: 4px;
  color: inherit;
  padding: 0.5rem 0.8rem;
  white-space: nowrap;
}
button:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
button:focus-visible,
textarea:focus-visible,
input:focus-visible,
a:focus-visible {
  outline: 3px solid #4185ac;
  outline-offset: 2px;
}
.sidebar-hint {
  padding: 0 1.2rem;
}
.conversation-list {
  overflow: auto;
}
.conversation-item {
  display: flex;
  gap: 0.7rem;
  padding: 1rem 1.1rem;
  text-decoration: none;
  border-left: 3px solid transparent;
  align-items: center;
}
.conversation-item.selected {
  background: #e9f1f6;
  border-left-color: #1d5a7a;
}
.conversation-copy {
  display: grid;
  gap: 0.35rem;
  min-width: 0;
  flex: 1;
}
.conversation-copy span {
  font-size: 0.82rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #607583;
}
.unread {
  font-size: 0.75rem;
  padding: 0.2rem 0.4rem;
  min-width: 1.4rem;
  border-radius: 1rem;
  background: #a53630;
  color: white;
  text-align: center;
}
.conversation-panel {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.conversation-header {
  display: flex;
  align-items: center;
  gap: 0.7rem;
  padding: 1rem 1.5rem;
  border-bottom: 1px solid #e2e8ec;
}
.conversation-header h2 {
  font-size: 1.05rem;
  margin: 0 0 0.2rem;
}
.block-button {
  margin-left: auto;
  font-size: 0.8rem;
}
.message-log {
  flex: 1;
  overflow: auto;
  padding: 1.2rem 1.5rem;
  background: #f7f9fa;
}
.message-row {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  margin: 0 0 1rem;
}
.message-row.mine {
  align-items: flex-end;
}
.message-bubble {
  max-width: 85%;
  background: white;
  border: 1px solid #e1e8ec;
  border-radius: 2px 12px 12px;
  padding: 0.75rem 1rem;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.6;
  color: #17354a;
}
.mine .message-bubble {
  background: #e4f0f5;
  border-color: #cde0ea;
  border-radius: 12px 2px 12px 12px;
}
.message-row time {
  color: #687e8b;
  font-size: 0.72rem;
  margin-top: 0.3rem;
}
.message-composer {
  padding: 1rem 1.5rem;
  border-top: 1px solid #e2e8ec;
}
textarea {
  display: block;
  width: 100%;
  resize: vertical;
  min-height: 65px;
  max-height: 200px;
  border: 0;
  font: inherit;
  line-height: 1.5;
  color: inherit;
}
.composer-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-top: 0.5rem;
  font-size: 0.75rem;
  color: #607583;
}
.composer-actions button {
  background: #1d5a7a;
  border-color: #1d5a7a;
  color: white;
  font-size: 0.9rem;
}
.empty-conversations {
  color: #607583;
  font-size: 0.9rem;
  padding: 1.5rem;
}
.chat-empty {
  display: grid;
  align-content: center;
  text-align: center;
  padding: 2rem;
  color: #607583;
}
.send-unavailable {
  background: #fff4e4;
  color: #77521d;
  padding: 0.6rem 1.5rem;
  margin: 0;
  font-size: 0.85rem;
}
.chat-error {
  color: #a53630;
}
.retry-button {
  font-size: 0.75rem;
  border: 0;
  color: #a53630;
  padding: 0.25rem;
}
.older-button {
  display: block;
  margin: 0 auto 1rem;
  font-size: 0.8rem;
}
.mobile-back {
  display: none;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
}
@media (max-width: 700px) {
  .chat-heading {
    align-items: flex-start;
  }
  .chat-heading h1 {
    font-size: 1.6rem;
  }
  .chat-heading p {
    font-size: 0.85rem;
  }
  .connection {
    max-width: 120px;
  }
  .chat-workspace {
    grid-template-columns: 1fr;
    height: calc(100dvh - 260px);
    min-height: 480px;
  }
  .has-selection .conversation-sidebar {
    display: none;
  }
  .chat-workspace:not(.has-selection) .chat-empty {
    display: none;
  }
  .mobile-back {
    display: block;
    font-size: 0.75rem;
  }
  .message-log,
  .message-composer {
    padding: 1rem;
  }
  .conversation-header {
    padding: 0.8rem;
  }
  .keyboard-hint {
    display: none;
  }
  .message-bubble {
    max-width: 95%;
  }
}
</style>
