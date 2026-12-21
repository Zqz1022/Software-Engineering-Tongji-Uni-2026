<script setup lang="ts">
import { ref, watch } from 'vue'
import { api, ApiError, type Report } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useRouter } from 'vue-router'

const props = defineProps<{ report: Report }>()
const emit = defineEmits<{ withdrawn: [report: Report]; deleted: [id: number]; refresh: [] }>()
const session = useSessionStore()
const router = useRouter()
const busy = ref(false)
const error = ref('')
watch(
  () => props.report,
  () => {
    error.value = ''
  },
)
async function act() {
  if (busy.value) return
  const reportId = props.report.id
  const withdrawing = props.report.status === 'OPEN'
  const prompt = withdrawing
    ? '确认撤回这条举报？撤回后将不再等待处理。'
    : '确认删除这条举报记录？删除后无法在“我的举报”中恢复，不影响已作出的处理结果。'
  if (!window.confirm(prompt)) return
  busy.value = true
  error.value = ''
  try {
    if (withdrawing) emit('withdrawn', await api.withdrawMyReport(reportId))
    else {
      await api.deleteMyReport(reportId)
      emit('deleted', reportId)
    }
  } catch (cause) {
    if (cause instanceof ApiError && cause.status < 500) {
      error.value = cause.message
      if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
        session.user = null
        session.profile = null
        if (cause.status === 401) void router.replace('/login')
      }
    } else error.value = '未能确认操作结果，请刷新记录查看最新状态。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="report-actions">
    <button type="button" :disabled="busy" @click="act">
      {{ busy ? '正在提交…' : report.status === 'OPEN' ? '撤回举报' : '删除记录' }}
    </button>
    <p v-if="error" role="alert">{{ error }} <button @click="emit('refresh')">刷新记录</button></p>
  </div>
</template>

<style scoped>
.report-actions {
  margin-top: 1rem;
}
button {
  cursor: pointer;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  background: white;
  padding: 0.5rem 0.75rem;
  color: #607583;
  font: inherit;
  font-size: 0.85rem;
}
button:disabled {
  cursor: wait;
  opacity: 0.6;
}
p {
  color: #a53630;
  font-size: 0.9rem;
  margin: 0.5rem 0 0;
}
</style>
