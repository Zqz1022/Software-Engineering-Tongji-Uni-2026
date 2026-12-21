import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type Report } from '../../api/client'
import { useSessionStore } from '../auth/session'
import MyReportsPage from './MyReportsPage.vue'

const report: Report = {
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

it('loads the requested page and keeps all report text escaped', async () => {
  const list = vi
    .spyOn(api, 'listMyReports')
    .mockResolvedValue({ items: [report], page: 2, size: 20, total: 21 })
  await open('/reports?page=2')
  expect(list).toHaveBeenCalledWith(2)
  expect(wrapper.text()).toContain('<img src=x> 违规')
  expect(wrapper.find('img').exists()).toBe(false)
  expect(wrapper.get('a[href="/reports/7"]').text()).toContain('已驳回')
  expect(wrapper.get('nav').text()).toContain('第 2 / 2 页')
})

it('displays resolution and removes stale details when access is denied on refresh', async () => {
  const get = vi.spyOn(api, 'getMyReport').mockResolvedValue(report)
  await open('/reports/7')
  expect(wrapper.text()).toContain('未违反规范')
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
  expect(wrapper.text()).not.toContain('<img src=x>')
})
