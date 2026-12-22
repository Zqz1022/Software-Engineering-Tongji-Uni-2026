import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { api, ApiError, type SystemNotification } from '../../api/client'
import { useSessionStore } from '../auth/session'
import SystemMessagesPage from './SystemMessagesPage.vue'

const item: SystemNotification = {
  id: 3,
  targetType: 'POST',
  targetId: 1,
  targetLabel: '<img src=x> 标题',
  title: '你的帖子举报成立',
  content: '处理理由：违规<script>alert(1)</script>',
  createdAt: '2026-12-21T00:00:00Z',
  readAt: null,
}
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '作者', status: 'ACTIVE' }
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open(path = '/notifications') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/notifications', component: SystemMessagesPage },
      { path: '/login', component: { template: '<div />' } },
    ],
  })
  await router.push(path)
  wrapper = mount(SystemMessagesPage, { global: { plugins: [router] } })
  await flushPromises()
  return router
}
it('shows the target and moderator reason as text, with a read action', async () => {
  vi.spyOn(api, 'notifications').mockResolvedValue({ items: [item], page: 1, size: 20, total: 1 })
  const read = vi
    .spyOn(api, 'readNotification')
    .mockResolvedValue({ ...item, readAt: '2026-12-21T01:00:00Z' })
  await open()
  expect(wrapper.text()).toContain(item.content)
  expect(wrapper.find('img,script').exists()).toBe(false)
  expect(wrapper.get('li .badge').text()).toBe('未读')
  await wrapper.get('li button').trigger('click')
  await flushPromises()
  expect(read).toHaveBeenCalledExactlyOnceWith(3)
  expect(wrapper.get('li .badge').text()).toBe('已读')
  expect(wrapper.find('li button').exists()).toBe(false)
})
it('retains unread state and shows a retryable failure when acknowledgement fails', async () => {
  vi.spyOn(api, 'notifications').mockResolvedValue({ items: [item], page: 1, size: 20, total: 1 })
  vi.spyOn(api, 'readNotification').mockRejectedValue(
    new ApiError(500, 'INTERNAL_ERROR', '请稍后重试'),
  )
  await open()
  await wrapper.get('li button').trigger('click')
  await flushPromises()
  expect(wrapper.get('li .badge').text()).toBe('未读')
  expect(wrapper.get('[role="alert"]').text()).toContain('请稍后重试')
})
it('clears stale messages after logout even while a request is pending', async () => {
  let finish!: (value: {
    items: SystemNotification[]
    page: number
    size: number
    total: number
  }) => void
  vi.spyOn(api, 'notifications').mockImplementation(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  await open()
  useSessionStore().user = null
  await flushPromises()
  finish({ items: [item], page: 1, size: 20, total: 1 })
  await flushPromises()
  expect(wrapper.find('li').exists()).toBe(false)
})
it('supports empty pages and rejects invalid pagination locally', async () => {
  const load = vi
    .spyOn(api, 'notifications')
    .mockResolvedValue({ items: [], page: 2, size: 20, total: 21 })
  const router = await open('/notifications?page=2')
  expect(load).toHaveBeenCalledWith(2)
  expect(wrapper.get('nav').text()).toContain('上一页')
  await router.push('/notifications?page=-1')
  await flushPromises()
  expect(load).toHaveBeenCalledTimes(1)
  expect(wrapper.get('[role="alert"]').text()).toContain('页码无效')
})
