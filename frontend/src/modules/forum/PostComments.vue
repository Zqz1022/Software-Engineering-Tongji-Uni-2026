<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, ApiError, type CommentPage } from '../../api/client'
import ReportButton from '../moderation/ReportButton.vue'
import ModerateContentButton from '../moderation/ModerateContentButton.vue'
import CommentComposer from './CommentComposer.vue'
import DeleteContentButton from './DeleteContentButton.vue'
import ForumByline from './ForumByline.vue'

const props = defineProps<{
  postId: number
  boardId: number
  authorId: number
  canComment: boolean
}>()
const emit = defineEmits<{
  sessionError: [error: ApiError]
  unavailable: []
  total: [number]
  closed: []
}>()
const route = useRoute()
const router = useRouter()
const comments = ref<CommentPage>()
let latest: { id?: number } | undefined
const retry = ref(0)
const failed = ref(false)
const notice = ref('')
let afterRemoval = false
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

function denied(cause: ApiError) {
  if (cause.code === 'NOT_FOUND') emit('unavailable')
  else emit('sessionError', cause)
}

function showLatest(id?: number) {
  afterRemoval = false
  latest = { id }
  const current = comments.value
  const target = current ? Math.floor(current.total / current.size) + 1 : 1
  if (target === page.value) retry.value++
  else void router.replace(location(target))
}

function refreshAfterModeration() {
  afterRemoval = true
  retry.value++
}

function refreshAfterRemoval(deleted: boolean) {
  notice.value = deleted ? '评论已删除' : '该评论已不存在'
  if (comments.value) emit('total', comments.value.total - 1)
  afterRemoval = true
  retry.value++
}

watch(
  [page, retry, () => route.hash],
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
      emit('total', result.total)
      if (afterRemoval) {
        // Other readers may have added or removed replies since the confirmation.
        afterRemoval = false
        const last = Math.max(1, Math.ceil(result.total / result.size))
        if (current > last) {
          void router.replace(location(last))
          return
        }
      }
      comments.value = result
      if (/^#comment-[0-9]+$/.test(route.hash)) {
        await nextTick()
        if (!stale)
          document.getElementById(route.hash.slice(1))?.scrollIntoView({ block: 'center' })
      }
      if (latest) {
        // The previous total can be stale if another reader has just commented.
        const id = latest.id
        const last = Math.max(1, pages.value)
        if (last !== current && !result.items.some((item) => item.id === id)) {
          void router.replace(location(last))
          return
        }
        latest = undefined
        await nextTick()
        const target = id ?? result.items.at(-1)?.id
        if (!stale && target)
          document.getElementById(`comment-${target}`)?.scrollIntoView({ block: 'nearest' })
      }
    } catch (cause) {
      if (stale) return
      if (
        cause instanceof ApiError &&
        (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED' || cause.code === 'NOT_FOUND')
      ) {
        denied(cause)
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
    <CommentComposer
      v-model:notice="notice"
      :post-id="postId"
      :allowed="canComment"
      @published="showLatest"
      @check="showLatest()"
      @denied="denied"
      @closed="emit('closed')"
    />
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
        <li v-for="item in comments.items" :id="`comment-${item.id}`" :key="item.id">
          <div class="meta">
            <ForumByline :author="item.author" :created-at="item.createdAt" />
            <span v-if="item.author.id === authorId" class="original">楼主</span>
            <ReportButton
              v-if="item.canReport"
              target-type="COMMENT"
              :target-id="item.id"
              label="举报评论"
            />
            <ModerateContentButton
              target-type="COMMENT"
              :target-id="item.id"
              :board-id="boardId"
              @changed="refreshAfterModeration"
            />
            <DeleteContentButton
              kind="comment"
              :id="item.id"
              :author-id="item.author.id"
              :can-delete="item.canDelete"
              @deleted="refreshAfterRemoval(true)"
              @missing="refreshAfterRemoval(false)"
              @session-error="emit('sessionError', $event)"
            />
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
li:target {
  background: #fff5dc;
  outline: 2px solid #e2be79;
  outline-offset: 0.5rem;
  border-radius: 4px;
}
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
.meta {
  flex-wrap: wrap;
  gap: 0.5rem;
}
.meta :deep(button) {
  margin-left: auto;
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
