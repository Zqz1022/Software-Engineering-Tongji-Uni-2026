<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, ApiError, type Board, type CampusItem, type Post } from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import { useSessionStore } from '../auth/session'
import StartChatButton from '../chat/StartChatButton.vue'
import ReportButton from '../moderation/ReportButton.vue'
import ModerateContentButton from '../moderation/ModerateContentButton.vue'
import PostComposer from './PostComposer.vue'
import PostArticle from './PostArticle.vue'
import PostComments from './PostComments.vue'
import DeleteContentButton from './DeleteContentButton.vue'
import { plazaQuery } from './postSearch'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const boards = ref<Board[]>([])
const campuses = ref<CampusItem[]>([])
const post = ref<Post>()
const loading = ref(false)
const error = ref('')
const creating = computed(() => route.name === 'post-new')
const editing = computed(() => route.name === 'post-edit')
const canEdit = computed(
  () =>
    active.value && post.value?.permissions.canEdit && post.value.author.id === session.user?.id,
)
const board = computed(() => boards.value.find((item) => item.id === post.value?.boardId))
const campus = computed(() => campuses.value.find((item) => item.code === post.value?.campus))
const retry = ref(0)
const active = computed(() => session.user?.status === 'ACTIVE')
const canComment = computed(
  () => active.value && !!post.value?.commentsEnabled && post.value.permissions.canComment,
)

function postDeleted() {
  const query = plazaQuery(route.query, post.value?.boardId)
  post.value = undefined
  ElMessage.success('帖子已删除')
  void router.replace({ name: 'home', query })
}

function unavailable() {
  post.value = undefined
  error.value = '帖子不存在或已不可见。'
}

function sessionError(cause: ApiError) {
  session.user = null
  session.profile = null
  post.value = undefined
  error.value = cause.message
  if (cause.status === 401) void router.replace('/login')
}

watch(
  [() => route.path, () => route.query.boardId, retry],
  async (_, __, onCleanup) => {
    let stale = false
    onCleanup(() => {
      stale = true
    })
    loading.value = true
    error.value = ''
    post.value = undefined
    try {
      const id = Number(route.params.postId)
      if (!creating.value && (!Number.isSafeInteger(id) || id < 1)) {
        error.value = '帖子编号无效。'
        return
      }
      const [available, locations, detail] = await Promise.all([
        api.boards(),
        api.campuses(),
        creating.value ? undefined : api.getPost(id),
      ])
      if (stale) return
      boards.value = available.items
      campuses.value = locations.items
      post.value = detail
    } catch (cause) {
      if (stale) return
      if (
        cause instanceof ApiError &&
        (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')
      ) {
        sessionError(cause)
      } else if (cause instanceof ApiError && cause.code === 'NOT_FOUND') unavailable()
      else error.value = '加载失败，请稍后重试。'
    } finally {
      if (!stale) loading.value = false
    }
  },
  { immediate: true },
)
</script>

<template>
  <section class="entry" :aria-busy="loading">
    <header>
      <h1>{{ creating ? '发布帖子' : editing ? '编辑帖子' : '帖子详情' }}</h1>
      <RouterLink
        :to="{
          name: 'home',
          query: plazaQuery(route.query, post?.boardId),
        }"
        >返回广场</RouterLink
      >
    </header>
    <div class="sheet">
      <p v-if="loading" role="status">正在加载…</p>
      <p v-else-if="error" role="alert">
        {{ error }}
        <button v-if="session.user" type="button" @click="retry++">重试</button>
        <RouterLink v-else to="/login">重新登录</RouterLink>
      </p>
      <template v-else-if="creating || editing">
        <p v-if="editing && !canEdit" role="alert">
          只能编辑本人发布的帖子。
          <RouterLink :to="{ name: 'post-detail', params: route.params, query: route.query }"
            >返回详情</RouterLink
          >
        </p>
        <p v-else-if="!boards.length || !campuses.length" role="status">暂无可用的板块或校区。</p>
        <PostComposer
          v-else
          :boards="boards"
          :campuses="campuses"
          :post="post"
          @session-error="sessionError"
        />
      </template>
      <PostArticle v-else-if="post" :post="post" :campus="campus?.name" :board="board?.name">
        <a v-if="canComment" class="comments" href="#comments">
          <AppIcon name="comment" />{{ post.commentCount }} 条评论
        </a>
        <span v-else>{{ post.commentsEnabled ? '暂不可评论' : '已关闭评论' }}</span>
        <RouterLink
          v-if="canEdit"
          class="edit"
          :to="{ name: 'post-edit', params: { postId: post.id }, query: route.query }"
        >
          <AppIcon name="write" />编辑帖子
        </RouterLink>
        <StartChatButton
          :target-user-id="post.author.id"
          @session-error="sessionError"
          :disabled="
            !active || !post.permissions.canChatWithAuthor || post.author.id === session.user?.id
          "
        />
        <ReportButton
          v-if="active && post.permissions.canReport"
          :key="post.id"
          target-type="POST"
          :target-id="post.id"
          label="举报帖子"
        />
        <ModerateContentButton
          target-type="POST"
          :target-id="post.id"
          :board-id="post.boardId"
          :comments-enabled="post.commentsEnabled"
          @changed="retry++"
        />
        <DeleteContentButton
          kind="post"
          :id="post.id"
          :author-id="post.author.id"
          :can-delete="post.permissions.canDelete"
          @deleted="postDeleted"
          @missing="unavailable"
          @session-error="sessionError"
        />
      </PostArticle>
    </div>
    <PostComments
      v-if="post && !editing"
      :key="post.id"
      :post-id="post.id"
      :board-id="post.boardId"
      :author-id="post.author.id"
      :can-comment="canComment"
      @closed="post.commentsEnabled = false"
      @total="post.commentCount = $event"
      @session-error="sessionError"
      @unavailable="unavailable"
    />
  </section>
</template>

<style scoped>
.entry {
  max-width: 820px;
  margin: auto;
}
header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 1.5rem;
}
h1 {
  margin: 0;
  font-size: 1.6rem;
}
.sheet {
  border: 1px solid #dfe7ec;
  background: white;
  border-radius: 16px;
}
.edit,
.comments {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  text-decoration: none;
}
.edit:hover,
.comments:hover {
  text-decoration: underline;
}
p {
  margin: 0;
  padding: 3rem 1rem;
  text-align: center;
}
a,
button {
  font-size: 0.9rem;
  color: var(--el-color-primary);
  text-underline-offset: 3px;
}
button {
  background: none;
  border: 0;
  cursor: pointer;
  text-decoration: underline;
}
</style>
