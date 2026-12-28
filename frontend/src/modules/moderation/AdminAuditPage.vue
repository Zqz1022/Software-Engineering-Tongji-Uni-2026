<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import { useAdminData } from './useAdminData'
import { formatExpiry } from './membershipExpiry'
import './admin.css'
const route = useRoute(),
  router = useRouter()
const actorRole = ref(String(route.query.actorRole ?? '')),
  actorName = ref(String(route.query.actorName ?? '')),
  targetType = ref(String(route.query.targetType ?? '')),
  reportRelated = ref(String(route.query.reportRelated ?? ''))
const page = computed(() => Number(route.query.page ?? 1))
const { data, error, loading, retry } = useAdminData(() =>
  api.adminAudit({
    page: page.value,
    actorRole: String(route.query.actorRole ?? ''),
    actorName: String(route.query.actorName ?? ''),
    targetType: String(route.query.targetType ?? ''),
    reportRelated: String(route.query.reportRelated ?? ''),
  }),
)
const actions: Record<string, string> = {
  DELETE_MEMBERSHIP_PLAN: '删除 VIP 套餐',
  CREATE_MEMBERSHIP_PLAN: '创建 VIP 套餐',
  UPDATE_MEMBERSHIP_PLAN: '更新 VIP 套餐',
  ADJUST_MEMBERSHIP_EXPIRY: '调整 VIP 到期时间',
  RESTRICT_ACCOUNT: '限制账号',
  RESTORE_ACCOUNT: '恢复账号',
  REPLACE_ROLES: '修改管理授权',
  INITIALIZE_ADMINISTRATOR: '初始化管理员',
  CREATE_BOARD: '创建板块',
  UPDATE_BOARD: '更新板块',
  DELETE_BOARD: '删除板块',
  ASSIGN_MESSAGE_REPORT: '分派私信举报',
  VIEW_REPORT_EVIDENCE: '读取举报证据',
  RESOLVE_MESSAGE_REPORT_RESTRICT_ACCOUNT: '私信举报成立，限制账号',
  RESOLVE_MESSAGE_REPORT_DISMISS: '驳回私信举报',
  RESOLVE_REPORT_HIDE_CONTENT: '公开举报成立，隐藏内容',
  RESOLVE_REPORT_DISMISS: '驳回公开举报',
  HIDE: '隐藏内容',
  RESTORE: '恢复内容',
  CLOSE_COMMENTS: '关闭评论',
  OPEN_COMMENTS: '开放评论',
}
const roles: Record<string, string> = {
  ADMINISTRATOR: '管理员',
  MODERATOR: '版主',
  NONE: '无管理授权',
}
const types: Record<string, string> = {
  PLAN: 'VIP 套餐',
  USER: '账号',
  BOARD: '板块',
  POST: '帖子',
  COMMENT: '评论',
  MESSAGE: '私信',
}
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>平台操作审计</h1>
        <p class="muted">
          查询已完成的管理操作。历史记录不可修改或删除。操作人按当前角色与昵称筛选。
        </p>
      </div>
      <button :disabled="loading" @click="retry++">刷新</button>
    </header>
    <form
      class="admin-tools"
      @submit.prevent="
        router.push({
          query: {
            page: 1,
            ...(actorRole ? { actorRole } : {}),
            ...(actorName.trim() ? { actorName: actorName.trim() } : {}),
            ...(targetType ? { targetType } : {}),
            ...(reportRelated ? { reportRelated } : {}),
          },
        })
      "
    >
      <label
        >操作人角色<select v-model="actorRole">
          <option value="">全部</option>
          <option value="ADMINISTRATOR">管理员</option>
          <option value="MODERATOR">版主</option>
        </select></label
      >
      <label>操作人昵称<input v-model="actorName" maxlength="40" placeholder="按名字搜索" /></label>
      <label
        >对象类型<select v-model="targetType">
          <option value="">全部</option>
          <option value="USER">账号</option>
          <option value="BOARD">板块</option>
          <option value="MESSAGE">私信</option>
          <option value="POST">帖子</option>
          <option value="COMMENT">评论</option>
          <option value="PLAN">VIP 套餐</option>
        </select></label
      >
      <label
        >举报关联<select v-model="reportRelated">
          <option value="">全部</option>
          <option value="true">举报</option>
          <option value="false">非举报</option>
        </select></label
      ><button>筛选</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data"
      ><p v-if="!data.items.length" role="status">没有匹配的操作记录。</p>
      <ul class="admin-cards">
        <li v-for="item in data.items" :key="item.id" class="admin-card">
          <h2>{{ actions[item.action] ?? item.action }}</h2>
          <time>{{ new Date(item.createdAt).toLocaleString('zh-CN') }}</time>
          <p>
            {{ item.actorName }} · {{ roles[item.actorRole] ?? '无管理授权' }} ·
            {{ types[item.objectType ?? ''] ?? '历史对象' }} ·
            {{ item.reportRelated ? '举报' : '非举报' }}
          </p>
          <RouterLink
            v-if="item.objectType === 'PLAN' && item.action !== 'DELETE_MEMBERSHIP_PLAN'"
            to="/admin/membership/plans"
            >查看套餐</RouterLink
          >
          <p v-if="item.action === 'ADJUST_MEMBERSHIP_EXPIRY'">
            到期时间（北京时间）：{{ formatExpiry(item.previousExpiresAt) }} →
            {{ formatExpiry(item.newExpiresAt) }}
          </p>
          <p>{{ item.reason }}</p>
        </li>
      </ul>
      <nav class="admin-pagination" aria-label="审计分页">
        <RouterLink v-if="page > 1" :to="{ query: { ...route.query, page: page - 1 } }"
          >上一页</RouterLink
        ><span
          >第 {{ page }} 页 / 共 {{ Math.max(1, Math.ceil(data.total / data.size)) }} 页 · 共
          {{ data.total }} 条</span
        ><RouterLink
          v-if="page * data.size < data.total"
          :to="{ query: { ...route.query, page: page + 1 } }"
          >下一页</RouterLink
        >
      </nav>
    </template>
  </section>
</template>
