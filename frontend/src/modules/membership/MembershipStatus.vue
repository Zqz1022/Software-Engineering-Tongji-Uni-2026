<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { api, type MembershipView } from '../../api/client'
import { membershipNow, nextCheck } from './membershipTime'

const emit = defineEmits<{ updated: [MembershipView | undefined] }>()
const status = ref<MembershipView>()
const unavailable = ref(false)
const beijing = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  dateStyle: 'medium',
  timeStyle: 'medium',
  hour12: false,
})
let timer: ReturnType<typeof setTimeout> | undefined
let version = 0

async function refresh() {
  clearTimeout(timer)
  const current = ++version
  unavailable.value = false
  try {
    const value = await api.getMyMembership()
    if (current !== version) return
    apply(value)
  } catch {
    if (current !== version) return
    status.value = undefined
    unavailable.value = true
    emit('updated', undefined)
  }
}

function apply(value: MembershipView) {
  version++
  clearTimeout(timer)
  unavailable.value = false
  status.value = value
  emit('updated', value)
  if (value.active && value.expiresAt) {
    // Re-read at expiry in case another session has renewed the account.
    const remaining = Date.parse(value.expiresAt) - membershipNow()
    timer = setTimeout(
      () => {
        status.value = undefined
        void refresh()
      },
      nextCheck(remaining > 0 ? remaining : 1000),
    )
  }
}

defineExpose({ apply })

onMounted(() => {
  void refresh()
  window.addEventListener('focus', refresh)
})
onBeforeUnmount(() => {
  version++
  clearTimeout(timer)
  window.removeEventListener('focus', refresh)
})
</script>

<template>
  <p role="status">
    <template v-if="unavailable">
      会员状态暂时无法读取。<button type="button" @click="refresh">重试查询</button>
    </template>
    <template v-else-if="!status">正在查询会员状态…</template>
    <template v-else-if="status.expiresAt">
      {{ status.active ? 'VIP 有效至' : 'VIP 已到期于' }}
      <time :datetime="status.expiresAt">{{
        beijing.format(new Date(status.expiresAt))
      }}</time>（北京时间）
    </template>
    <template v-else>普通账号 · 会员享有金色昵称和个人主页装扮。</template>
  </p>
</template>

<style scoped>
button {
  border: 0;
  background: none;
  color: var(--el-color-primary);
  text-decoration: underline;
  cursor: pointer;
}
</style>
