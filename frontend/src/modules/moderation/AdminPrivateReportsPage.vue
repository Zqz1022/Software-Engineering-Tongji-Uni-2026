<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useAdminData } from './useAdminData'
import './admin.css'
const route = useRoute(),
  router = useRouter(),
  session = useSessionStore()
const detailId = computed(() => (route.params.reportId ? Number(route.params.reportId) : undefined))
const page = computed(() => Number(route.query.page ?? 1))
const status = ref(String(route.query.status ?? 'OPEN'))
const reason = ref('')
const action = ref<'RESTRICT_ACCOUNT' | 'DISMISS'>('DISMISS')
const { data, error, loading, saving, retry, run } = useAdminData(async () =>
  detailId.value
    ? { evidence: await api.privateEvidence(detailId.value), queue: undefined }
    : {
        queue: await api.privateReports(page.value, String(route.query.status ?? 'OPEN')),
        evidence: undefined,
      },
)
watch([() => route.fullPath, retry, () => session.user?.id], () => {
  reason.value = ''
  action.value = 'DISMISS'
})
async function resolve() {
  const id = detailId.value
  if (id)
    await run(
      () => api.resolvePrivateReport(id, { action: action.value, reason: reason.value }),
      '举报处理结果已保存。',
    )
}
const stateName = (value: string) =>
  ({ OPEN: '待处理', RESOLVED: '举报成立', REJECTED: '已驳回' })[value] ?? value
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>{{ detailId ? '私信举报详情' : '私信举报' }}</h1>
        <p class="muted">管理员可直接核查并处理私信举报。</p>
      </div>
      <button :disabled="loading || saving" @click="retry++">刷新</button>
    </header>
    <RouterLink v-if="detailId" to="/admin/message-reports">返回私信举报列表</RouterLink>
    <form v-else class="admin-tools" @submit.prevent="router.push({ query: { status, page: 1 } })">
      <label
        >举报状态<select v-model="status">
          <option value="OPEN">待处理</option>
          <option value="RESOLVED">举报成立</option>
          <option value="REJECTED">已驳回</option>
          <option value="">全部</option>
        </select></label
      >
      <button>筛选</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data?.queue">
      <p v-if="!data.queue.items.length" role="status">没有匹配的举报。</p>
      <ul class="admin-cards">
        <li v-for="item in data.queue.items" :key="item.id" class="admin-card">
          <h2>对{{ item.targetAuthorName }}的私信的举报</h2>
          <time>{{ new Date(item.createdAt).toLocaleString('zh-CN') }}</time>
          <p>{{ stateName(item.status) }}</p>
          <RouterLink :to="'/admin/message-reports/' + item.id">核查详情</RouterLink>
        </li>
      </ul>
      <nav class="admin-pagination" aria-label="私信举报分页">
        <RouterLink v-if="page > 1" :to="{ query: { ...route.query, page: page - 1 } }"
          >上一页</RouterLink
        ><span
          >第 {{ page }} 页 / 共 {{ Math.max(1, Math.ceil(data.queue.total / data.queue.size)) }} 页
          · 共 {{ data.queue.total }} 条</span
        ><RouterLink
          v-if="page * data.queue.size < data.queue.total"
          :to="{ query: { ...route.query, page: page + 1 } }"
          >下一页</RouterLink
        >
      </nav>
    </template>
    <template v-else-if="data?.evidence">
      <article class="admin-card">
        <h2>对{{ data.evidence.report.targetAuthorName }}的私信的举报</h2>
        <p>{{ stateName(data.evidence.report.status) }}</p>
        <h3>举报原因</h3>
        <blockquote>{{ data.evidence.report.reason }}</blockquote>
        <h3>举报对象 · {{ data.evidence.messages.length }} 条私信</h3>
        <div v-for="message in data.evidence.messages" :key="message.id">
          <time>{{ new Date(message.createdAt).toLocaleString('zh-CN') }}</time>
          <blockquote>{{ message.body }}</blockquote>
        </div>
        <template v-if="data.evidence.report.resolutionReason"
          ><h3>处理理由</h3>
          <blockquote>{{ data.evidence.report.resolutionReason }}</blockquote></template
        >
      </article>
      <form
        v-if="data.evidence.report.status === 'OPEN'"
        class="admin-editor"
        @submit.prevent="resolve"
      >
        <label
          >处理方式<select v-model="action">
            <option value="DISMISS">驳回举报</option>
            <option value="RESTRICT_ACCOUNT">举报成立，限制账号</option>
          </select></label
        >
        <p v-if="action === 'RESTRICT_ACCOUNT'" class="muted">
          限制被举报账号的业务访问，并发送系统通知；聊天历史保留。
        </p>
        <label>处理理由<textarea v-model="reason" required maxlength="1000" /></label>
        <div class="admin-actions">
          <button class="primary" :disabled="saving || !reason.trim()">确认处理</button>
          <RouterLink v-if="!saving" to="/admin/message-reports">取消</RouterLink>
        </div>
      </form>
    </template>
  </section>
</template>
