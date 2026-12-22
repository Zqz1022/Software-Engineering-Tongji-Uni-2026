<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, ApiError, type SystemNotificationPage } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useNotificationStore } from './store'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const notifications = useNotificationStore()
const records = ref<SystemNotificationPage>()
const loading = ref(false)
const error = ref('')
const retry = ref(0)
const reading = ref<number[]>([])
const page = computed(() => Number(route.query.page ?? 1))
const pages = computed(() =>
  Math.max(1, Math.ceil((records.value?.total ?? 0) / (records.value?.size ?? 20))),
)
const time = (value: string) => new Date(value).toLocaleString('zh-CN')
function denied(cause: unknown) {
  if (cause instanceof ApiError && (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')) {
    records.value = undefined
    session.user = null
    session.profile = null
    session.permissions = null
    notifications.stop()
    if (cause.status === 401) void router.replace('/login')
  }
}
watch(
  [() => route.fullPath, () => session.user?.id, retry],
  async (_, __, cleanup) => {
    let stale = false
    cleanup(() => {
      stale = true
    })
    records.value = undefined
    if (!session.user) {
      loading.value = false
      error.value ||= '请先登录或检查账号状态。'
      return
    }
    error.value = ''
    loading.value = true
    try {
      if (!Number.isSafeInteger(page.value) || page.value < 1 || Array.isArray(route.query.page))
        throw new Error('页码无效。')
      const result = await api.notifications(page.value)
      if (!stale) {
        records.value = result
        void notifications.refresh()
      }
    } catch (cause) {
      if (!stale) {
        denied(cause)
        error.value = cause instanceof Error ? cause.message : '加载失败，请重试。'
      }
    } finally {
      if (!stale) loading.value = false
    }
  },
  { immediate: true },
)
async function read(id: number) {
  if (reading.value.includes(id)) return
  const owner = session.user?.id
  reading.value.push(id)
  try {
    const result = await api.readNotification(id)
    if (session.user?.id !== owner) return
    if (records.value)
      records.value.items = records.value.items.map((item) => (item.id === id ? result : item))
    void notifications.refresh()
  } catch (cause) {
    if (session.user?.id !== owner) return
    denied(cause)
    error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
  } finally {
    reading.value = reading.value.filter((value) => value !== id)
  }
}
</script>

<template>
  <section class="messages" :aria-busy="loading">
    <header>
      <div>
        <h1>系统消息</h1>
        <p>查看与你的账号和内容有关的系统通知。</p>
      </div>
      <button type="button" :disabled="loading" @click="retry++">刷新</button>
    </header>
    <p v-if="error" role="alert">
      {{ error }} <button type="button" @click="retry++">重试</button>
    </p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="records">
      <p v-if="!records.items.length" role="status">暂无系统消息。</p>
      <ol>
        <li v-for="item in records.items" :key="item.id" :class="{ unread: !item.readAt }">
          <div class="heading">
            <h2>{{ item.title }}</h2>
            <span class="badge">{{ item.readAt ? '已读' : '未读' }}</span>
          </div>
          <time :datetime="item.createdAt">{{ time(item.createdAt) }}</time>
          <blockquote>{{ item.targetLabel }}</blockquote>
          <p class="text">{{ item.content }}</p>
          <button
            v-if="!item.readAt"
            type="button"
            :disabled="reading.includes(item.id)"
            @click="read(item.id)"
          >
            标记已读
          </button>
        </li>
      </ol>
      <nav v-if="records.total || page > 1" aria-label="系统消息分页">
        <RouterLink v-if="page > 1" :to="{ query: { page: Math.min(page - 1, pages) } }"
          >上一页</RouterLink
        ><span>第 {{ page }} / {{ pages }} 页</span>
        <RouterLink v-if="page < pages" :to="{ query: { page: page + 1 } }">下一页</RouterLink>
      </nav>
    </template>
  </section>
</template>

<style scoped>
.messages {
  max-width: 820px;
  margin: auto;
}
header,
.heading,
nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}
header {
  margin-bottom: 1.5rem;
}
h1 {
  margin: 0;
  font-size: 1.6rem;
}
h2 {
  font-size: 1.1rem;
  margin: 0;
}
header p,
time {
  color: #607583;
}
ol {
  padding: 0;
  list-style: none;
}
li {
  padding: 1.5rem;
  background: white;
  border: 1px solid #dfe7ec;
  border-radius: 12px;
  margin-bottom: 1rem;
  overflow-wrap: anywhere;
}
li.unread {
  border-left: 4px solid var(--el-color-primary);
}
.badge {
  background: #eef5f8;
  color: #27566e;
  border-radius: 6px;
  padding: 0.3rem 0.6rem;
  font-size: 0.8rem;
}
time {
  display: block;
  margin-top: 0.7rem;
  font-size: 0.85rem;
}
blockquote {
  margin: 1rem 0;
  border-left: 3px solid #c3d4de;
  padding-left: 1rem;
  color: #607583;
  white-space: pre-wrap;
}
.text {
  white-space: pre-wrap;
}
button {
  font: inherit;
  padding: 0.5rem 0.8rem;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  background: white;
  color: #27566e;
  cursor: pointer;
}
button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
nav {
  justify-content: center;
  padding: 1rem;
}
a {
  color: var(--el-color-primary);
}
</style>
