<script setup lang="ts">
import { computed, ref } from 'vue'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'

const props = defineProps<{
  kind: 'post' | 'comment'
  id: number
  authorId: number
  canDelete: boolean
}>()
const emit = defineEmits<{
  deleted: []
  missing: []
  sessionError: [cause: ApiError]
}>()
const session = useSessionStore()
const allowed = computed(
  () => props.canDelete && session.user?.status === 'ACTIVE' && session.user.id === props.authorId,
)
const busy = ref(false)
const error = ref('')

async function remove() {
  if (!allowed.value || busy.value) return
  const isPost = props.kind === 'post'
  const message = isPost
    ? '确认删除这篇帖子？删除后无法恢复，帖子下的所有评论也将不再公开。'
    : '确认删除这条评论？删除后无法恢复。'
  if (!window.confirm(message)) return

  busy.value = true
  error.value = ''
  try {
    if (isPost) await api.deletePost(props.id)
    else await api.deleteComment(props.id)
    emit('deleted')
  } catch (cause) {
    if (!(cause instanceof ApiError) || cause.status >= 500) {
      error.value = '暂时无法确认删除结果，请刷新查看或重试。'
    } else if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
      emit('sessionError', cause)
    } else if (cause.code === 'NOT_FOUND') {
      emit('missing')
    } else {
      error.value = cause.message
    }
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <template v-if="allowed">
    <button type="button" :disabled="busy" @click="remove">
      {{ busy ? '删除中…' : kind === 'post' ? '删除帖子' : '删除评论' }}
    </button>
    <span v-if="error" role="alert">{{ error }}</span>
  </template>
</template>

<style scoped>
button,
span {
  font-size: 0.85rem;
  color: #a53630;
}
button {
  flex-shrink: 0;
  background: none;
  border: 0;
  padding: 0.5rem 0;
  cursor: pointer;
}
button:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}
button:disabled {
  cursor: wait;
  opacity: 0.65;
}
span {
  flex-basis: 100%;
}
</style>
