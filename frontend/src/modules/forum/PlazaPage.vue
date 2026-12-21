<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, ApiError, type Board, type CampusItem, type PostPage } from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import { useSessionStore } from '../auth/session'
import PostArticle from './PostArticle.vue'
import PostSearch from './PostSearch.vue'
import { hasFilters, readFilters } from './postSearch'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const boards = ref<Board[]>([])
const campuses = ref<CampusItem[]>([])
const posts = ref<PostPage>()
const loading = ref(false)
const error = ref('')
const searching = computed(() => hasFilters(route.query))
const allBoards = computed(() => searching.value && route.query.boardId === undefined)
const board = computed(() => {
  if (allBoards.value) return undefined
  if (route.query.boardId === undefined) return boards.value[0]
  return boards.value.find((item) => String(item.id) === route.query.boardId)
})
const filters = computed(() => readFilters(route.query, campuses.value))
const applied = computed(() => (typeof filters.value === 'string' ? undefined : filters.value))
const listQuery = computed(() => ({
  ...(board.value && { boardId: board.value.id }),
  ...applied.value,
}))
const filterSummary = computed(() => {
  if (!applied.value) return ''
  const { keyword, campus } = applied.value
  const name = campuses.value.find((item) => item.code === campus)?.name
  return [keyword && '“' + keyword + '”', name && name + '校区'].filter(Boolean).join(' · ')
})
const pages = computed(() => (posts.value ? Math.ceil(posts.value.total / posts.value.size) : 0))
const boardIcons = new Map<string, InstanceType<typeof AppIcon>['$props']['name']>([
  ['team-up', 'group'],
  ['study', 'book'],
  ['campus', 'coffee'],
  ['events', 'calendar'],
])

let request = 0
async function load(refresh = false) {
  const current = ++request
  loading.value = true
  error.value = ''
  posts.value = undefined
  try {
    if (refresh || !boards.value.length) {
      const [available, locations] = await Promise.all([api.boards(), api.campuses()])
      if (current !== request) return
      boards.value = available.items
      campuses.value = locations.items
    }
    if (!boards.value.length) return
    if (!board.value && !allBoards.value) {
      error.value = '板块不存在或已停用，请选择其他板块。'
      return
    }
    if (typeof filters.value === 'string') {
      error.value = filters.value
      return
    }
    const page = route.query.page === undefined ? 1 : Number(route.query.page)
    if (!Number.isSafeInteger(page) || page < 1) {
      error.value = '页码无效，请重新选择板块。'
      return
    }
    const result = await api.posts({ ...listQuery.value, page })
    if (current === request) posts.value = result
  } catch (cause) {
    if (current !== request) return
    if (cause instanceof ApiError) {
      if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
        session.user = null
        session.profile = null
        boards.value = []
        if (cause.status === 401) {
          await router.replace('/login')
          return
        }
      }
      error.value =
        cause.code === 'NOT_FOUND' ? '板块不存在或已停用，请选择其他板块。' : cause.message
    } else {
      error.value = '广场加载失败，请稍后重试。'
    }
  } finally {
    if (current === request) loading.value = false
  }
}

watch(
  () => route.query,
  () => load(),
  { immediate: true },
)
onBeforeUnmount(() => request++)
</script>

<template>
  <section class="plaza" aria-labelledby="plaza-heading">
    <div>
      <h1 id="plaza-heading">广场</h1>
      <nav class="boards" aria-label="校园板块">
        <RouterLink
          v-for="item in boards"
          :key="item.id"
          :to="{ name: 'home', query: { boardId: item.id, ...applied } }"
          :aria-current="item.id === board?.id ? 'page' : 'false'"
        >
          <AppIcon :name="boardIcons.get(item.code) ?? 'plaza'" />
          {{ item.name }}
        </RouterLink>
      </nav>
    </div>
    <div class="feed" :aria-busy="loading">
      <header v-if="board || (allBoards && boards.length)" class="page-heading">
        <div>
          <h2>{{ board?.name ?? '全部板块' }}</h2>
          <p>{{ board?.description ?? '在所有开放板块中查找帖子' }}</p>
        </div>
        <RouterLink
          v-if="posts && session.user?.status === 'ACTIVE'"
          class="compose"
          :to="{ name: 'post-new', query: { ...listQuery, page: route.query.page } }"
        >
          <AppIcon name="write" />发帖
        </RouterLink>
      </header>
      <PostSearch v-if="boards.length" :boards="boards" :campuses="campuses" @refresh="load()" />
      <div class="sheet">
        <p v-if="loading" role="status" class="notice">正在加载…</p>
        <div v-else-if="error" role="alert" class="notice">
          {{ error }}
          <button v-if="session.user" type="button" @click="load(true)">重试</button>
          <RouterLink v-else to="/login">重新登录</RouterLink>
        </div>
        <p v-else-if="!boards.length" role="status" class="notice">暂无可浏览的板块。</p>
        <template v-else-if="posts">
          <p v-if="!posts.total && searching" class="notice" role="status">
            没有找到符合条件的帖子。请更换关键词或调整筛选条件。
          </p>
          <p v-else-if="!posts.total" class="notice" role="status">本板块暂无帖子。</p>
          <div v-else-if="!posts.items.length" class="notice" role="status">
            这一页暂无帖子。
            <RouterLink :to="{ name: 'home', query: listQuery }">回到第一页</RouterLink>
          </div>
          <template v-else>
            <div class="summary">
              <strong>{{ searching ? filterSummary : '最新发布' }}</strong>
              <span role="status">共 {{ posts.total }} 篇帖子</span>
            </div>
            <PostArticle
              v-for="post in posts.items"
              :key="post.id"
              :post="post"
              :campus="campuses.find((item) => item.code === post.campus)?.name"
              :board="allBoards ? boards.find((item) => item.id === post.boardId)?.name : undefined"
            />
            <nav v-if="pages > 1" class="pages" aria-label="帖子分页">
              <RouterLink
                v-if="posts.page > 1"
                :to="{ name: 'home', query: { ...listQuery, page: posts.page - 1 } }"
                >上一页</RouterLink
              >
              <span>第 {{ posts.page }} / {{ pages }} 页</span>
              <RouterLink
                v-if="posts.page < pages"
                :to="{ name: 'home', query: { ...listQuery, page: posts.page + 1 } }"
                >下一页</RouterLink
              >
            </nav>
          </template>
        </template>
      </div>
    </div>
  </section>
</template>

<style scoped>
.plaza {
  display: grid;
  grid-template-columns: 208px minmax(0, 1fr);
  gap: 2.5rem;
}
h1,
h2 {
  font-size: 1.6rem;
  line-height: 1.35;
  letter-spacing: -0.02em;
}
h1 {
  margin: 0 0 1.5rem 0.9rem;
}
.boards {
  display: grid;
  gap: 0.35rem;
}
.boards a,
.compose {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  border-radius: 10px;
  padding: 0.85rem 1rem;
  text-decoration: none;
  color: #496575;
  overflow-wrap: anywhere;
}
.boards a:hover {
  background: #eaf0f3;
}
.boards a[aria-current='page'] {
  background: #dfeef4;
  color: #165472;
  font-weight: 650;
}
.boards .app-icon {
  width: 1.3rem;
  height: 1.3rem;
}
.page-heading,
.summary,
.pages {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  overflow-wrap: anywhere;
}
.page-heading {
  margin-bottom: 1.5rem;
}
h2 {
  margin-bottom: 0.35rem;
}
.compose {
  flex-shrink: 0;
  gap: 0.5rem;
  padding: 0.75rem 1.25rem;
  background: var(--el-color-primary);
  color: white;
  font-weight: 600;
}
.compose:hover {
  background: #124563;
}
.sheet {
  border-radius: 16px;
  background: white;
  border: 1px solid #dfe7ec;
}
.summary,
.pages {
  padding: 1rem 1.75rem;
  font-size: 0.9rem;
  font-weight: 600;
}
.summary span,
.pages span {
  flex-shrink: 0;
  font-size: 0.83rem;
  font-weight: 400;
  color: #607583;
}
.pages {
  justify-content: center;
  border-top: 1px solid #e7edf0;
}
.notice {
  text-align: center;
  padding: 5rem 1rem;
  margin: 0;
  color: #496575;
}
.notice button,
.notice a,
.pages a {
  cursor: pointer;
  background: none;
  border: none;
  padding: 0.5rem;
  color: var(--el-color-primary);
  text-decoration: underline;
  text-underline-offset: 3px;
}
@media (max-width: 800px) {
  .plaza {
    grid-template-columns: minmax(0, 1fr);
    gap: 1.5rem;
  }
  h1 {
    margin: 0 0 1rem;
  }
  .boards {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 0.15rem;
  }
  .boards a {
    flex-direction: column;
    gap: 0.4rem;
    padding: 0.65rem 0;
    font-size: 0.86rem;
  }
  .page-heading {
    margin-bottom: 1rem;
  }
  h2 {
    font-size: 1.2rem;
  }
  .page-heading p {
    font-size: 0.82rem;
  }
  .compose,
  .summary {
    padding: 0.7rem 1rem;
  }
}
</style>
