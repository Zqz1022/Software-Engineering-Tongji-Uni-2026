<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElDialog, ElMessage } from 'element-plus'
import { api, ApiError, type ContentAction } from '../../api/client'
import { useSessionStore } from '../auth/session'
import AppIcon from '../../components/AppIcon.vue'

const props = defineProps<{
  targetType: 'POST' | 'COMMENT'
  targetId: number
  boardId: number
  commentsEnabled?: boolean
}>()
type DirectAction = Exclude<ContentAction['action'], 'RESTORE'>
const emit = defineEmits<{ changed: [action: DirectAction] }>()
const session = useSessionStore()
const allowed = computed(() => session.canModerateBoard(props.boardId))
const open = ref(false)
const busy = ref(false)
const action = ref<DirectAction>('HIDE')
const reason = ref('')
const error = ref('')
const valid = computed(() => !!reason.value.trim() && [...reason.value].length <= 1000)
watch(open, (value) => {
  if (value) {
    reason.value = ''
    error.value = ''
    action.value = 'HIDE'
  }
})
watch(allowed, (value) => {
  if (!value) open.value = false
})
async function submit() {
  if (!allowed.value || !valid.value || busy.value) return
  busy.value = true
  error.value = ''
  const chosen = action.value
  try {
    await api.moderateContent({
      targetType: props.targetType,
      targetId: props.targetId,
      action: chosen,
      reason: reason.value,
    })
    open.value = false
    ElMessage.success({
      message:
        chosen === 'HIDE'
          ? '内容已隐藏。'
          : chosen === 'CLOSE_COMMENTS'
            ? '评论已关闭。'
            : '评论已开放。',
      duration: 3000,
    })
    emit('changed', chosen)
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
    if (cause instanceof ApiError && [401, 403].includes(cause.status)) {
      session.permissions = null
      ElMessage.error({ message: error.value, duration: 3000 })
    }
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <button v-if="allowed" type="button" class="manage" @click="open = true">
    <AppIcon name="shield" />管理{{ targetType === 'POST' ? '帖子' : '评论' }}
  </button>
  <el-dialog
    v-model="open"
    title="管理公开内容"
    width="min(520px, calc(100vw - 32px))"
    append-to-body
    :close-on-click-modal="false"
    :show-close="!busy"
    :close-on-press-escape="!busy"
  >
    <form @submit.prevent="submit">
      <label :for="'content-action-' + targetType + targetId">管理操作</label>
      <select :id="'content-action-' + targetType + targetId" v-model="action" :disabled="busy">
        <option value="HIDE">隐藏违规内容</option>
        <option v-if="targetType === 'POST' && commentsEnabled" value="CLOSE_COMMENTS">
          关闭评论
        </option>
        <option v-if="targetType === 'POST' && !commentsEnabled" value="OPEN_COMMENTS">
          开放评论
        </option>
      </select>
      <p v-if="action === 'HIDE'">隐藏后普通用户将无法查看此内容。此操作会保留内容及操作记录。</p>
      <label :for="'content-reason-' + targetType + targetId">操作理由</label>
      <textarea
        :id="'content-reason-' + targetType + targetId"
        v-model="reason"
        rows="4"
        :disabled="busy"
        required
      />
      <span>{{ [...reason].length }} / 1000 字</span>
      <p v-if="error" role="alert">{{ error }}</p>
      <div class="actions">
        <button type="button" :disabled="busy" @click="open = false">取消</button
        ><button type="submit" :disabled="busy || !valid">
          {{ busy ? '正在保存…' : '确认操作' }}
        </button>
      </div>
    </form>
  </el-dialog>
</template>

<style scoped>
.manage {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  border: 0;
  background: none;
  color: var(--el-color-primary);
  cursor: pointer;
}
form {
  display: grid;
  gap: 0.75rem;
}
select,
textarea,
.actions button {
  font: inherit;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  padding: 0.5rem;
  background: white;
}
textarea {
  resize: vertical;
}
.actions {
  display: flex;
  justify-content: flex-end;
  gap: 1rem;
}
button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
</style>
