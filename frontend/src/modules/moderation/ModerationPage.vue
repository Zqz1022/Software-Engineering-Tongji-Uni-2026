<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import {
  api,
  ApiError,
  type ReportQueue,
  type ReportEvidence,
  type ReportResolution,
} from '../../api/client'
import { useSessionStore } from '../auth/session'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const queue = ref<ReportQueue>()
const evidence = ref<ReportEvidence>()
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const retry = ref(0)
const reason = ref('')
const action = ref<ReportResolution['action'] | ''>('')
const detail = computed(() => route.params.targetId !== undefined)
const target = computed(() => evidence.value?.target)
const page = computed(() => Number(route.query.page ?? 1))
const filter = computed(() => String(route.query.status ?? 'OPEN'))
const statuses = { OPEN: '待处理', RESOLVED: '举报成立', REJECTED: '已驳回' }
const outcomes = { HIDE_CONTENT: '举报成立，隐藏内容', DISMISS: '驳回举报' }
const kinds = { POST: '帖子', COMMENT: '评论' }
const title = (item: { targetAuthorName: string; targetType: keyof typeof kinds }) =>
  '对' + item.targetAuthorName + '的' + kinds[item.targetType] + '的举报'
const pages = computed(() =>
  Math.max(1, Math.ceil((queue.value?.total ?? 0) / (queue.value?.size ?? 20))),
)
const pendingIds = computed(
  () =>
    evidence.value?.reports.filter((item) => item.status === 'OPEN').map((item) => item.id) ?? [],
)
const canSubmit = computed(
  () =>
    !!action.value &&
    !!reason.value.trim() &&
    [...reason.value].length <= 1000 &&
    !!pendingIds.value.length &&
    !saving.value,
)
const time = (value: string) => new Date(value).toLocaleString('zh-CN')

function denied(cause: unknown) {
  if (cause instanceof ApiError && (cause.status === 401 || cause.status === 403)) {
    session.permissions = null
    if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
      session.user = null
      session.profile = null
      if (cause.status === 401) void router.replace('/login')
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
    queue.value = undefined
    evidence.value = undefined
    error.value = ''
    action.value = ''
    reason.value = ''
    loading.value = true
    try {
      if (detail.value) {
        const id = Number(route.params.targetId)
        const type = route.params.targetType
        if (!Number.isSafeInteger(id) || id < 1 || (type !== 'POST' && type !== 'COMMENT'))
          throw new Error('举报对象地址无效。')
        const result = await api.reportEvidence(type, id)
        if (!stale) evidence.value = result
      } else {
        if (
          !Number.isSafeInteger(page.value) ||
          page.value < 1 ||
          Array.isArray(route.query.page) ||
          Array.isArray(route.query.status) ||
          (filter.value !== 'ALL' && !Object.hasOwn(statuses, filter.value))
        )
          throw new Error('筛选条件或页码无效。')
        const result = await api.moderationReports(
          page.value,
          filter.value === 'ALL' ? undefined : (filter.value as keyof typeof statuses),
        )
        if (!stale) queue.value = result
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

async function resolve() {
  if (!target.value || !canSubmit.value || !action.value) return
  const { targetType, targetId } = target.value
  const path = route.fullPath
  saving.value = true
  error.value = ''
  try {
    const result = await api.resolveReport(targetType, targetId, {
      action: action.value,
      reason: reason.value,
      reportIds: [...pendingIds.value],
    })
    if (route.fullPath !== path) return
    evidence.value = result
    action.value = ''
    reason.value = ''
    ElMessage.success({ message: '处理结果已保存。', duration: 3000 })
  } catch (cause) {
    if (route.fullPath !== path) return
    denied(cause)
    if (cause instanceof ApiError && cause.code === 'REPORT_SET_CHANGED') {
      ElMessage.warning({ message: '举报已新增、撤回或处理，请重新核查。', duration: 3000 })
      retry.value++
    } else {
      if (cause instanceof ApiError && [401, 403, 404].includes(cause.status))
        evidence.value = undefined
      error.value = cause instanceof Error ? cause.message : '保存失败，请重试。'
    }
  } finally {
    saving.value = false
  }
}
function changeStatus(event: Event) {
  void router.push({
    path: '/moderation',
    query: { status: (event.target as HTMLSelectElement).value },
  })
}
</script>

<template>
  <section class="moderation" :aria-busy="loading">
    <header>
      <div>
        <h1>{{ detail ? '核查举报' : '举报管理' }}</h1>
        <p>按被举报内容统一核查，同一内容的举报合并处理。</p>
      </div>
      <RouterLink v-if="detail" to="/moderation">返回举报队列</RouterLink>
      <button type="button" :disabled="loading || saving" @click="retry++">刷新</button>
    </header>
    <label v-if="!detail" class="filter"
      >处理状态<select :value="filter" :disabled="loading" @change="changeStatus">
        <option v-for="(label, value) in statuses" :key="value" :value="value">{{ label }}</option>
        <option value="ALL">全部状态</option>
      </select></label
    >
    <p v-if="loading" role="status">正在加载…</p>
    <p v-if="error" role="alert">
      {{ error }} <button type="button" :disabled="saving" @click="retry++">重试</button>
    </p>
    <article v-if="!loading && target && evidence" class="detail">
      <div class="heading">
        <h2>{{ title(target) }}</h2>
        <span class="badge">{{ statuses[target.status] }}</span>
      </div>
      <RouterLink :to="'/moderation/content/' + target.targetType + '/' + target.targetId"
        >查看内容状态与处理记录</RouterLink
      >
      <dl>
        <dt>举报对象</dt>
        <dd>
          <RouterLink v-if="evidence.targetUrl" :to="evidence.targetUrl">{{
            evidence.targetLabel
          }}</RouterLink><span v-else>{{ evidence.targetLabel }}</span>
        </dd>
        <dt>举报数量</dt>
        <dd>{{ target.reportCount }} 条有效举报，其中 {{ target.pendingCount }} 条待处理</dd>
      </dl>
      <details class="reasons">
        <summary>举报原因（{{ evidence.reports.length }} 条）</summary>
        <article v-for="item in evidence.reports" :key="item.id" class="reason">
          <div class="heading">
            <time :datetime="item.createdAt">{{ time(item.createdAt) }}</time><span class="badge">{{
              statuses[item.status]
            }}</span>
          </div>
          <p class="text">{{ item.reason }}</p>
          <details class="snapshot">
            <summary>举报时的内容</summary>
            <p class="text">{{ item.contentSnapshot }}</p>
          </details>
          <dl v-if="item.outcome">
            <dt>处理结果</dt>
            <dd>{{ outcomes[item.outcome] }}</dd>
            <dt>处理说明</dt>
            <dd class="text">{{ item.resolutionReason }}</dd>
            <template v-if="item.resolvedAt"
              ><dt>处理时间</dt>
              <dd>{{ time(item.resolvedAt) }}</dd></template
            >
          </dl>
        </article>
      </details>
      <form v-if="pendingIds.length" @submit.prevent="resolve">
        <h3>统一处理 {{ pendingIds.length }} 条待处理举报</h3>
        <label for="resolution-action">处理方式</label>
        <select id="resolution-action" v-model="action" :disabled="saving" required>
          <option value="" disabled>请选择处理方式</option>
          <option value="HIDE_CONTENT">举报成立，隐藏内容</option>
          <option value="DISMISS">驳回举报</option>
        </select>
        <p v-if="action === 'HIDE_CONTENT'" class="hint">
          隐藏此内容，并向内容作者发送一条系统消息说明处理原因。
        </p>
        <label for="resolution-reason">处理理由</label>
        <textarea
          id="resolution-reason"
          v-model="reason"
          :disabled="saving"
          rows="4"
          required
          placeholder="说明核查依据与处理原因。举报成立时，内容作者也会收到此说明。"
        />
        <span class="hint">{{ [...reason].length }} / 1000 字</span>
        <button class="primary" type="submit" :disabled="!canSubmit">
          {{ saving ? '正在保存…' : '确认处理' }}
        </button>
      </form>
    </article>
    <template v-else-if="!loading && queue">
      <p v-if="!queue.items.length" role="status">当前筛选下没有被举报内容。</p>
      <ol>
        <li v-for="item in queue.items" :key="item.targetType + ':' + item.targetId">
          <RouterLink
            :to="'/moderation/reports/' + item.targetType + '/' + item.targetId"
            class="queue-card"
          >
            <div class="heading">
              <strong>{{ title(item) }}</strong><span class="badge">{{
                statuses[item.status]
              }}</span>
            </div>
            <p class="hint">{{ item.reportCount }} 条有效举报 · {{ item.pendingCount }} 条待处理</p>
            <time :datetime="item.lastReportedAt">最近举报 {{ time(item.lastReportedAt) }}</time>
          </RouterLink>
        </li>
      </ol>
      <nav v-if="queue.total || page > 1" aria-label="举报队列分页">
        <RouterLink
          v-if="page > 1"
          :to="{ query: { status: filter, page: Math.min(page - 1, pages) } }"
          >上一页</RouterLink
        >
        <span>第 {{ page }} / {{ pages }} 页</span>
        <RouterLink v-if="page < pages" :to="{ query: { status: filter, page: page + 1 } }"
          >下一页</RouterLink
        >
      </nav>
    </template>
  </section>
</template>

<style scoped>
.moderation {
  max-width: 860px;
  margin: auto;
}
header,
.heading,
nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}
header {
  margin-bottom: 1.5rem;
}
h1 {
  margin: 0;
  font-size: 1.6rem;
}
h2 {
  margin: 0;
  font-size: 1.15rem;
}
h3 {
  font-size: 1rem;
}
header p,
.hint,
time {
  color: #607583;
}
a {
  color: var(--el-color-primary);
  text-underline-offset: 3px;
}
.filter {
  display: flex;
  align-items: center;
  gap: 1rem;
  margin-bottom: 1rem;
}
select,
textarea,
button {
  font: inherit;
  color: #27566e;
  background: white;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  padding: 0.5rem 0.75rem;
}
button {
  cursor: pointer;
}
button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
ol {
  padding: 0;
  list-style: none;
}
.queue-card,
.detail {
  display: block;
  background: white;
  border: 1px solid #dfe7ec;
  border-radius: 12px;
  padding: 1.5rem;
  margin-bottom: 1rem;
  overflow-wrap: anywhere;
}
.queue-card {
  text-decoration: none;
}
.queue-card:hover {
  border-color: var(--el-color-primary);
}
time {
  display: block;
  margin-top: 1rem;
  font-size: 0.85rem;
}
.badge {
  font-size: 0.85rem;
  background: #eef5f8;
  padding: 0.3rem 0.65rem;
  border-radius: 6px;
  flex-shrink: 0;
}
dl {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 1rem;
  line-height: 1.7;
}
dt {
  color: #607583;
}
dd {
  margin: 0;
}
.text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.snapshot {
  background: #f4f8fa;
  padding: 0.5rem 1rem;
  border-radius: 8px;
  line-height: 1.8;
}
.hint {
  font-size: 0.85rem;
  line-height: 1.6;
}
form {
  display: grid;
  gap: 0.75rem;
  border-top: 1px solid #e7edf0;
  margin-top: 1.5rem;
  padding-top: 0.5rem;
}
textarea {
  resize: vertical;
  width: 100%;
  box-sizing: border-box;
}
.primary {
  justify-self: start;
  background: var(--el-color-primary);
  color: white;
  border-color: var(--el-color-primary);
}
nav {
  justify-content: center;
  padding: 1rem;
}
.reasons {
  margin-top: 1.5rem;
}
summary {
  cursor: pointer;
  padding: 0.75rem 0;
  font-weight: 600;
}
.reason {
  border-top: 1px solid #e1e9ee;
  padding: 1rem 0;
}
.reason time {
  margin: 0;
}
.reason > p {
  margin: 1rem 0;
}
</style>
