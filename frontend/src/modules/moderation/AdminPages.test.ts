import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'
import PrivateReports from './AdminPrivateReportsPage.vue'
import Users from './AdminUsersPage.vue'
import Boards from './AdminBoardsPage.vue'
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
  assignedAdminId: 1005,
  assignmentReason: '分派核查',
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
      { path: '/forbidden', component: { template: '<p>无权访问</p>' } },
      { path: '/login', component: { template: '<p>登录</p>' } },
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

test('revoked assignment clears evidence while retaining unrelated admin authorization', async () => {
  await open('/admin/message-reports/31')
  vi.mocked(api.privateEvidence).mockRejectedValue(
    new ApiError(403, 'REPORT_NOT_ASSIGNED', '该举报当前未分派给你'),
  )
  await button('刷新').trigger('click')
  await flushPromises()
  expect(wrapper!.text()).not.toContain('第二条已选消息')
  expect(wrapper!.text()).not.toContain('私密举报原因')
  expect(wrapper!.find('[role="alert"]').text()).toContain('未分派给你')
  expect(useSessionStore().permissions?.administrator).toBe(true)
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
  vi.mocked(api.privateEvidence).mockRejectedValue(
    new ApiError(403, 'REPORT_NOT_ASSIGNED', '未分派'),
  )
  await router.push('/admin/message-reports/32')
  await flushPromises()
  finish(evidence)
  await flushPromises()
  expect(wrapper!.text()).not.toContain('私密举报原因')
  expect(wrapper!.text()).toContain('未分派')
})

test('role editor saves complete selected scope and requires a reason', async () => {
  await open('/admin/users', Users as typeof PrivateReports)
  await button('编辑授权').trigger('click')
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
