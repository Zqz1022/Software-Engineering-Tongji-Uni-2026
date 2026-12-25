import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'
import PrivateReports from './AdminPrivateReportsPage.vue'
import Users from './AdminUsersPage.vue'
import Boards from './AdminBoardsPage.vue'
import Audit from './AdminAuditPage.vue'
import type { components } from '../../api/schema'

vi.mock('element-plus', () => ({ ElMessage: { success: vi.fn(), warning: vi.fn() } }))
let wrapper: VueWrapper | undefined
const user: components['schemas']['AdminUser'] = {
  id: 1004,
  displayName: '普通测试用户',
  status: 'ACTIVE',
  membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
  permissions: { administrator: false, moderatedBoardIds: [] },
}
const board = {
  id: 1,
  code: 'study',
  name: '学习交流',
  description: '介绍',
  enabled: true,
  sortOrder: 1,
}
const evidence: components['schemas']['PrivateReportEvidence'] = {
  report: {
    id: 31,
    targetType: 'MESSAGE',
    targetId: 7,
    reason: '<img src=x> 私密举报原因',
    status: 'OPEN',
    createdAt: '2026-12-23T01:00:00Z',
    resolvedAt: null,
    outcome: null,
    resolutionReason: null,
    withdrawnAt: null,
    targetLabel: '选中的2条私信',
    targetUrl: null,
    targetAuthorName: '发送者',
  },
  messages: [
    {
      id: 7,
      conversationId: 2,
      senderId: 1001,
      sequence: 1,
      body: '<img src=x> 第一条',
      createdAt: '2026-12-23T01:00:00Z',
    },
    {
      id: 9,
      conversationId: 2,
      senderId: 1001,
      sequence: 3,
      body: '第二条已选消息',
      createdAt: '2026-12-23T01:01:00Z',
    },
  ],
}
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1005, displayName: '管理员', status: 'ACTIVE' }
  useSessionStore().permissions = { administrator: true, moderatedBoardIds: [] }
  vi.spyOn(api, 'privateEvidence').mockResolvedValue(structuredClone(evidence))
  vi.spyOn(api, 'privateReports').mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  vi.spyOn(api, 'adminUsers').mockResolvedValue({
    items: [structuredClone(user)],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  vi.spyOn(api, 'adminBoards').mockResolvedValue({ items: [board] })
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
})
async function open(path: string, component = PrivateReports) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/admin/message-reports/:reportId?', component: PrivateReports },
      { path: '/admin/users', component: Users },
      { path: '/admin/boards', component: Boards },
      { path: '/admin/audit', component: Audit },
      { path: '/forbidden', component: { template: '<p>无权访问</p>' } },
      { path: '/login', component: { template: '<p>登录</p>' } },
      { path: '/', component: { template: '<p>广场</p>' } },
    ],
  })
  await router.push(path)
  await router.isReady()
  wrapper = mount(component, { global: { plugins: [router] } })
  await flushPromises()
  return router
}
function button(text: string) {
  return wrapper!.findAll('button').find((b) => b.text() === text)!
}

test('private evidence displays every selected message as text and only the two valid decisions', async () => {
  await open('/admin/message-reports/31')
  expect(wrapper!.text()).toContain('第一条')
  expect(wrapper!.text()).toContain('第二条已选消息')
  expect(wrapper!.find('img').exists()).toBe(false)
  expect(wrapper!.findAll('option').map((o) => o.attributes('value'))).toEqual([
    'DISMISS',
    'RESTRICT_ACCOUNT',
  ])
  const save = vi.spyOn(api, 'resolvePrivateReport').mockResolvedValue(evidence)
  await wrapper!.get('textarea').setValue('核查完成')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(31, { action: 'DISMISS', reason: '核查完成' })
})

test('revoked administrator permission clears evidence and management access', async () => {
  const router = await open('/admin/message-reports/31')
  vi.mocked(api.privateEvidence).mockRejectedValue(new ApiError(403, 'FORBIDDEN', '需要管理员权限'))
  await button('刷新').trigger('click')
  await flushPromises()
  expect(wrapper!.text()).not.toContain('第二条已选消息')
  expect(wrapper!.text()).not.toContain('私密举报原因')
  expect(router.currentRoute.value.path).toBe('/forbidden')
  expect(useSessionStore().permissions).toBeNull()
})

test('withdrawn evidence disappears and no resolution form survives a 404', async () => {
  await open('/admin/message-reports/31')
  vi.mocked(api.privateEvidence).mockRejectedValue(new ApiError(404, 'NOT_FOUND', '举报已撤回'))
  await button('刷新').trigger('click')
  await flushPromises()
  expect(wrapper!.find('textarea').exists()).toBe(false)
  expect(wrapper!.text()).not.toContain('私密举报原因')
})

test('old evidence response cannot repopulate a different report page', async () => {
  let finish!: (value: typeof evidence) => void
  vi.mocked(api.privateEvidence).mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  const router = await open('/admin/message-reports/31')
  vi.mocked(api.privateEvidence).mockRejectedValue(new ApiError(404, 'NOT_FOUND', '举报已撤回'))
  await router.push('/admin/message-reports/32')
  await flushPromises()
  finish(evidence)
  await flushPromises()
  expect(wrapper!.text()).not.toContain('私密举报原因')
  expect(wrapper!.text()).toContain('举报已撤回')
})

test('role editor saves complete selected scope and requires a reason', async () => {
  await open('/admin/users', Users as typeof PrivateReports)
  await button('编辑授权').trigger('click')
  expect(wrapper!.find('.admin-card .admin-editor').exists()).toBe(true)
  expect(button('确认保存').attributes('disabled')).toBeDefined()
  const save = vi.spyOn(api, 'adminRoles').mockResolvedValue(user)
  await wrapper!.get('input[type="checkbox"][value="1"]').setValue(true)
  await wrapper!.get('textarea').setValue('负责学习交流')
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(1004, {
    administrator: false,
    moderatedBoardIds: [1],
    reason: '负责学习交流',
  })
})

test('board edit preserves fixed code and submits disabled state without deleting data', async () => {
  await open('/admin/boards', Boards as typeof PrivateReports)
  await button('编辑板块').trigger('click')
  expect(wrapper!.find('.admin-card .admin-editor').exists()).toBe(true)
  expect(wrapper!.get('input[pattern]').attributes('disabled')).toBeDefined()
  const save = vi.spyOn(api, 'updateBoard').mockResolvedValue(board)
  await wrapper!.get('input[type="checkbox"]').setValue(false)
  await wrapper!.findAll('textarea')[1]!.setValue('暂时停用')
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(
    1,
    expect.objectContaining({ enabled: false, reason: '暂时停用' }),
  )
  expect(save.mock.calls[0]?.[1]).not.toHaveProperty('code')
})

test('VIP editor submits Beijing time as UTC and requires both deadline and reason', async () => {
  await open('/admin/users', Users as typeof PrivateReports)
  await button('调整 VIP').trigger('click')
  expect(wrapper!.text()).toContain('当前到期时间（北京时间）：未设置')
  expect(button('确认保存').attributes('disabled')).toBeDefined()
  const save = vi.spyOn(api, 'adminMembership').mockResolvedValue({ ...user.membership })
  await wrapper!.get('input[type="datetime-local"]').setValue('2028-02-01T08:30:00.123')
  await wrapper!.get('textarea').setValue('补偿服务中断')
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(1004, {
    expectedExpiresAt: null,
    expiresAt: '2028-02-01T00:30:00.123Z',
    reason: '补偿服务中断',
  })
  expect(wrapper!.find('.admin-editor').exists()).toBe(false)
})

test('VIP termination keeps the exact original deadline and delegates the termination clock to server', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [
      {
        ...user,
        membership: {
          active: true,
          goldName: true,
          decorationCode: null,
          expiresAt: '2028-02-01T00:30:00.123Z',
        },
      },
    ],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  await open('/admin/users', Users as typeof PrivateReports)
  await button('调整 VIP').trigger('click')
  expect((wrapper!.get('input[type="datetime-local"]').element as HTMLInputElement).value).toBe(
    '2028-02-01T08:30:00.123',
  )
  const save = vi.spyOn(api, 'adminMembership').mockResolvedValue({ ...user.membership })
  await wrapper!.get('.admin-editor select').setValue('true')
  expect(wrapper!.find('input[type="datetime-local"]').exists()).toBe(false)
  await wrapper!.get('textarea').setValue('撤销误开通')
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(1004, {
    expectedExpiresAt: '2028-02-01T00:30:00.123Z',
    expiresAt: null,
    reason: '撤销误开通',
  })
})

test('concurrent renewal conflict refreshes the account and discards the obsolete editor', async () => {
  await open('/admin/users', Users as typeof PrivateReports)
  await button('调整 VIP').trigger('click')
  vi.spyOn(api, 'adminMembership').mockRejectedValue(
    new ApiError(409, 'MEMBERSHIP_STATE_CHANGED', '会员期限已变化，请刷新后重新确认'),
  )
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [
      {
        ...user,
        membership: {
          active: true,
          goldName: true,
          decorationCode: null,
          expiresAt: '2028-02-01T00:00:00.000Z',
        },
      },
    ],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  await wrapper!.get('input[type="datetime-local"]').setValue('2028-03-01T08:00')
  await wrapper!.get('textarea').setValue('修改期限')
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(wrapper!.find('.admin-editor').exists()).toBe(false)
  expect(wrapper!.text()).toContain('VIP：有效')
  const { ElMessage } = await import('element-plus')
  expect(ElMessage.warning).toHaveBeenCalledWith(
    expect.objectContaining({ message: '会员期限已变化，请刷新后重新确认' }),
  )
})

test('selecting a later user opens the editor inside that card and cancel leaves data unchanged', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [user, { ...user, id: 1007, displayName: '后面的用户' }],
    page: 1,
    size: 20,
    total: 2,
    activeAdministratorCount: 2,
  })
  await open('/admin/users', Users as typeof PrivateReports)
  const cards = wrapper!.findAll('.admin-card')
  await cards[1]!
    .findAll('button')
    .find((b) => b.text() === '编辑授权')!
    .trigger('click')
  expect(cards[0]!.find('form').exists()).toBe(false)
  expect(cards[1]!.get('form').text()).toContain('后面的用户')
  expect(wrapper!.findAll('.admin-editor')).toHaveLength(1)
  await button('取消').trigger('click')
  expect(wrapper!.find('.admin-editor').exists()).toBe(false)
})

test('private queue goes directly to evidence and offers no assignment controls', async () => {
  vi.mocked(api.privateReports).mockResolvedValue({
    items: [
      {
        id: 31,
        targetType: 'MESSAGE',
        targetId: 7,
        status: 'OPEN',
        createdAt: evidence.report.createdAt,
        resolvedAt: null,
        outcome: null,
        targetAuthorName: '发送者',
      },
    ],
    page: 1,
    size: 20,
    total: 1,
  })
  const router = await open('/admin/message-reports')
  expect(wrapper!.text()).not.toContain('分派')
  expect(wrapper!.text()).not.toContain('搜索管理员')
  await wrapper!.get('a[href="/admin/message-reports/31"]').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.path).toBe('/admin/message-reports/31')
  expect(wrapper!.text()).toContain('第二条已选消息')
  expect(wrapper!.find('.admin-cards').exists()).toBe(false)
})

test('only disabled boards offer inline deletion with required reason and cancel', async () => {
  vi.mocked(api.adminBoards).mockResolvedValue({
    items: [board, { ...board, id: 2, name: '旧板块', enabled: false }],
  })
  const remove = vi.spyOn(api, 'deleteBoard').mockResolvedValue(undefined)
  await open('/admin/boards', Boards as typeof PrivateReports)
  expect(wrapper!.findAll('.admin-card')[0]!.text()).not.toContain('删除板块')
  await button('删除板块').trigger('click')
  expect(wrapper!.findAll('.admin-card')[1]!.get('.admin-editor').text()).toContain('历史帖子')
  expect(button('确认删除').attributes('disabled')).toBeDefined()
  await button('取消').trigger('click')
  expect(remove).not.toHaveBeenCalled()
  await button('删除板块').trigger('click')
  await wrapper!.get('textarea').setValue('迁移结束')
  vi.mocked(api.adminBoards).mockResolvedValue({ items: [board] })
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(remove).toHaveBeenCalledWith(2, { reason: '迁移结束' })
  expect(wrapper!.text()).not.toContain('旧板块')
})

test('audit combines name role object and report filters without exposing numeric search', async () => {
  const search = vi
    .spyOn(api, 'adminAudit')
    .mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  const router = await open('/admin/audit', Audit as typeof PrivateReports)
  expect(wrapper!.find('input[type="number"]').exists()).toBe(false)
  expect(wrapper!.text()).not.toContain('对象编号')
  const selects = wrapper!.findAll('select')
  await selects[0]!.setValue('MODERATOR')
  await wrapper!.get('input').setValue('笑云')
  await selects[1]!.setValue('POST')
  await selects[2]!.setValue('true')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(search).toHaveBeenLastCalledWith({
    page: 1,
    actorRole: 'MODERATOR',
    actorName: '笑云',
    targetType: 'POST',
    reportRelated: 'true',
  })
  expect(router.currentRoute.value.query).toMatchObject({
    actorName: '笑云',
    targetType: 'POST',
    reportRelated: 'true',
  })
  await selects[0]!.setValue('')
  await selects[1]!.setValue('')
  await selects[2]!.setValue('')
  await wrapper!.get('input').setValue('')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(search).toHaveBeenLastCalledWith({
    page: 1,
    actorRole: '',
    actorName: '',
    targetType: '',
    reportRelated: '',
  })
})

test('all actions on another administrator are disabled including VIP expiry', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [{ ...user, id: 1006, permissions: { administrator: true, moderatedBoardIds: [1] } }],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  await open('/admin/users', Users as typeof PrivateReports)
  for (const action of ['调整 VIP', '编辑授权', '限制账号'])
    expect(button(action).attributes('disabled')).toBeDefined()
  expect(wrapper!.text()).toContain('不能修改其他管理员')
})

test('the final active administrator checkbox is locked using the global count even on a filtered page', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [{ ...user, id: 1005, permissions: { administrator: true, moderatedBoardIds: [] } }],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 1,
  })
  await open('/admin/users?keyword=管理员', Users as typeof PrivateReports)
  await button('编辑授权').trigger('click')
  const checkbox = wrapper!.get('.admin-editor input[type="checkbox"]')
  expect((checkbox.element as HTMLInputElement).checked).toBe(true)
  expect(checkbox.attributes('disabled')).toBeDefined()
  expect(wrapper!.text()).toContain('你是最后一名正常管理员')
})

test('self revocation returns to the plaza without refetching forbidden admin data', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [{ ...user, id: 1005, permissions: { administrator: true, moderatedBoardIds: [] } }],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  const router = await open('/admin/users?keyword=管理员', Users as typeof PrivateReports)
  await button('编辑授权').trigger('click')
  const checkbox = wrapper!.get('.admin-editor input[type="checkbox"]')
  expect(checkbox.attributes('disabled')).toBeUndefined()
  await checkbox.setValue(false)
  await wrapper!.get('textarea').setValue('交接给另一名管理员')
  vi.spyOn(api, 'adminRoles').mockResolvedValue({ ...user, id: 1005 })
  const paths: string[] = []
  router.afterEach((to) => {
    paths.push(to.path)
  })
  // In the application RouterView unmounts the page on navigation.
  router.beforeEach((to) => {
    if (to.path === '/') wrapper?.unmount()
  })
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(router.currentRoute.value.path).toBe('/')
  expect(paths).not.toContain('/forbidden')
  expect(useSessionStore().permissions?.administrator).toBe(false)
  expect(api.adminUsers).toHaveBeenCalledTimes(1)
  expect(api.adminBoards).toHaveBeenCalledTimes(1)
})

test('a concurrent final-administrator conflict refreshes the global count and locks the next editor', async () => {
  const self = { ...user, id: 1005, permissions: { administrator: true, moderatedBoardIds: [] } }
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [self],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 2,
  })
  const router = await open('/admin/users', Users as typeof PrivateReports)
  await button('编辑授权').trigger('click')
  await wrapper!.get('.admin-editor input[type="checkbox"]').setValue(false)
  await wrapper!.get('textarea').setValue('交接')
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [self],
    page: 1,
    size: 20,
    total: 1,
    activeAdministratorCount: 1,
  })
  vi.spyOn(api, 'adminRoles').mockRejectedValue(
    new ApiError(409, 'LAST_ADMIN_PROTECTED', '不能移除最后一名正常管理员'),
  )
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(router.currentRoute.value.path).toBe('/admin/users')
  expect(useSessionStore().permissions?.administrator).toBe(true)
  await button('编辑授权').trigger('click')
  expect(wrapper!.get('.admin-editor input[type="checkbox"]').attributes('disabled')).toBeDefined()
})

test('user, private-report and audit pagination displays total pages including empty results', async () => {
  vi.mocked(api.adminUsers).mockResolvedValue({
    items: [],
    page: 2,
    size: 20,
    total: 41,
    activeAdministratorCount: 2,
  })
  await open('/admin/users?page=2', Users as typeof PrivateReports)
  expect(wrapper!.get('[aria-label="用户分页"]').text()).toContain('共 3 页')
  wrapper!.unmount()
  vi.mocked(api.privateReports).mockResolvedValue({ items: [], page: 1, size: 20, total: 21 })
  await open('/admin/message-reports')
  expect(wrapper!.get('[aria-label="私信举报分页"]').text()).toContain('共 2 页')
  wrapper!.unmount()
  vi.spyOn(api, 'adminAudit').mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  await open('/admin/audit', Audit as typeof PrivateReports)
  expect(wrapper!.get('[aria-label="审计分页"]').text()).toContain('共 1 页')
  expect(wrapper!.get('[aria-label="审计分页"]').text()).toContain('共 0 条')
})
