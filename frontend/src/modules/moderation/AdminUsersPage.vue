<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useSessionStore } from '../auth/session'
import { useAdminData } from './useAdminData'
import { beijingInput, expiryInstant, formatExpiry } from './membershipExpiry'
import './admin.css'
type User = components['schemas']['AdminUser']
const route = useRoute(),
  router = useRouter(),
  session = useSessionStore()
const keyword = ref(String(route.query.keyword ?? ''))
const page = computed(() => Number(route.query.page ?? 1))
const selected = ref<User>(),
  mode = ref<'roles' | 'restriction' | 'membership'>('roles')
const expiry = ref(''),
  terminate = ref(false)
const validExpiry = computed(() => terminate.value || expiryInstant(expiry.value) !== null)
const administrator = ref(false),
  scopes = ref<number[]>([]),
  reason = ref('')
const { data, loading, error, saving, retry, run } = useAdminData(async () => {
  const [users, boards] = await Promise.all([
    api.adminUsers(page.value, String(route.query.keyword ?? '')),
    api.adminBoards(),
  ])
  return { users, boards }
})
watch([() => route.fullPath, () => session.user?.id, retry], () => {
  selected.value = undefined
  reason.value = ''
})
function isOtherAdministrator(user: User) {
  return user.permissions.administrator && user.id !== session.user?.id
}
const isLastAdministrator = computed(
  () =>
    selected.value?.id === session.user?.id &&
    selected.value?.permissions.administrator &&
    (data.value?.users.activeAdministratorCount ?? 0) <= 1,
)
function edit(user: User, action: 'roles' | 'restriction' | 'membership') {
  if (isOtherAdministrator(user)) return
  selected.value = user
  mode.value = action
  administrator.value = user.permissions.administrator
  scopes.value = [...user.permissions.moderatedBoardIds]
  reason.value = ''
  expiry.value = beijingInput(user.membership.expiresAt)
  terminate.value = false
}
async function save() {
  const user = selected.value
  if (
    !user ||
    isOtherAdministrator(user) ||
    !reason.value.trim() ||
    (mode.value === 'membership' && !validExpiry.value)
  )
    return
  if (mode.value === 'roles' && isLastAdministrator.value && !administrator.value) return
  const leaving = user.id === session.user?.id && mode.value === 'roles' && !administrator.value
  let savedUser: User | undefined
  const result = await run(
    async () => {
      if (mode.value === 'membership')
        return api.adminMembership(user.id, {
          expectedExpiresAt: user.membership.expiresAt,
          expiresAt: terminate.value ? null : expiryInstant(expiry.value),
          reason: reason.value,
        })
      if (mode.value === 'roles') {
        savedUser = await api.adminRoles(user.id, {
          administrator: administrator.value,
          moderatedBoardIds: scopes.value,
          reason: reason.value,
        })
        return savedUser
      }
      return api.adminRestriction(user.id, {
        restricted: user.status !== 'RESTRICTED',
        reason: reason.value,
      })
    },
    '账号管理操作已保存。',
    { refresh: !leaving },
  )
  if (result) {
    selected.value = undefined
    if (leaving && savedUser) {
      session.permissions = savedUser.permissions
      await router.replace('/')
    } else if (user.id === session.user?.id) await session.restore()
  }
}
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>用户与角色</h1>
        <p class="muted">管理账号状态、社区管理权限和 VIP 到期时间。</p>
      </div>
      <button :disabled="loading || saving" @click="retry++">刷新</button>
    </header>
    <form class="admin-tools" @submit.prevent="router.push({ query: { keyword, page: 1 } })">
      <label>搜索昵称<input v-model="keyword" maxlength="40" /></label><button>搜索</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data">
      <p v-if="!data.users.items.length" role="status">没有匹配的用户。</p>
      <ul class="admin-cards">
        <li v-for="user in data.users.items" :key="user.id" class="admin-card">
          <h2>{{ user.displayName }}</h2>
          <p>
            {{ user.status === 'ACTIVE' ? '正常' : '已限制' }} ·
            {{
              user.permissions.administrator
                ? '管理员'
                : user.permissions.moderatedBoardIds.length
                  ? '版主'
                  : '普通用户'
            }}
          </p>
          <p v-if="user.permissions.moderatedBoardIds.length" class="muted">
            管理板块：{{
              user.permissions.moderatedBoardIds
                .map((id) => data?.boards.items.find((b) => b.id === id)?.name ?? id)
                .join('、')
            }}
          </p>
          <p>
            VIP：{{
              user.membership.active ? '有效' : user.membership.expiresAt ? '已到期' : '未开通'
            }}
            · 到期时间（北京时间）：{{ formatExpiry(user.membership.expiresAt) }}
          </p>
          <div v-if="selected?.id !== user.id" class="admin-actions">
            <button
              :disabled="saving || isOtherAdministrator(user)"
              @click="edit(user, 'membership')"
            >
              调整 VIP
            </button>
            <button :disabled="saving || isOtherAdministrator(user)" @click="edit(user, 'roles')">
              编辑授权</button
            ><button
              :disabled="saving || user.id === session.user?.id || isOtherAdministrator(user)"
              @click="edit(user, 'restriction')"
            >
              {{ user.status === 'RESTRICTED' ? '恢复账号' : '限制账号' }}
            </button>
          </div>
          <p v-if="isOtherAdministrator(user)" class="muted">
            不能修改其他管理员的授权、账号状态或 VIP 期限。
          </p>
          <RouterLink :to="{ path: '/admin/membership/orders', query: { buyerId: user.id } }"
            >查看充值订单</RouterLink
          >
          <form v-if="selected?.id === user.id" class="admin-editor" @submit.prevent="save">
            <h2>
              {{
                mode === 'membership'
                  ? '调整 VIP 到期时间'
                  : mode === 'roles'
                    ? '编辑管理授权'
                    : selected.status === 'RESTRICTED'
                      ? '恢复账号'
                      : '限制账号'
              }}：{{ selected.displayName }}
            </h2>
            <template v-if="mode === 'roles'"
              ><label class="check"
                ><input
                  v-model="administrator"
                  type="checkbox"
                  :disabled="saving || isLastAdministrator"
                />管理员</label
              >
              <p v-if="isLastAdministrator" class="muted">
                你是最后一名正常管理员，不能取消管理员身份。请先为其他账号授予管理员身份。
              </p>
              <fieldset>
                <legend>版主管理板块</legend>
                <label v-for="board in data.boards.items" :key="board.id" class="check"
                  ><input v-model="scopes" type="checkbox" :value="board.id" />{{ board.name
                  }}{{ board.enabled ? '' : '（已停用）' }}</label
                >
              </fieldset>
              <p class="muted">VIP 权益独立于管理授权。取消自己的管理员授权后将返回广场首页。</p>
            </template>
            <template v-else-if="mode === 'membership'">
              <p>当前到期时间（北京时间）：{{ formatExpiry(selected.membership.expiresAt) }}</p>
              <label
                >调整方式<select v-model="terminate">
                  <option :value="false">设置到期时间</option>
                  <option :value="true">立即终止 VIP</option>
                </select></label
              >
              <label v-if="!terminate"
                >新到期时间（北京时间）<input
                  v-model="expiry"
                  type="datetime-local"
                  step="0.001"
                  min="1970-01-01T08:00"
                  max="9999-12-31T23:59:59.999"
                  required
              /></label>
              <p v-if="terminate">保存后立即停止 VIP 权益。</p>
              <p v-else-if="validExpiry">
                将调整至 {{ formatExpiry(expiryInstant(expiry)) }}（北京时间）。过去的时间会使 VIP
                失效。
              </p>
              <p class="muted">管理权限与已保存的装扮选择保留。请填写调整理由。</p>
            </template>
            <p v-else-if="selected.status !== 'RESTRICTED'">
              限制后该账号将无法访问论坛和私聊；历史内容与会员权益保留。
            </p>
            <label>操作理由<textarea v-model="reason" required maxlength="1000" /></label>
            <div class="admin-actions">
              <button
                class="primary"
                :disabled="saving || !reason.trim() || (mode === 'membership' && !validExpiry)"
              >
                {{ saving ? '正在保存…' : '确认保存' }}</button><button
                type="button"
                :disabled="saving"
                @click="selected = undefined"
              >
                取消
              </button>
            </div>
          </form>
        </li>
      </ul>
      <nav class="admin-pagination" aria-label="用户分页">
        <RouterLink v-if="page > 1" :to="{ query: { ...route.query, page: page - 1 } }"
          >上一页</RouterLink
        ><span
          >第 {{ page }} 页 / 共 {{ Math.max(1, Math.ceil(data.users.total / data.users.size)) }} 页
          · 共 {{ data.users.total }} 个账号</span
        ><RouterLink
          v-if="page * data.users.size < data.users.total"
          :to="{ query: { ...route.query, page: page + 1 } }"
          >下一页</RouterLink
        >
      </nav>
    </template>
  </section>
</template>
