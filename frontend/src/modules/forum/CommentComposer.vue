<script setup lang="ts">
import { computed, ref } from 'vue'
import { api, ApiError } from '../../api/client'

const props = defineProps<{ postId: number; allowed: boolean }>()
const emit = defineEmits<{
  published: [id: number]
  check: []
  denied: [cause: ApiError]
  closed: []
}>()
const body = ref('')
const length = computed(() => Array.from(body.value).length)
const sending = ref(false)
const closed = ref(false)
const error = ref('')
const notice = defineModel<string>('notice', { required: true })
const uncertain = ref(false)

function resetFeedback() {
  error.value = ''
  notice.value = ''
  uncertain.value = false
}

async function submit() {
  if (!props.allowed || closed.value || sending.value) return
  resetFeedback()
  if (!body.value.trim() || length.value > 2000) {
    error.value = '评论不能为空或超过 2000 个字。'
    return
  }

  sending.value = true
  try {
    const saved = await api.createComment(props.postId, { body: body.value })
    body.value = ''
    notice.value = '评论已发表'
    emit('published', saved.id)
  } catch (cause) {
    if (!(cause instanceof ApiError) || cause.status >= 500) {
      uncertain.value = true
      error.value = '暂时无法确认发表结果，请先查看最新评论，避免重复发表。'
    } else if (cause.code === 'COMMENTS_CLOSED') {
      closed.value = true
      error.value = '该帖已关闭评论，草稿未发表。'
      emit('closed')
    } else if (
      cause.status === 401 ||
      cause.code === 'ACCOUNT_RESTRICTED' ||
      cause.code === 'NOT_FOUND'
    ) {
      emit('denied', cause)
    } else {
      error.value = cause.message
    }
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <form v-if="allowed || closed" novalidate :aria-busy="sending" @submit.prevent="submit">
    <textarea
      v-model="body"
      aria-label="评论正文"
      aria-describedby="comment-count"
      placeholder="写下你的评论…"
      rows="3"
      required
      :disabled="sending"
      :readonly="closed"
      @input="resetFeedback"
    />
    <footer>
      <span id="comment-count" :class="{ over: length > 2000 }">{{ length }} / 2000</span>
      <span v-if="notice" role="status">{{ notice }}</span>
      <button v-if="!closed" type="submit" :disabled="sending">
        {{ sending ? '发表中…' : '发表评论' }}
      </button>
    </footer>
    <div v-if="error" role="alert">
      {{ error }}
      <button v-if="uncertain" class="check" type="button" @click="emit('check')">
        查看最新评论
      </button>
    </div>
  </form>
  <p v-else-if="notice" role="status">{{ notice }}</p>
</template>

<style scoped>
form {
  display: grid;
  gap: 0.7rem;
  padding-bottom: 1.2rem;
}
textarea {
  width: 100%;
  resize: vertical;
  min-height: 5rem;
  border: 1px solid #bccdd7;
  border-radius: 8px;
  color: inherit;
  font: inherit;
  line-height: 1.65;
  padding: 0.75rem;
}
footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.6rem;
  font-size: 0.82rem;
  color: #607583;
}
#comment-count {
  margin-right: auto;
}
[role='status'] {
  color: #277161;
}
.over,
[role='alert'] {
  color: #a53630;
}
[role='alert'] {
  font-size: 0.9rem;
}
button {
  border: 0;
  border-radius: 8px;
  padding: 0.65rem 1.1rem;
  color: white;
  background: var(--el-color-primary);
  font-weight: 600;
  cursor: pointer;
}
button:hover {
  background: #124563;
}
button:disabled {
  opacity: 0.65;
  cursor: wait;
}
.check {
  background: none;
  color: var(--el-color-primary);
  text-decoration: underline;
  text-underline-offset: 3px;
  padding: 0.35rem 0;
}
:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
}
</style>
