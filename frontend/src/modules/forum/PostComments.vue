<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api, ApiError, type CommentPage } from '../../api/client'
import ForumByline from './ForumByline.vue'

const props = defineProps<{ postId: number; authorId: number }>()
const emit = defineEmits<{ sessionError: [error: ApiError]; unavailable: []; total: [number] }>()
const route = useRoute()
const comments = ref<CommentPage>()
const retry = ref(0)
const failed = ref(false)
const page = computed(() => {
  const value = route.query.commentPage
  if (value === undefined) return 1
  if (typeof value !== 'string' || !/^\d+$/.test(value)) return null
  const parsed = Number(value)
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : null
})
const pages = computed(() =>
  comments.value ? Math.ceil(comments.value.total / comments.value.size) : 0,
)

function location(page: number) {
  return { query: { ...route.query, commentPage: page === 1 ? undefined : page } }
}

watch(
  [page, retry],
  async ([current], _, onCleanup) => {
    let stale = false
    onCleanup(() => {
      stale = true
    })
    comments.value = undefined
    failed.value = false
    if (!current) return
    try {
      const result = await api.listComments(props.postId, current)
      if (stale) return
      comments.value = result
      emit('total', result.total)
    } catch (cause) {
      if (stale) return
      if (
        cause instanceof ApiError &&
        (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')
      ) {
        emit('sessionError', cause)
      } else if (cause instanceof ApiError && cause.code === 'NOT_FOUND') {
        emit('unavailable')
      } else {
        failed.value = true
      }
    }
  },
  { immediate: true },
)
</script>

<template>
  <section id="comments" tabindex="-1" aria-labelledby="comments-heading">
    <h2 id="comments-heading">
      全部评论 <span v-if="comments">{{ comments.total }}</span>
    </h2>
    <div v-if="!page" class="notice" role="alert">
      评论页码无效。<RouterLink :to="location(1)">回到第一页</RouterLink>
    </div>
    <div v-else-if="failed" class="notice" role="alert">
      评论加载失败。<button type="button" @click="retry++">重试</button>
    </div>
    <div v-else-if="!comments" class="notice" role="status">正在加载评论…</div>
    <div v-else-if="!comments.items.length" class="notice" role="status">
      {{ comments.total ? '这一页暂无评论。' : '暂无评论。' }}
      <RouterLink v-if="comments.page > 1" :to="location(1)">回到第一页</RouterLink>
    </div>
    <template v-else>
      <ol>
        <li v-for="item in comments.items" :key="item.id">
          <div class="meta">
            <ForumByline :author="item.author" :created-at="item.createdAt" />
            <span v-if="item.author.id === authorId" class="original">楼主</span>
          </div>
          <p>{{ item.body }}</p>
        </li>
      </ol>
      <nav v-if="pages > 1" aria-label="评论分页">
        <RouterLink v-if="comments.page > 1" :to="location(comments.page - 1)">上一页</RouterLink>
        <span>第 {{ comments.page }} / {{ pages }} 页</span>
        <RouterLink v-if="comments.page < pages" :to="location(comments.page + 1)"
          >下一页</RouterLink
        >
      </nav>
    </template>
  </section>
</template>

<style scoped>
section {
  margin-top: 1.25rem;
  border: 1px solid #dfe7ec;
  background: white;
  border-radius: 16px;
  padding-inline: clamp(1.2rem, 4vw, 2.25rem);
}
h2 {
  margin: 0;
  padding: 1.2rem 0;
  font-size: 1.1rem;
}
h2 span {
  color: #607583;
  font-size: 0.9rem;
  margin-left: 0.25rem;
}
ol {
  padding: 0;
  margin: 0;
  list-style: none;
}
li,
.notice,
nav {
  border-top: 1px solid #e7edf0;
  padding-block: 1.2rem;
}
.meta,
nav {
  display: flex;
  align-items: center;
  gap: 1rem;
}
.original {
  flex-shrink: 0;
  font-size: 0.76rem;
  color: #165472;
  background: #eaf4fa;
  padding: 0.18rem 0.45rem;
  border-radius: 6px;
}
p {
  margin: 0.6rem 0 0;
  font-size: 0.95rem;
  line-height: 1.75;
  color: #29495d;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
nav,
.notice {
  justify-content: center;
  text-align: center;
  color: #607583;
  font-size: 0.9rem;
}
a,
button {
  cursor: pointer;
  border: 0;
  background: none;
  color: var(--el-color-primary);
  text-decoration: underline;
  text-underline-offset: 3px;
}
</style>
