import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type Report } from '../../api/client'
import { useSessionStore } from '../auth/session'
import MyReportsPage from './MyReportsPage.vue'

const report: Report = {
  targetAuthorName: '小张<img src=x>',
  withdrawnAt: null,
  targetLabel: '相关内容',
  targetUrl: '/posts/1?commentPage=1#comment-1',
  id: 7,
  targetType: 'COMMENT',
  targetId: 1,
  reason: '<img src=x> 违规',
  status: 'REJECTED',
  createdAt: '2026-12-21T00:00:00Z',
  resolvedAt: '2026-12-21T01:00:00Z',
  outcome: 'DISMISS',
  resolutionReason: '未违反规范',
}
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1004, displayName: '举报人', status: 'ACTIVE' }
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/reports/:reportId?', component: MyReportsPage },
      { path: '/login', component: { template: '<div />' } },
    ],
  })
  await router.push(path)
  wrapper = mount(MyReportsPage, { global: { plugins: [router] } })
  await flushPromises()
  return router
}

it('links each overview card only to details, with author and type but no content', async () => {
  const list = vi
    .spyOn(api, 'listMyReports')
    .mockResolvedValue({ items: [report], page: 2, size: 20, total: 21 })
  await open('/reports?page=2')
  expect(list).toHaveBeenCalledWith(2)
  expect(wrapper.text()).toContain('对小张<img src=x>的评论的举报')
  expect(wrapper.text()).not.toContain(report.reason)
  expect(wrapper.text()).not.toContain(report.targetLabel)
  expect(wrapper.find('img').exists()).toBe(false)
  expect(wrapper.text()).not.toContain('举报 #7')
  expect(wrapper.find('.target-link').exists()).toBe(false)
  expect(wrapper.findAll('li a')).toHaveLength(1)
  expect(wrapper.get('a[href="/reports/7"]').text()).toContain('已驳回')
  expect(wrapper.get('nav').text()).toContain('第 2 / 2 页')
})

it('displays resolution and removes stale details when access is denied on refresh', async () => {
  const get = vi.spyOn(api, 'getMyReport').mockResolvedValue(report)
  await open('/reports/7')
  expect(wrapper.text()).toContain('未违反规范')
  expect(wrapper.get('h2').text()).toBe('对小张<img src=x>的评论的举报')
  expect(wrapper.get('.target-link').attributes('href')).toBe(report.targetUrl)
  expect(wrapper.text()).toContain(report.reason)
  expect(wrapper.find('img').exists()).toBe(false)
  get.mockRejectedValue(new ApiError(404, 'NOT_FOUND', '举报记录不存在'))
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('举报记录不存在')
  expect(wrapper.find('.report-detail').exists()).toBe(false)
})

it('ignores a late response for a previously visited report', async () => {
  let resolve!: (result: Report) => void
  vi.spyOn(api, 'getMyReport')
    .mockImplementationOnce(
      () =>
        new Promise((done) => {
          resolve = done
        }),
    )
    .mockResolvedValueOnce({ ...report, id: 8, reason: '当前记录' })
  const router = await open('/reports/7')
  await router.push('/reports/8')
  await flushPromises()
  resolve(report)
  await flushPromises()
  expect(wrapper.text()).toContain('当前记录')
  expect(wrapper.text()).not.toContain(report.reason)
})

it('withdraws in place, then deletes the record with confirmation', async () => {
  vi.spyOn(api, 'getMyReport').mockResolvedValue({ ...report, status: 'OPEN' })
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  const withdraw = vi
    .spyOn(api, 'withdrawMyReport')
    .mockResolvedValue({ ...report, status: 'WITHDRAWN', withdrawnAt: '2026-12-21T02:00:00Z' })
  const remove = vi.spyOn(api, 'deleteMyReport').mockResolvedValue()
  vi.spyOn(api, 'listMyReports').mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  const router = await open('/reports/7')
  await wrapper.get('.report-actions button').trigger('click')
  await flushPromises()
  expect(withdraw).toHaveBeenCalledExactlyOnceWith(7)
  expect(wrapper.text()).toContain('已撤回')
  expect(wrapper.get('.report-actions button').text()).toBe('删除记录')
  await wrapper.get('.report-actions button').trigger('click')
  await flushPromises()
  expect(remove).toHaveBeenCalledExactlyOnceWith(7)
  expect(router.currentRoute.value.path).toBe('/reports')
  expect(wrapper.text()).not.toContain('相关内容')
})

it('keeps a pending report on cancellation or when processing wins a withdrawal race', async () => {
  vi.spyOn(api, 'getMyReport').mockResolvedValue({ ...report, status: 'OPEN' })
  const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
  const withdraw = vi
    .spyOn(api, 'withdrawMyReport')
    .mockRejectedValue(new ApiError(409, 'REPORT_ALREADY_RESOLVED', '举报已处理，无法撤回'))
  await open('/reports/7')
  await wrapper.get('.report-actions button').trigger('click')
  expect(withdraw).not.toHaveBeenCalled()
  confirm.mockReturnValue(true)
  await wrapper.get('.report-actions button').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('无法撤回')
  expect(wrapper.find('.report-detail').exists()).toBe(true)
  expect(wrapper.text()).not.toContain('举报已撤回。')
})

it('returns to the last existing page after deleting the only item on a final page', async () => {
  vi.spyOn(window, 'confirm').mockReturnValue(true)
  vi.spyOn(api, 'deleteMyReport').mockResolvedValue()
  const list = vi
    .spyOn(api, 'listMyReports')
    .mockResolvedValueOnce({ items: [report], page: 2, size: 20, total: 21 })
    .mockResolvedValueOnce({ items: [], page: 2, size: 20, total: 20 })
    .mockResolvedValueOnce({ items: [{ ...report, id: 8 }], page: 1, size: 20, total: 20 })
  const router = await open('/reports?page=2')
  await wrapper.get('.report-actions button').trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query.page).toBe('1')
  expect(list).toHaveBeenLastCalledWith(1)
  expect(wrapper.get('nav').text()).toContain('第 1 / 1 页')
})
