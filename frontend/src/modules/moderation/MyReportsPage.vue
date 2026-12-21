<script setup lang="ts">
import ReportActions from './ReportActions.vue'
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '../auth/session'
import { api, ApiError, type Report, type ReportPage } from '../../api/client'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const records = ref<ReportPage>()
const report = ref<Report>()
const loading = ref(false)
const error = ref('')
const retry = ref(0)
const notice = ref('')
let afterDeletion = false
const detail = computed(() => Boolean(route.params.reportId))
const page = computed(() => Number(route.query.page ?? 1))
const pages = computed(() =>
  records.value ? Math.max(1, Math.ceil(records.value.total / records.value.size)) : 1,
)
const statuses = { OPEN: '待处理', RESOLVED: '已处理', REJECTED: '已驳回', WITHDRAWN: '已撤回' }
const targets = { POST: '帖子', COMMENT: '评论', MESSAGE: '私信' }
const title = (item: Report) =>
  '对' + item.targetAuthorName + '的' + targets[item.targetType] + '的举报'
function withdrawn(updated: Report) {
  if (report.value?.id === updated.id) report.value = updated
  if (records.value)
    records.value.items = records.value.items.map((item) =>
      item.id === updated.id ? updated : item,
    )
  notice.value = '举报已撤回。'
}
function deleted() {
  notice.value = '举报记录已删除。'
  if (detail.value) void router.replace('/reports')
  else {
    afterDeletion = true
    retry.value++
  }
}
const outcomes = {
  HIDE_CONTENT: '隐藏内容',
  RESTRICT_ACCOUNT: '限制账号',
  NO_ACTION: '无需处置',
  DISMISS: '驳回举报',
}
const time = (value: string) => new Date(value).toLocaleString('zh-CN')
watch(
  [() => route.fullPath, retry],
  async (_, __, onCleanup) => {
    let stale = false
    onCleanup(() => {
      stale = true
    })
    records.value = undefined
    report.value = undefined
    error.value = ''
    loading.value = true
    try {
      const id = Number(route.params.reportId)
      if (detail.value) {
        if (!Number.isSafeInteger(id) || id < 1) throw new Error('举报记录地址无效。')
        const result = await api.getMyReport(id)
        if (!stale) report.value = result
      } else {
        if (!Number.isSafeInteger(page.value) || page.value < 1 || Array.isArray(route.query.page))
          throw new Error('页码无效。')
        const result = await api.listMyReports(page.value)
        if (!stale) {
          if (afterDeletion) {
            afterDeletion = false
            const last = Math.max(1, Math.ceil(result.total / result.size))
            if (page.value > last) {
              void router.replace({ query: { page: last } })
              return
            }
          }
          records.value = result
        }
      }
    } catch (cause) {
      if (
        !stale &&
        cause instanceof ApiError &&
        (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')
      ) {
        session.user = null
        session.profile = null
        if (cause.status === 401) void router.replace('/login')
      }
      if (!stale)
        error.value =
          cause instanceof ApiError || cause instanceof Error ? cause.message : '加载失败，请重试。'
    } finally {
      if (!stale) loading.value = false
    }
  },
  { immediate: true },
)
</script>

<template>
  <section class="reports" :aria-busy="loading">
    <header>
      <div>
        <h1>{{ detail ? '举报详情' : '我的举报' }}</h1>
        <p>查看你提交的举报及处理进度。</p>
      </div>
      <RouterLink v-if="detail" to="/reports">返回我的举报</RouterLink>
      <button v-else type="button" :disabled="loading" @click="retry++">刷新</button>
    </header>
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <p v-else-if="error" role="alert">{{ error }} <button @click="retry++">重试</button></p>
    <article v-else-if="report" class="report-detail">
      <div class="report-heading">
        <h2>{{ title(report) }}</h2>
        <span class="status">{{ statuses[report.status] }}</span>
      </div>
      <dl>
        <dt>举报对象</dt>
        <dd>
          <RouterLink v-if="report.targetUrl" :to="report.targetUrl" class="target-link"
            >{{ report.targetLabel }}<span>查看{{ targets[report.targetType] }}</span></RouterLink
          >
          <span v-else>{{ report.targetLabel }}</span>
        </dd>
        <dt>提交时间</dt>
        <dd>{{ time(report.createdAt) }}</dd>
        <dt>举报原因</dt>
        <dd class="text">{{ report.reason }}</dd>
        <template v-if="report.withdrawnAt"
          ><dt>撤回时间</dt>
          <dd>{{ time(report.withdrawnAt) }}</dd></template
        >
        <template v-if="report.resolvedAt"
          ><dt>处理时间</dt>
          <dd>{{ time(report.resolvedAt) }}</dd></template
        >
        <template v-if="report.outcome"
          ><dt>处理结果</dt>
          <dd>{{ outcomes[report.outcome] }}</dd></template
        >
        <template v-if="report.resolutionReason"
          ><dt>处理说明</dt>
          <dd class="text">{{ report.resolutionReason }}</dd></template
        >
      </dl>
      <button type="button" @click="retry++">刷新状态</button>
      <ReportActions
        :report="report"
        @withdrawn="withdrawn"
        @deleted="deleted"
        @refresh="retry++"
      />
    </article>
    <template v-else-if="records">
      <p v-if="!records.items.length" role="status">
        {{ records.total ? '这一页暂无举报。' : '你还没有提交举报。' }}
      </p>
      <ol v-else>
        <li v-for="item in records.items" :key="item.id" class="report-card">
          <RouterLink :to="'/reports/' + item.id" class="report-main">
            <div class="report-heading">
              <strong>{{ title(item) }}</strong><span class="status">{{
                statuses[item.status]
              }}</span>
            </div>
            <time :datetime="item.createdAt">{{ time(item.createdAt) }}</time>
          </RouterLink>
          <ReportActions
            :report="item"
            @withdrawn="withdrawn"
            @deleted="deleted"
            @refresh="retry++"
          />
        </li>
      </ol>
      <nav v-if="records.total || page > 1" aria-label="举报分页">
        <RouterLink v-if="page > 1" :to="{ query: { page: Math.min(page - 1, pages) } }"
          >上一页</RouterLink
        >
        <span>第 {{ page }} / {{ pages }} 页</span>
        <RouterLink v-if="page < pages" :to="{ query: { page: page + 1 } }">下一页</RouterLink>
      </nav>
    </template>
  </section>
</template>

<style scoped>
.notice {
  color: #277161;
}
.target-link {
  display: block;
  overflow-wrap: anywhere;
}
.target-link span {
  display: block;
  font-size: 0.82rem;
  margin-top: 0.2rem;
  color: #607583;
}
.reports {
  max-width: 820px;
  margin: auto;
}
header,
.report-heading,
nav {
  display: flex;
  justify-content: space-between;
  align-items: center;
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
header p,
time {
  color: #607583;
}
ol {
  list-style: none;
  margin: 0;
  padding: 0;
}
li,
.report-detail {
  padding: 1.5rem;
  margin-bottom: 1rem;
  border: 1px solid #dfe7ec;
  border-radius: 12px;
  background: white;
}
a {
  color: var(--el-color-primary);
  text-underline-offset: 3px;
}
.status {
  font-size: 0.85rem;
  padding: 0.3rem 0.65rem;
  background: #eef5f8;
  color: #27566e;
  border-radius: 6px;
}
.report-card {
  position: relative;
}
.report-main {
  display: block;
  text-decoration: none;
  overflow-wrap: anywhere;
}
.report-main::after {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: 12px;
}
.report-main:focus-visible::after {
  outline: 3px solid var(--el-color-primary);
}
.report-main time {
  display: block;
  margin-top: 1rem;
  font-size: 0.85rem;
}
.report-card .report-actions {
  position: relative;
  z-index: 1;
  width: fit-content;
}
.report-heading strong {
  flex: 1;
  min-width: 0;
}
.status {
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
button {
  cursor: pointer;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  background: white;
  padding: 0.5rem 0.75rem;
  color: #27566e;
}
nav {
  justify-content: center;
  padding: 1rem;
}
</style>
