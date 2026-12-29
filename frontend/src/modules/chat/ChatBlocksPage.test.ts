import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { RouterLinkStub } from '@vue/test-utils'
import { api } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useChatStore } from './store'
import ChatBlocksPage from './ChatBlocksPage.vue'

const user = (id: number) => ({
  id,
  displayName: '同学' + id,
  avatarUrl: null,
  campus: null,
  membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
})
const result = (ids: number[], page = 1, total = ids.length) => ({
  items: ids.map((id) => ({ user: user(id), createdAt: '2026-12-29T00:00:00Z' })),
  page,
  size: 100,
  total,
})
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '本人', status: 'ACTIVE' }
  vi.spyOn(useChatStore(), 'recover').mockResolvedValue()
  vi.spyOn(window, 'confirm').mockReturnValue(true)
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open() {
  wrapper = mount(ChatBlocksPage, {
    global: {
      stubs: {
        RouterLink: RouterLinkStub,
        UserAvatar: true,
        VipNickname: { props: ['name'], template: '<span>{{ name }}</span>' },
      },
    },
  })
  await flushPromises()
}
function button(label: string) {
  return wrapper.findAll('button').find((node) => node.text() === label)!
}
it('loads only the current page and displays an empty state', async () => {
  const list = vi.spyOn(api, 'blocks').mockResolvedValue(result([]))
  await open()
  expect(list).toHaveBeenCalledExactlyOnceWith(1)
  expect(wrapper.text()).toContain('你还没有拉黑任何账号')
})
it('paginates and returns to the remaining last page after unblocking', async () => {
  const list = vi
    .spyOn(api, 'blocks')
    .mockResolvedValueOnce(result([1002], 1, 101))
    .mockResolvedValueOnce(result([1003], 2, 101))
    .mockResolvedValueOnce(result([], 2, 100))
    .mockResolvedValueOnce(result([1002], 1, 100))
  const remove = vi.spyOn(api, 'unblock').mockResolvedValue()
  await open()
  await button('下一页').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('第 2 / 2 页')
  await button('解除拉黑').trigger('click')
  await flushPromises()
  expect(remove).toHaveBeenCalledExactlyOnceWith(1003)
  expect(list.mock.calls.map(([page]) => page)).toEqual([1, 2, 2, 1])
  expect(wrapper.text()).toContain('第 1 / 1 页')
  expect(useChatStore().recover).toHaveBeenCalledOnce()
})
it('keeps the account when cancellation or a failed delete occurs', async () => {
  vi.spyOn(api, 'blocks').mockResolvedValue(result([1002]))
  const remove = vi.spyOn(api, 'unblock').mockRejectedValue(new Error('网络中断'))
  await open()
  vi.mocked(window.confirm).mockReturnValueOnce(false)
  await button('解除拉黑').trigger('click')
  await flushPromises()
  expect(remove).not.toHaveBeenCalled()
  await button('解除拉黑').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('网络中断')
  expect(wrapper.text()).toContain('同学1002')
  expect(useChatStore().recover).not.toHaveBeenCalled()
})
it('retries a failed list request', async () => {
  vi.spyOn(api, 'blocks')
    .mockRejectedValueOnce(new Error('暂不可用'))
    .mockResolvedValueOnce(result([1002]))
  await open()
  expect(wrapper.get('[role="alert"]').text()).toContain('暂不可用')
  await button('重新加载').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('同学1002')
  expect(wrapper.find('[role="alert"]').exists()).toBe(false)
})
it('does not expose a late old-account list after logout', async () => {
  let resolve!: (value: ReturnType<typeof result>) => void
  vi.spyOn(api, 'blocks').mockReturnValue(
    new Promise((done) => {
      resolve = done
    }),
  )
  await open()
  useSessionStore().user = null
  resolve(result([1002]))
  await flushPromises()
  expect(wrapper.text()).not.toContain('同学1002')
})
it('prevents duplicate deletes and distinguishes successful deletion from sync failure', async () => {
  vi.spyOn(api, 'blocks')
    .mockResolvedValueOnce(result([1002]))
    .mockResolvedValueOnce(result([]))
  let done!: () => void
  const remove = vi.spyOn(api, 'unblock').mockReturnValue(
    new Promise<void>((resolve) => {
      done = resolve
    }),
  )
  vi.mocked(useChatStore().recover).mockRejectedValue(new Error('同步失败'))
  await open()
  await button('解除拉黑').trigger('click')
  expect(wrapper.findAll('button').some((node) => node.attributes('disabled') !== undefined)).toBe(
    true,
  )
  done()
  await flushPromises()
  expect(remove).toHaveBeenCalledOnce()
  expect(wrapper.text()).toContain('你还没有拉黑任何账号')
  expect(wrapper.get('[role="alert"]').text()).toContain('已解除拉黑，会话同步失败')
})
