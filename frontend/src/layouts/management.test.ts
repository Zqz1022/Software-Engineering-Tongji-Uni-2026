import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import App from '../App.vue'
// Preload lazy layout dependencies outside the first test's navigation timeout.
import './AppLayout.vue'
import './AuthenticatedLayout.vue'
import './ManagementLayout.vue'
import '../modules/auth/ForbiddenPage.vue'
import { createAppRouter } from '../router'
import { api, ApiError, type PermissionSet } from '../api/client'
import { useSessionStore } from '../modules/auth/session'
import { useChatStore } from '../modules/chat/store'
import { useNotificationStore } from '../modules/notifications/store'

// Keep the actual layout, menu, guards and moderation page; the forum feed is unrelated.
vi.mock('../modules/forum/PlazaPage.vue', () => ({ default: { template: '<h1>广场</h1>' } }))
vi.mock('../modules/auth/LoginPage.vue', () => ({ default: { template: '<h1>登录</h1>' } }))

let wrapper: ReturnType<typeof mount> | undefined
let roles: PermissionSet
beforeEach(() => {
  setActivePinia(createPinia())
  roles = { administrator: false, moderatedBoardIds: [] }
  vi.spyOn(api, 'me').mockResolvedValue({ id: 1002, displayName: '测试用户', status: 'ACTIVE' })
  vi.spyOn(api, 'myProfile').mockResolvedValue({
    id: 1002,
    displayName: '测试用户',
    avatarUrl: null,
    campus: null,
    membership: { active: false, goldName: false, expiresAt: null, decorationCode: null },
  })
  vi.spyOn(api, 'permissions').mockImplementation(async () => structuredClone(roles))
  vi.spyOn(api, 'boards').mockResolvedValue({
    items: [
      { id: 1, code: 'study', name: '学习交流', description: '学习交流' },
      { id: 2, code: 'team-up', name: '课程组队', description: '课程组队' },
    ],
  })
  vi.spyOn(api, 'moderationReports').mockResolvedValue({ items: [], total: 0, page: 1, size: 20 })
  vi.spyOn(useChatStore(), 'start').mockImplementation(() => {})
  vi.spyOn(useChatStore(), 'stop').mockImplementation(() => {})
  vi.spyOn(useNotificationStore(), 'start').mockImplementation(() => {})
  vi.spyOn(useNotificationStore(), 'stop').mockImplementation(() => {})
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  document.body.innerHTML = ''
})

async function open(path: string) {
  const router = createAppRouter(createMemoryHistory())
  await router.push(path)
  await router.isReady()
  wrapper = mount(App, {
    attachTo: document.body,
    global: {
      plugins: [router],
      stubs: {
        // Playwright covers the real dropdown, including keyboard and teleport behavior.
        ElDropdown: { template: '<div><slot /><slot name="dropdown" /></div>' },
        ElDropdownMenu: { template: '<div role="menu"><slot /></div>' },
        ElDropdownItem: { template: '<button role="menuitem"><slot /></button>' },
      },
    },
  })
  await flushPromises()
  return router
}
async function menuItems() {
  await wrapper!.get('button[aria-label="账号菜单"]').trigger('click')
  await flushPromises()
  return Array.from(document.querySelectorAll('[role="menuitem"]')).map((item) => item.textContent)
}

describe('management workspace access', () => {
  it.each([false, true])(
    'does not grant ordinary users management rights through VIP=%s',
    async (vip) => {
      vi.mocked(api.myProfile).mockResolvedValue({
        id: 1002,
        displayName: '测试用户',
        avatarUrl: null,
        campus: null,
        membership: { active: vip, goldName: vip, expiresAt: null, decorationCode: null },
      })
      const router = await open('/')
      expect(await menuItems()).not.toContain('版主工作台')
      expect(document.body.textContent).not.toContain('管理后台')
      for (const path of ['/moderation', '/moderation/reports/POST/1', '/admin']) {
        await router.push(path)
        await flushPromises()
        expect(router.currentRoute.value.path).toBe('/forbidden')
        expect(wrapper!.text()).toContain('无权访问')
        expect(wrapper!.find('.management-layout').exists()).toBe(false)
      }
      expect(api.moderationReports).not.toHaveBeenCalled()
    },
  )

  it('gives a moderator a scoped layout and keeps administration inaccessible', async () => {
    roles.moderatedBoardIds = [1]
    const router = await open('/')
    expect(await menuItems()).toContain('版主工作台')
    await router.push('/moderation')
    await flushPromises()
    expect(wrapper!.find('.primary-nav').exists()).toBe(false)
    expect(wrapper!.get('.management-scope').text()).toContain('学习交流')
    expect(wrapper!.get('.management-scope').text()).not.toContain('课程组队')
    expect(wrapper!.find('a[href="/admin"]').exists()).toBe(false)
    expect(wrapper!.get('.management-content').text()).toContain('举报管理')
    await router.push('/admin')
    expect(router.currentRoute.value.path).toBe('/forbidden')
  })

  it('gives administrators public moderation and membership operations entries', async () => {
    roles.administrator = true
    const router = await open('/')
    expect(await menuItems()).toContain('管理后台')
    await router.push('/admin')
    await flushPromises()
    expect(wrapper!.get('h1').text()).toBe('管理概览')
    expect(wrapper!.get('.management-scope').text()).toContain('全站公开内容')
    expect(wrapper!.get('.management-content a[href="/admin/membership/plans"]').text()).toContain(
      'VIP 套餐',
    )
    expect(wrapper!.get('.management-content a[href="/admin/membership/orders"]').text()).toContain(
      '充值订单',
    )
    expect(wrapper!.find('.upcoming-tools').exists()).toBe(false)
    await router.push('/moderation')
    await flushPromises()
    expect(wrapper!.get('.management-header').text()).toContain('管理后台')
    expect(wrapper!.get('.management-nav a[href="/moderation"]').classes()).toContain('is-active')
    expect(wrapper!.get('.management-content').text()).toContain('举报管理')
  })

  it('preserves subscriptions and unread state across layout switches, then cleans up on logout', async () => {
    roles.administrator = true
    const router = await open('/')
    const chat = useChatStore()
    const notices = useNotificationStore()
    notices.unreadCount = 5
    for (const path of ['/admin', '/moderation', '/vip', '/admin', '/']) {
      await router.push(path)
      await flushPromises()
    }
    expect(chat.start).toHaveBeenCalledTimes(1)
    expect(notices.start).toHaveBeenCalledTimes(1)
    expect(chat.stop).not.toHaveBeenCalled()
    expect(notices.unreadCount).toBe(5)
    vi.spyOn(api, 'logout').mockResolvedValue(undefined)
    await useSessionStore().logout()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/login')
    expect(chat.stop).toHaveBeenCalled()
    expect(notices.stop).toHaveBeenCalled()
  })

  it('removes a mounted workspace when a server response invalidates management rights', async () => {
    roles.moderatedBoardIds = [1]
    const router = await open('/moderation')
    roles.moderatedBoardIds = []
    vi.mocked(api.moderationReports).mockRejectedValue(new ApiError(403, 'FORBIDDEN', '权限已撤回'))
    await wrapper!.get('.moderation header button').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/forbidden')
    expect(wrapper!.find('.management-layout').exists()).toBe(false)
    expect(useSessionStore().canModerate).toBe(false)
  })

  it('returns to the plaza once after confirmed self revocation without looping session restores', async () => {
    roles.administrator = true
    const router = await open('/admin')
    const previousReads = vi.mocked(api.me).mock.calls.length
    roles = { administrator: false, moderatedBoardIds: [] }
    useSessionStore().permissions = { ...roles }
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/')
    expect(wrapper!.find('.management-layout').exists()).toBe(false)
    expect(wrapper!.text()).toContain('广场')
    expect(vi.mocked(api.me).mock.calls.length - previousReads).toBe(1)
  })

  it('rechecks a revoked administrator grant before navigation', async () => {
    roles.administrator = true
    const router = await open('/admin')
    await router.push('/')
    roles = { administrator: false, moderatedBoardIds: [1] }
    await router.push('/admin')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/forbidden')
    await router.push('/moderation')
    await flushPromises()
    expect(wrapper!.get('.management-header').text()).toContain('版主工作台')
  })

  it('keeps a permission scope when board labels cannot be loaded', async () => {
    roles.moderatedBoardIds = [42]
    vi.mocked(api.boards).mockRejectedValue(new Error('暂不可用'))
    await open('/moderation')
    expect(wrapper!.get('.management-scope').text()).toContain('板块 42')
    expect(useSessionStore().canModerateBoard(42)).toBe(true)
  })

  it.each(['/admin', '/moderation', '/moderation/reports/POST/1'])(
    'requires login for %s after session expiry',
    async (path) => {
      vi.mocked(api.me).mockRejectedValue(new ApiError(401, 'UNAUTHENTICATED', '请登录'))
      const router = await open(path)
      expect(router.currentRoute.value.path).toBe('/login')
      expect(wrapper!.find('.management-layout').exists()).toBe(false)
      expect(api.moderationReports).not.toHaveBeenCalled()
    },
  )
})
