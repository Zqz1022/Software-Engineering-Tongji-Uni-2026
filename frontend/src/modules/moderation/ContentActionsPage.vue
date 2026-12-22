<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  api,
  ApiError,
  type ContentActivityPage,
  type ManagedContentDetail,
} from '../../api/client'
import { useSessionStore } from '../auth/session'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const activities = ref<ContentActivityPage>()
const detail = ref<ManagedContentDetail>()
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const reason = ref('')
const retry = ref(0)
const isDetail = computed(() => route.params.targetId !== undefined)
const page = computed(() => Number(route.query.page ?? 1))
const pages = computed(() =>
  Math.max(1, Math.ceil((activities.value?.total ?? 0) / (activities.value?.size ?? 20))),
)
const kinds = { POST: '帖子', COMMENT: '评论' }
const states = { VISIBLE: '未隐藏', HIDDEN: '已隐藏', DELETED: '已删除' }
const actions = {
  HIDE: '直接隐藏',
  RESTORE: '恢复展示',
  CLOSE_COMMENTS: '关闭评论',
  OPEN_COMMENTS: '开放评论',
  RESOLVE_REPORT_HIDE_CONTENT: '举报成立，隐藏内容',
  RESOLVE_REPORT_DISMISS: '驳回举报',
  RESOLVE_REPORT_NO_ACTION: '核查完成，未处置（历史记录）',
}
const valid = computed(
  () =>
    detail.value?.canRestore &&
    !!reason.value.trim() &&
    [...reason.value].length <= 1000 &&
    !saving.value,
)
const time = (value: string) => new Date(value).toLocaleString('zh-CN')
function denied(cause: unknown) {
  if (cause instanceof ApiError && [401, 403].includes(cause.status)) {
    detail.value = undefined
    activities.value = undefined
    session.permissions = null
    if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
      session.user = null
      session.profile = null
      void router.replace('/login')
    }
  }
}
watch(
  [() => route.fullPath, retry],
  async (_, __, onCleanup) => {
    let stale = false
    onCleanup(() => {
      stale = true
    })
    detail.value = undefined
    activities.value = undefined
    reason.value = ''
    error.value = ''
    loading.value = true
    try {
      if (!Number.isSafeInteger(page.value) || page.value < 1 || Array.isArray(route.query.page))
        throw new Error('页码不正确。')
      if (isDetail.value) {
        const type = route.params.targetType
        const id = Number(route.params.targetId)
        if ((type !== 'POST' && type !== 'COMMENT') || !Number.isSafeInteger(id) || id < 1)
          throw new Error('内容地址不正确。')
        const [content, history] = await Promise.all([
          api.managedContent(type, id),
          api.contentActions(page.value, { targetType: type, targetId: id }),
        ])
        if (!stale) {
          detail.value = content
          activities.value = history
        }
      } else {
        const history = await api.contentActions(page.value)
        if (!stale) activities.value = history
      }
    } catch (cause) {
      if (!stale) {
        denied(cause)
        error.value = cause instanceof Error ? cause.message : '加载失败，请重试。'
      }
    } finally {
      if (!stale) loading.value = false
    }
  },
  { immediate: true },
)

async function restore() {
  const current = detail.value
  if (!valid.value || !current?.restoreAuditId) return
  const path = route.fullPath
  saving.value = true
  error.value = ''
  try {
    await api.moderateContent({
      targetType: current.content.targetType,
      targetId: current.content.targetId,
      action: 'RESTORE',
      reason: reason.value,
      expectedHideAuditId: current.restoreAuditId,
    })
    if (route.fullPath !== path) return
    ElMessage.success({ message: '内容已恢复展示，处理记录已保存。', duration: 3000 })
    retry.value++
  } catch (cause) {
    if (route.fullPath !== path) return
    denied(cause)
    if (cause instanceof ApiError && cause.status === 409) {
      ElMessage.warning({ message: '内容或处理记录已变化，请重新核查后再操作。', duration: 3000 })
      retry.value++
    } else error.value = cause instanceof Error ? cause.message : '恢复失败，请重试。'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="content-actions" :aria-busy="loading">
    <header class="page-heading">
      <div>
        <h1>{{ isDetail ? '内容与处理记录' : '处理记录' }}</h1>
        <p>查看直接管理与举报处置的操作、理由和结果。</p>
      </div>
      <RouterLink v-if="isDetail" to="/moderation/actions">返回处理记录</RouterLink>
      <button type="button" :disabled="loading || saving" @click="retry++">刷新</button>
    </header>
    <p v-if="loading" role="status">正在加载…</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <article v-if="detail" class="content-detail panel">
      <div class="row">
        <h2>{{ detail.content.authorName }}的{{ kinds[detail.content.targetType] }}</h2>
        <span class="badge">{{ states[detail.content.visibility] }}</span>
      </div>
      <p class="muted">{{ detail.content.boardName }} · {{ time(detail.content.createdAt) }}</p>
      <h3 v-if="detail.content.targetType === 'POST'">{{ detail.content.label }}</h3>
      <p class="content-body">{{ detail.content.body }}</p>
      <p v-if="!detail.content.boardEnabled" class="muted">所属板块已停用。</p>
      <p
        v-if="
          detail.content.targetType === 'COMMENT' && detail.content.parentVisibility !== 'VISIBLE'
        "
        class="muted"
      >
        所属帖子当前不可见。
      </p>
      <RouterLink v-if="detail.targetUrl" :to="detail.targetUrl">查看原位置</RouterLink>
      <form v-if="detail.canRestore" class="restore-form" @submit.prevent="restore">
        <h3>恢复展示</h3>
        <p>确认此内容可以重新展示后，请填写复核理由。原处理记录与举报结论会保留。</p>
        <label for="restore-reason">恢复理由</label>
        <textarea id="restore-reason" v-model="reason" rows="3" required :disabled="saving" />
        <span class="muted">{{ [...reason].length }} / 1000 字</span>
        <button type="submit" class="primary" :disabled="!valid">
          {{ saving ? '正在恢复…' : '确认恢复展示' }}
        </button>
      </form>
      <p v-else-if="detail.content.visibility !== 'VISIBLE'" class="restore-blocked">
        {{ detail.restoreBlockedReason }}
      </p>
    </article>
    <template v-if="!loading && activities">
      <h2 v-if="isDetail">操作历史</h2>
      <p v-if="!activities.items.length" role="status">暂无处理记录。</p>
      <ol class="activity-list">
        <li v-for="item in activities.items" :key="item.id" class="panel">
          <RouterLink
            v-if="!isDetail"
            class="target-link"
            :to="'/moderation/content/' + item.targetType + '/' + item.targetId"
            >{{ item.targetAuthorName }}的{{ kinds[item.targetType] }}：{{
              item.targetLabel
            }}</RouterLink
          >
          <div class="row">
            <strong>{{ actions[item.action] }}</strong><time :datetime="item.createdAt">{{
              time(item.createdAt)
            }}</time>
          </div>
          <p class="muted">操作人：{{ item.actorName }} · {{ item.boardName }}</p>
          <p class="action-reason">{{ item.reason }}</p>
        </li>
      </ol>
      <nav v-if="activities.total || page > 1" class="pagination" aria-label="处理记录分页">
        <RouterLink v-if="page > 1" :to="{ query: { page: Math.min(page - 1, pages) } }"
          >上一页</RouterLink
        >
        <span>第 {{ page }} / {{ pages }} 页</span
        ><RouterLink v-if="page < pages" :to="{ query: { page: page + 1 } }">下一页</RouterLink>
      </nav>
    </template>
  </section>
</template>

<style scoped>
.content-actions {
  max-width: 860px;
  margin: auto;
}
header,
.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 0.8rem;
}
h1 {
  font-size: 1.6rem;
}
h2 {
  font-size: 1.2rem;
  margin-bottom: 0.6rem;
}
h3 {
  font-size: 1rem;
}
a {
  color: var(--el-color-primary);
  text-underline-offset: 3px;
}
.panel {
  background: white;
  border: 1px solid #dfe7ec;
  border-radius: 12px;
  padding: 1.5rem;
  margin-bottom: 1rem;
  overflow-wrap: anywhere;
}
.badge {
  font-size: 0.85rem;
  padding: 0.3rem 0.65rem;
  background: #eef5f8;
  border-radius: 6px;
}
.content-body,
.action-reason {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.content-body {
  padding: 1rem;
  border-radius: 8px;
  background: #f4f8fa;
}
.restore-form {
  display: grid;
  gap: 0.75rem;
  margin-top: 1.5rem;
  padding-top: 1.5rem;
  border-top: 1px solid #e0e8ec;
}
.restore-form h3,
.restore-form p {
  margin: 0;
}
.restore-form p,
.restore-blocked,
.muted,
time {
  font-size: 0.85rem;
  color: #607583;
}
.restore-blocked {
  margin-top: 1.25rem;
}
textarea,
button {
  font: inherit;
  color: #27566e;
  background: white;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  padding: 0.5rem 0.75rem;
}
textarea {
  width: 100%;
  resize: vertical;
}
button {
  cursor: pointer;
}
button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
.primary {
  justify-self: start;
  background: var(--el-color-primary);
  color: white;
}
.activity-list {
  list-style: none;
  padding: 0;
}
.target-link {
  display: block;
  margin-bottom: 1rem;
  font-weight: 600;
}
.activity-list p:last-child {
  margin-bottom: 0;
}
.pagination {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 1rem;
  padding: 1rem;
}
@media (max-width: 760px) {
  .panel {
    padding: 1rem;
  }
}
</style>
