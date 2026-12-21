<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElButton, ElDialog } from 'element-plus'
import { api, ApiError, type Report, type ReportInput } from '../../api/client'
import { useSessionStore } from '../auth/session'

const props = defineProps<{
  targetType: ReportInput['targetType']
  targetId: number
  messageIds?: number[]
  label?: string
  disabled?: boolean
}>()
const emit = defineEmits<{ submitted: [report: Report] }>()
const session = useSessionStore()
const router = useRouter()
const open = ref(false)
const reason = ref('')
const busy = ref(false)
const error = ref('')
const blocked = ref(false)
const saved = ref<Report>()
// Freeze the selection while the dialog is open, even if the timeline updates.
const evidence = ref<number[]>([])
const length = computed(() => [...reason.value].length)
const enabled = computed(() => session.user?.status === 'ACTIVE' && !props.disabled)
const selectionValid = computed(
  () =>
    props.targetType !== 'MESSAGE' || (evidence.value.length >= 1 && evidence.value.length <= 20),
)

function show() {
  if (!enabled.value) return
  reason.value = ''
  error.value = ''
  blocked.value = false
  saved.value = undefined
  evidence.value = [...(props.messageIds ?? [])]
  open.value = true
}

async function submit() {
  if (busy.value || saved.value || blocked.value || !enabled.value || !selectionValid.value) return
  if (!reason.value.trim() || length.value > 1000) {
    error.value = '请填写 1—1000 字举报原因。'
    return
  }
  busy.value = true
  error.value = ''
  try {
    const input: ReportInput = {
      targetType: props.targetType,
      targetId: props.targetId,
      reason: reason.value,
      ...(props.targetType === 'MESSAGE' ? { messageIds: evidence.value } : {}),
    }
    saved.value = await api.createReport(input)
    emit('submitted', saved.value)
  } catch (cause) {
    if (cause instanceof ApiError && [400, 401, 403, 404].includes(cause.status)) {
      error.value = cause.message
      blocked.value = cause.status !== 400
      if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
        session.user = null
        session.profile = null
        if (cause.status === 401) void router.replace('/login')
      }
    } else {
      // A lost response can follow a committed write. Never silently retry.
      error.value = '未能确认提交结果，请先查看「我的举报」确认是否已生成记录，再决定是否重新提交。'
      blocked.value = true
    }
  } finally {
    busy.value = false
  }
}

watch(
  () => props.targetId,
  () => {
    open.value = false
  },
)
</script>

<template>
  <button class="report-trigger" type="button" :disabled="!enabled" @click="show">
    {{ label ?? '举报' }}
  </button>
  <el-dialog
    v-model="open"
    title="提交举报"
    width="min(92vw, 480px)"
    append-to-body
    :close-on-click-modal="false"
    :close-on-press-escape="!busy"
    :show-close="!busy"
  >
    <div v-if="saved" role="status">
      <p>举报已提交，编号 #{{ saved.id }}，状态：待处理。</p>
      <RouterLink :to="'/reports/' + saved.id" @click="open = false">查看举报记录</RouterLink>
    </div>
    <form v-else class="report-form" @submit.prevent="submit">
      <p v-if="targetType === 'MESSAGE'">
        已选择 {{ evidence.length }} 条收到的消息。仅将这些消息提交为证据，不附带整段会话。
      </p>
      <p v-else>举报对象：{{ targetType === 'POST' ? '帖子' : '评论' }} #{{ targetId }}</p>
      <label
        >举报原因
        <textarea
          v-model="reason"
          rows="5"
          :disabled="busy || blocked"
          placeholder="请说明内容存在的问题，便于核实处理。"
        />
      </label>
      <span :class="{ invalid: length > 1000 }">{{ length }} / 1000</span>
      <p v-if="error" class="invalid" role="alert">{{ error }}</p>
      <RouterLink v-if="blocked" to="/reports" @click="open = false">查看我的举报</RouterLink>
      <div class="actions">
        <el-button :disabled="busy" @click="open = false">取消</el-button>
        <el-button
          type="primary"
          native-type="submit"
          :loading="busy"
          :disabled="blocked || !enabled || !selectionValid || !reason.trim() || length > 1000"
          >提交举报</el-button
        >
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.report-trigger {
  background: none;
  border: 0;
  color: #607583;
  cursor: pointer;
  font: inherit;
  font-size: 0.85rem;
  padding: 0.3rem;
}
.report-trigger:hover {
  color: #a53630;
  text-decoration: underline;
}
.report-trigger:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.report-form {
  display: grid;
  gap: 0.75rem;
}
.report-form p {
  margin: 0;
  line-height: 1.6;
}
textarea {
  display: block;
  margin-top: 0.5rem;
  width: 100%;
  resize: vertical;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  padding: 0.75rem;
  font: inherit;
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.5rem;
  margin-top: 1rem;
}
.invalid {
  color: #a53630;
}
</style>
