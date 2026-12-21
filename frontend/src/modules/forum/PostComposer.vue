<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  api,
  ApiError,
  type Board,
  type CampusItem,
  type Post,
  type PostInput,
} from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import { plazaQuery } from './postSearch'

const props = defineProps<{ boards: Board[]; campuses: CampusItem[]; post?: Post }>()
const emit = defineEmits<{ sessionError: [error: ApiError] }>()
const route = useRoute()
const router = useRouter()
const original = props.post
const initial = props.boards.find((item) =>
  original ? item.id === original.boardId : String(item.id) === route.query.boardId,
)
const available = ref(props.boards)
const boardId = ref(initial?.id)
const campus = ref<PostInput['campus'] | undefined>(original?.campus)
const title = ref(original?.title ?? '')
const body = ref(original?.body ?? '')
const titleLength = computed(() => Array.from(title.value.trim()).length)
const bodyLength = computed(() => Array.from(body.value).length)
const sending = ref(false)
const error = ref(
  (original || route.query.boardId !== undefined) && !initial
    ? '板块不存在或已停用，请重新选择。'
    : '',
)
const submitLabel = computed(() => {
  if (original) return sending.value ? '保存中…' : '保存修改'
  return sending.value ? '发布中…' : '发布帖子'
})
const uncertainBoard = ref<number>()
let disposed = false
onBeforeUnmount(() => {
  disposed = true
})

async function submit() {
  if (sending.value) return
  error.value = ''
  if (!boardId.value || !campus.value) {
    error.value = '请选择板块和校区。'
    return
  }
  if (!titleLength.value || titleLength.value > 120) {
    error.value = '标题须为 1–120 个字。'
    return
  }
  if (!body.value.trim() || bodyLength.value > 20000) {
    error.value = '正文不能为空或超过 20000 个字。'
    return
  }

  sending.value = true
  uncertainBoard.value = undefined
  try {
    const input: PostInput = {
      title: title.value.trim(),
      body: body.value,
      boardId: boardId.value,
      campus: campus.value,
    }
    const post = original ? await api.updatePost(original.id, input) : await api.createPost(input)
    if (!disposed) {
      await router.replace({
        name: 'post-detail',
        params: { postId: post.id },
        query: {
          ...(original?.boardId === post.boardId
            ? plazaQuery(route.query, post.boardId)
            : { boardId: post.boardId }),
          commentPage: original ? route.query.commentPage : undefined,
        },
      })
    }
  } catch (cause) {
    if (disposed) return
    if (cause instanceof ApiError && cause.status < 500) {
      if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
        emit('sessionError', cause)
      } else if (cause.code === 'NOT_FOUND' && original) {
        error.value = '原帖不可见或板块已停用，请先查看原帖并确认所选板块。'
      } else if (cause.code === 'NOT_FOUND') {
        available.value = available.value.filter((item) => item.id !== boardId.value)
        boardId.value = undefined
        error.value = '板块不存在或已停用，请重新选择。'
      } else {
        error.value = cause.message
      }
    } else {
      uncertainBoard.value = boardId.value
      error.value = original
        ? '暂时无法确认保存结果，请先查看帖子，避免覆盖更新。'
        : '暂时无法确认发布结果，请先查看板块，避免重复发布。'
    }
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <form novalidate :aria-busy="sending" @submit.prevent="submit">
    <div class="tags">
      <div>
        <label for="post-board">板块</label>
        <select id="post-board" v-model="boardId" required :disabled="sending">
          <option :value="undefined" disabled>选择板块</option>
          <option v-for="item in available" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
      </div>
      <div>
        <label for="post-campus">校区</label>
        <select id="post-campus" v-model="campus" required :disabled="sending">
          <option :value="undefined" disabled>选择校区</option>
          <option v-for="item in campuses" :key="item.code" :value="item.code">
            {{ item.name }}
          </option>
        </select>
      </div>
    </div>
    <div>
      <div class="caption">
        <label for="post-title">标题</label>
        <span id="title-count" :class="{ over: titleLength > 120 }">{{ titleLength }} / 120</span>
      </div>
      <input
        id="post-title"
        v-model="title"
        aria-describedby="title-count"
        required
        placeholder="用一句话概括想讨论的事"
        :disabled="sending"
      />
    </div>
    <div>
      <div class="caption">
        <label for="post-body">正文</label>
        <span id="body-count" :class="{ over: bodyLength > 20000 }">{{ bodyLength }} / 20000</span>
      </div>
      <textarea
        id="post-body"
        v-model="body"
        aria-describedby="body-count"
        rows="8"
        required
        placeholder="写下具体内容，例如活动时间、地点或组队需求…"
        :disabled="sending"
      />
    </div>
    <div v-if="error" role="alert">
      {{ error }}
      <RouterLink
        v-if="original"
        :to="{ name: 'post-detail', params: { postId: original.id } }"
        target="_blank"
        rel="noopener"
        >查看帖子（新窗口）</RouterLink
      >
      <RouterLink
        v-else-if="uncertainBoard"
        :to="{ name: 'home', query: { boardId: uncertainBoard } }"
        target="_blank"
        rel="noopener"
        >查看板块（新窗口）</RouterLink
      >
    </div>
    <footer>
      <template v-if="original">
        <RouterLink
          v-if="!sending"
          :to="{ name: 'post-detail', params: { postId: original.id }, query: route.query }"
          replace
          >取消编辑</RouterLink
        >
        <span v-else>正在保存修改…</span>
      </template>
      <span v-else>发布后，所有已登录的同学都能看到这篇帖子。</span>
      <button type="submit" :disabled="sending || !available.length">
        <AppIcon name="write" />{{ submitLabel }}
      </button>
    </footer>
  </form>
</template>

<style scoped>
form {
  display: grid;
  gap: 1.4rem;
  padding: clamp(1.1rem, 4vw, 2rem);
}
.tags {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1rem;
}
.caption,
footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1rem;
}
label {
  font-size: 0.95rem;
  font-weight: 600;
}
a {
  color: var(--el-color-primary);
  font-size: 0.9rem;
  text-underline-offset: 3px;
}
span {
  font-size: 0.82rem;
  color: #607583;
  line-height: 1.6;
}
input,
textarea,
select {
  display: block;
  width: 100%;
  margin-top: 0.55rem;
  border: 1px solid #bccdd7;
  border-radius: 8px;
  color: inherit;
  font: inherit;
  padding: 0.75rem;
}
textarea {
  line-height: 1.7;
  resize: vertical;
  min-height: 9rem;
}
:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 2px;
}
.over,
[role='alert'] {
  color: #a53630;
}
[role='alert'] {
  font-size: 0.9rem;
  line-height: 1.6;
}
button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  flex-shrink: 0;
  padding: 0.8rem 1.35rem;
  font-weight: 600;
  color: white;
  border: none;
  border-radius: 10px;
  background: var(--el-color-primary);
  cursor: pointer;
}
button:hover {
  background: #124563;
}
button:disabled {
  opacity: 0.65;
  cursor: wait;
}
@media (max-width: 520px) {
  footer {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
