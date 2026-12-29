<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import UserAvatar from '../../components/UserAvatar.vue'
import { useSessionStore } from '../auth/session'
import VipNickname from '../membership/VipNickname.vue'
import { useChatStore } from './store'

const session = useSessionStore()
const chat = useChatStore()
const records = ref<components['schemas']['BlockPage']>()
const page = ref(1)
const pages = computed(() =>
  Math.max(1, Math.ceil((records.value?.total ?? 0) / (records.value?.size ?? 100))),
)
const loading = ref(false)
const removing = ref<number>()
const error = ref('')
const notice = ref('')
let version = 0
let ownerVersion = 0
let mounted = true

async function load() {
  const request = ++version
  const owner = session.user?.id
  records.value = undefined
  error.value = ''
  loading.value = !!owner
  if (!owner) return
  try {
    const result = await api.blocks(page.value)
    if (!mounted || request !== version || owner !== session.user?.id) return
    const last = Math.max(1, Math.ceil(result.total / result.size))
    if (page.value > last) {
      page.value = last
      return
    }
    records.value = result
  } catch (cause) {
    if (mounted && request === version && owner === session.user?.id)
      error.value = cause instanceof Error ? cause.message : '拉黑列表加载失败，请重试。'
  } finally {
    if (mounted && request === version) loading.value = false
  }
}

async function unblock(userId: number) {
  if (removing.value || !session.user) return
  if (!window.confirm('确认解除拉黑？若对方仍拉黑你，双方仍无法发送新消息。')) return
  const owner = session.user.id
  const epoch = ownerVersion
  const request = version
  removing.value = userId
  error.value = ''
  notice.value = ''
  try {
    await api.unblock(userId)
    if (!mounted || owner !== session.user?.id || request !== version) return
    notice.value = '已解除拉黑。'
    await load()
    if (!mounted || epoch !== ownerVersion || owner !== session.user?.id) return
    try {
      await chat.recover()
    } catch {
      if (mounted && epoch === ownerVersion && owner === session.user?.id)
        error.value = '已解除拉黑，会话同步失败；返回私聊后可重新同步。'
    }
  } catch (cause) {
    if (mounted && owner === session.user?.id && request === version)
      error.value = cause instanceof Error ? cause.message : '解除拉黑失败，请重试。'
  } finally {
    if (mounted && epoch === ownerVersion && owner === session.user?.id) removing.value = undefined
  }
}

watch(
  () => session.user?.id,
  () => {
    ownerVersion++
    page.value = 1
    removing.value = undefined
    notice.value = ''
    void load()
  },
  { immediate: true, flush: 'sync' },
)
watch(page, () => void load())
onBeforeUnmount(() => {
  mounted = false
  version++
})
</script>

<template>
  <section class="blocks-page" aria-labelledby="blocks-title" :aria-busy="loading">
    <header>
      <div>
        <h1 id="blocks-title">拉黑管理</h1>
        <p>仅展示你拉黑的账号。解除拉黑不会删除历史消息。</p>
      </div>
      <RouterLink to="/chat">返回私聊</RouterLink>
    </header>
    <p v-if="notice" role="status">{{ notice }}</p>
    <div v-if="error" role="alert">
      <p>{{ error }}</p>
      <button :disabled="loading || !!removing" @click="load">重新加载</button>
    </div>
    <p v-if="loading" role="status">正在加载拉黑列表…</p>
    <template v-else-if="records">
      <p v-if="!records.items.length">你还没有拉黑任何账号。</p>
      <ul v-else>
        <li v-for="item in records.items" :key="item.user.id">
          <UserAvatar :src="item.user.avatarUrl" :alt="item.user.displayName + '的头像'" />
          <div class="identity">
            <RouterLink :to="'/users/' + item.user.id">
              <VipNickname :name="item.user.displayName" :membership="item.user.membership" />
            </RouterLink>
            <span>账号 {{ item.user.id }}</span>
          </div>
          <button :disabled="!!removing" @click="unblock(item.user.id)">
            {{ removing === item.user.id ? '解除中…' : '解除拉黑' }}
          </button>
        </li>
      </ul>
      <nav v-if="records.total || page > 1" aria-label="拉黑列表分页">
        <button :disabled="page <= 1 || !!removing" @click="page--">上一页</button>
        <span>第 {{ page }} / {{ pages }} 页</span>
        <button :disabled="page >= pages || !!removing" @click="page++">下一页</button>
      </nav>
    </template>
  </section>
</template>

<style scoped>
.blocks-page {
  max-width: 800px;
  margin: auto;
}
header,
li,
nav {
  display: flex;
  align-items: center;
  gap: 1rem;
}
header {
  justify-content: space-between;
  flex-wrap: wrap;
  margin-bottom: 1.5rem;
}
h1 {
  margin: 0;
}
header p,
.identity > span {
  color: #607583;
}
ul {
  list-style: none;
  padding: 0;
}
li {
  background: white;
  border: 1px solid #dfe7ec;
  border-radius: 10px;
  padding: 1rem;
  margin-bottom: 0.75rem;
}
.identity {
  display: grid;
  gap: 0.4rem;
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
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
  opacity: 0.5;
  cursor: not-allowed;
}
nav {
  justify-content: center;
  flex-wrap: wrap;
}
a {
  color: var(--el-color-primary);
}
</style>
