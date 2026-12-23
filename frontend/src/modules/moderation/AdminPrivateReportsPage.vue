<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useSessionStore } from '../auth/session'
import { useAdminData } from './useAdminData'
import './admin.css'
type Summary = components['schemas']['PrivateReportSummary']
const route = useRoute(),
  router = useRouter(),
  session = useSessionStore()
const detailId = computed(() => (route.params.reportId ? Number(route.params.reportId) : undefined))
const page = computed(() => Number(route.query.page ?? 1))
const status = ref(String(route.query.status ?? 'OPEN')),
  assignment = ref(String(route.query.assignment ?? 'ALL'))
const selected = ref<Summary>(),
  assignee = ref<number | null>(session.user?.id ?? null),
  assignmentReason = ref(''),
  reason = ref('')
const action = ref<'RESTRICT_ACCOUNT' | 'DISMISS'>('DISMISS')
const { data, error, loading, saving, retry, run } = useAdminData(async () =>
  detailId.value
    ? { evidence: await api.privateEvidence(detailId.value), queue: undefined }
    : {
        queue: await api.privateReports(
          page.value,
          String(route.query.status ?? 'OPEN'),
          String(route.query.assignment ?? 'ALL'),
        ),
        evidence: undefined,
      },
)
const adminKeyword = ref(''),
  candidates = ref<components['schemas']['AdminUserPage']>(),
  candidatePage = ref(1),
  candidateError = ref('')
let candidateVersion = 0
async function searchAdmins(page = 1) {
  const version = ++candidateVersion
  candidateError.value = ''
  candidatePage.value = page
  try {
    const result = await api.adminUsers(page, adminKeyword.value)
    if (version === candidateVersion) candidates.value = result
  } catch {
    if (version === candidateVersion) candidateError.value = '无法加载候选人，请重试。'
  }
}
watch([() => route.fullPath, retry, () => session.user?.id], () => {
  selected.value = undefined
  candidates.value = undefined
  candidateVersion++
  reason.value = ''
  assignmentReason.value = ''
})
function assign(item: Summary) {
  selected.value = item
  assignee.value = item.assignedAdminId ?? session.user?.id ?? null
  assignmentReason.value = ''
  void searchAdmins()
}
async function saveAssignment() {
  const item = selected.value
  if (
    item &&
    (await run(
      () =>
        api.assignPrivateReport(item.id, {
          adminUserId: assignee.value,
          reason: assignmentReason.value,
        }),
      '举报分派已更新。',
    ))
  )
    selected.value = undefined
}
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
        <p class="muted">仅当前获分派的管理员可以核查举报证据。</p>
      </div>
      <button :disabled="loading || saving" @click="retry++">刷新</button>
    </header>
    <RouterLink v-if="detailId" to="/admin/message-reports">返回私信举报列表</RouterLink>
    <form
      v-else
      class="admin-tools"
      @submit.prevent="router.push({ query: { status, assignment, page: 1 } })"
    >
      <label
        >举报状态<select v-model="status">
          <option value="OPEN">待处理</option>
          <option value="RESOLVED">举报成立</option>
          <option value="REJECTED">已驳回</option>
          <option value="">全部</option>
        </select></label
      >
      <label
        >分派状态<select v-model="assignment">
          <option value="ALL">全部</option>
          <option value="MINE">分派给我</option>
          <option value="UNASSIGNED">未分派</option>
        </select></label
      ><button>筛选</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data?.queue">
      <form v-if="selected" class="admin-editor" @submit.prevent="saveAssignment">
        <h2>分派：对{{ selected.targetAuthorName }}的私信的举报</h2>
        <div class="admin-tools">
          <label>搜索管理员昵称<input v-model="adminKeyword" maxlength="40" /></label
          ><button type="button" @click="searchAdmins()">查找管理员</button>
        </div>
        <p v-if="candidateError" role="alert">{{ candidateError }}</p>
        <label
          >处理管理员<select v-model="assignee">
            <option :value="null">撤销分派</option>
            <option :value="session.user?.id">我自己</option>
            <option
              v-for="user in candidates?.items.filter(
                (u) =>
                  u.status === 'ACTIVE' && u.permissions.administrator && u.id !== session.user?.id,
              ) ?? []"
              :key="user.id"
              :value="user.id"
            >
              {{ user.displayName }}
            </option>
          </select></label
        >
        <div class="admin-actions">
          <button v-if="candidatePage > 1" type="button" @click="searchAdmins(candidatePage - 1)">
            上一页候选人</button
          ><button
            v-if="candidates && candidatePage * candidates.size < candidates.total"
            type="button"
            @click="searchAdmins(candidatePage + 1)"
          >
            下一页候选人
          </button>
        </div>
        <label>分派理由<textarea v-model="assignmentReason" required maxlength="1000" /></label>
        <div class="admin-actions">
          <button :disabled="saving || !assignmentReason.trim()">确认分派</button
          ><button type="button" :disabled="saving" @click="selected = undefined">取消</button>
        </div>
      </form>
      <p v-if="!data.queue.items.length" role="status">没有匹配的举报。</p>
      <ul class="admin-cards">
        <li v-for="item in data.queue.items" :key="item.id" class="admin-card">
          <h2>对{{ item.targetAuthorName }}的私信的举报</h2>
          <time>{{ new Date(item.createdAt).toLocaleString('zh-CN') }}</time>
          <p>
            {{ stateName(item.status) }} ·
            {{
              item.assignedAdminId === session.user?.id
                ? '分派给我'
                : item.assignedAdminId
                  ? '已分派给其他管理员'
                  : '未分派'
            }}
          </p>
          <div class="admin-actions">
            <RouterLink
              v-if="item.assignedAdminId === session.user?.id"
              :to="'/admin/message-reports/' + item.id"
              >核查详情</RouterLink
            ><button v-if="item.status === 'OPEN'" :disabled="saving" @click="assign(item)">
              分派举报
            </button>
          </div>
        </li>
      </ul>
      <nav class="admin-pagination" aria-label="私信举报分页">
        <RouterLink v-if="page > 1" :to="{ query: { ...route.query, page: page - 1 } }"
          >上一页</RouterLink
        ><span>第 {{ page }} 页 · 共 {{ data.queue.total }} 条</span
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
        <h3>分派理由</h3>
        <p>{{ data.evidence.assignmentReason }}</p>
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
        <label>处理理由<textarea v-model="reason" required maxlength="1000" /></label
        ><button class="primary" :disabled="saving || !reason.trim()">确认处理</button>
      </form>
    </template>
  </section>
</template>
