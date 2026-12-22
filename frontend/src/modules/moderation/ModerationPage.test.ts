import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, ApiError, type ReportEvidence } from '../../api/client'
import { useSessionStore } from '../auth/session'
import ModerationPage from './ModerationPage.vue'

const record: ReportEvidence = {
  target: {
    targetType: 'POST',
    targetId: 1,
    boardId: 1,
    targetAuthorName: '小张',
    status: 'OPEN',
    reportCount: 2,
    pendingCount: 2,
    firstReportedAt: '2026-12-21T00:00:00Z',
    lastReportedAt: '2026-12-21T00:01:00Z',
  },
  targetLabel: '帖子标题',
  targetUrl: '/posts/1',
  reports: [
    {
      id: 9,
      reason: '<img src=x> 举报原因',
      status: 'OPEN',
      createdAt: '2026-12-21T00:00:00Z',
      contentSnapshot: '<script>alert(1)</script> 原始证据',
      outcome: null,
      resolutionReason: null,
      resolvedAt: null,
    },
    {
      id: 10,
      reason: '第二条原因',
      status: 'OPEN',
      createdAt: '2026-12-21T00:01:00Z',
      contentSnapshot: '不同时间的证据',
      outcome: null,
      resolutionReason: null,
      resolvedAt: null,
    },
  ],
}
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  const session = useSessionStore()
  session.user = { id: 1003, displayName: '版主', status: 'ACTIVE' }
  session.permissions = { administrator: false, moderatedBoardIds: [1] }
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/moderation', component: ModerationPage },
      { path: '/moderation/reports/:targetType/:targetId', component: ModerationPage },
      { path: '/posts/:id', component: { template: '<div />' } },
      { path: '/login', component: { template: '<div />' } },
    ],
  })
  await router.push(path)
  wrapper = mount(ModerationPage, { global: { plugins: [router] } })
  await flushPromises()
  return router
}
function mockDetail(value = record) {
  return vi.spyOn(api, 'reportEvidence').mockImplementation(async () => structuredClone(value))
}

it('shows a scoped queue with status filters, pagination and detail links only', async () => {
  const load = vi
    .spyOn(api, 'moderationReports')
    .mockResolvedValue({ items: [record.target], page: 1, size: 20, total: 21 })
  await open('/moderation')
  expect(load).toHaveBeenCalledWith(1, 'OPEN')
  expect(wrapper.get('ol a').attributes('href')).toBe('/moderation/reports/POST/1')
  expect(wrapper.text()).toContain('对小张的帖子的举报')
  expect(wrapper.findAll('ol > li')).toHaveLength(1)
  expect(wrapper.text()).toContain('2 条有效举报')
  expect(wrapper.text()).not.toContain('已撤回')
  expect(wrapper.text()).not.toContain('举报原因')
  expect(wrapper.find('a[href="/posts/1"]').exists()).toBe(false)
  await wrapper.get('select').setValue('RESOLVED')
  await flushPromises()
  expect(load).toHaveBeenLastCalledWith(1, 'RESOLVED')
  expect(wrapper.get('nav').text()).toContain('下一页')
})

it('renders evidence as text and requires an explicit decision with a valid reason', async () => {
  mockDetail()
  const save = vi.spyOn(api, 'resolveReport').mockResolvedValue({
    ...record,
    target: { ...record.target, status: 'RESOLVED', pendingCount: 0 },
    targetUrl: null,
    reports: record.reports.map((r) => ({
      ...r,
      status: 'RESOLVED',
      outcome: 'HIDE_CONTENT',
      resolutionReason: '违规',
      resolvedAt: '2026-12-21T01:00:00Z',
    })),
  })
  const toast = vi.spyOn(ElMessage, 'success').mockImplementation(() => ({ close: vi.fn() }))
  await open('/moderation/reports/POST/1')
  expect(wrapper.text()).toContain(record.reports[0]!.contentSnapshot)
  expect(wrapper.get('.reasons').attributes('open')).toBeUndefined()
  expect(wrapper.get('.reasons > summary').text()).toBe('举报原因（2 条）')
  expect(wrapper.find('option[value=NO_ACTION]').exists()).toBe(false)
  expect(wrapper.find('img,script').exists()).toBe(false)
  expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
  await wrapper.get('select').setValue('HIDE_CONTENT')
  await wrapper.get('textarea').setValue('　')
  expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
  await wrapper.get('textarea').setValue('a'.repeat(1001))
  expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
  await wrapper.get('textarea').setValue('违规')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledExactlyOnceWith('POST', 1, {
    action: 'HIDE_CONTENT',
    reason: '违规',
    reportIds: [9, 10],
  })
  expect(wrapper.find('form').exists()).toBe(false)
  expect(wrapper.text()).toContain('举报成立')
  expect(wrapper.find('a[href="/posts/1"]').exists()).toBe(false)
  expect(toast).toHaveBeenCalledWith({ message: '处理结果已保存。', duration: 3000 })
})

it('refreshes after a withdrawal/competing decision and disables further resolution', async () => {
  const load = mockDetail()
  vi.spyOn(api, 'resolveReport').mockRejectedValue(
    new ApiError(409, 'REPORT_SET_CHANGED', '状态变化'),
  )
  vi.spyOn(ElMessage, 'warning').mockImplementation(() => ({ close: vi.fn() }))
  await open('/moderation/reports/POST/1')
  load.mockResolvedValue({
    ...record,
    target: { ...record.target, status: 'REJECTED', pendingCount: 0 },
    reports: record.reports.map((r) => ({
      ...r,
      status: 'REJECTED',
      outcome: 'DISMISS',
      resolutionReason: '未违规',
      resolvedAt: '2026-12-21T01:00:00Z',
    })),
  })
  await wrapper.get('select').setValue('DISMISS')
  await wrapper.get('textarea').setValue('未违规')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(load).toHaveBeenCalledTimes(2)
  expect(wrapper.find('form').exists()).toBe(false)
  expect(wrapper.text()).toContain('已驳回')
})

it('clears stale evidence and management permissions on forbidden refresh', async () => {
  const load = mockDetail()
  await open('/moderation/reports/POST/1')
  load.mockRejectedValue(new ApiError(403, 'FORBIDDEN', '没有权限'))
  await wrapper.get('header button').trigger('click')
  await flushPromises()
  expect(wrapper.find('.detail').exists()).toBe(false)
  expect(wrapper.get('[role="alert"]').text()).toContain('没有权限')
  expect(useSessionStore().canModerate).toBe(false)
})

it('preserves unsaved input after a server failure, and blocks duplicate submission', async () => {
  mockDetail()
  let reject!: (reason: unknown) => void
  const save = vi.spyOn(api, 'resolveReport').mockImplementation(
    () =>
      new Promise((_, no) => {
        reject = no
      }),
  )
  await open('/moderation/reports/POST/1')
  await wrapper.get('select').setValue('DISMISS')
  await wrapper.get('textarea').setValue('处理依据')
  await wrapper.get('form').trigger('submit')
  await wrapper.get('form').trigger('submit')
  expect(save).toHaveBeenCalledTimes(1)
  expect(wrapper.get('textarea').attributes('disabled')).toBeDefined()
  reject(new ApiError(500, 'INTERNAL_ERROR', '请稍后重试'))
  await flushPromises()
  expect(wrapper.get('textarea').element.value).toBe('处理依据')
  expect(wrapper.get('[role="alert"]').text()).toContain('请稍后重试')
})

it('ignores late evidence when navigating to another report', async () => {
  let finish!: (value: ReportEvidence) => void
  vi.spyOn(api, 'reportEvidence')
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve
        }),
    )
    .mockResolvedValueOnce({
      ...record,
      target: { ...record.target, targetId: 2, targetAuthorName: '小李' },
    })
  const router = await open('/moderation/reports/POST/1')
  await router.push('/moderation/reports/POST/2')
  await flushPromises()
  finish(record)
  await flushPromises()
  expect(wrapper.get('h2').text()).toContain('小李')
})

it('does not fetch invalid report addresses or unsupported filters', async () => {
  const load = vi.spyOn(api, 'reportEvidence')
  const queue = vi.spyOn(api, 'moderationReports')
  const router = await open('/moderation/reports/POST/NaN')
  expect(load).not.toHaveBeenCalled()
  await router.push('/moderation?status=toString')
  await flushPromises()
  expect(queue).not.toHaveBeenCalled()
  expect(wrapper.get('[role="alert"]').text()).toContain('筛选条件')
})
