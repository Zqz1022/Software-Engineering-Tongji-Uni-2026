import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type PostPage } from '../../api/client'
import { useSessionStore } from '../auth/session'
import PlazaPage from './PlazaPage.vue'

const boards = [
  { id: 7, name: '课程组队', description: '寻找伙伴', code: 'team-up' },
  { id: 9, name: '学习交流', description: '讨论课程', code: 'study' },
]

function result(boardId: number, title: string): PostPage {
  return {
    page: 1,
    size: 20,
    total: 1,
    items: [
      {
        id: 55,
        title,
        boardId,
        campus: 'JIADING',
        excerpt: '<img src=x>😀',
        author: {
          id: 1002,
          displayName: '同学乙',
          avatarUrl: '/avatar.png',
          campus: 'HUXI',
          membership: {
            active: true,
            goldName: true,
            expiresAt: '2099-01-01T00:00:00Z',
            decorationCode: null,
          },
        },
        createdAt: '2026-12-12T20:05:00Z',
        updatedAt: '2026-12-12T20:05:00Z',
        commentCount: 4,
        commentsEnabled: false,
      },
    ],
  }
}
const empty: PostPage = { items: [], total: 0, page: 1, size: 20 }
let wrapper: ReturnType<typeof mount>

beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '同学甲', status: 'ACTIVE' }
  vi.spyOn(api, 'boards').mockResolvedValue({ items: boards })
  vi.spyOn(api, 'campuses').mockResolvedValue({ items: [{ code: 'JIADING', name: '嘉定' }] })
  vi.spyOn(api, 'posts').mockResolvedValue(result(7, '一起组队'))
})
afterEach(() => wrapper.unmount())

async function open(path = '/') {
  const component = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: PlazaPage },
      { path: '/posts/new', name: 'post-new', component },
      { path: '/posts/:postId', name: 'post-detail', component },
      { path: '/users/:userId', name: 'user-profile', component },
      { path: '/login', name: 'login', component },
    ],
  })
  await router.push(path)
  wrapper = mount({ template: '<RouterView />' }, { global: { plugins: [router] } })
  await flushPromises()
  return router
}

describe('US-03 广场', () => {
  it('uses the first enabled board and renders public metadata as plain text in Beijing time', async () => {
    await open()
    expect(api.posts).toHaveBeenCalledWith({ boardId: 7, page: 1 })
    expect(wrapper.get('h2').text()).toBe('课程组队')
    expect(wrapper.get('article p').text()).toBe('<img src=x>😀')
    expect(wrapper.find('article p img').exists()).toBe(false)
    expect(wrapper.get('article img').attributes('src')).toBe('/avatar.png')
    expect(wrapper.get('.gold').text()).toBe('同学乙')
    expect(wrapper.get('time').text()).toMatch(/2026.12.13.*04:05/)
    expect(wrapper.get('.campus').text()).toBe('嘉定')
    expect(wrapper.get('.comments').text()).toContain('4 条评论')
    expect(wrapper.get('.comments').text()).toContain('已关闭评论')
    expect(wrapper.get('h3 a').attributes('href')).toBe('/posts/55?boardId=7')
    expect(wrapper.get('.compose').attributes('href')).toBe('/posts/new?boardId=7')
  })

  it('resets pagination on board change, discards late results and allows posting to an empty board', async () => {
    let finish!: (response: PostPage) => void
    vi.mocked(api.posts)
      .mockResolvedValueOnce({ ...result(7, '第一页'), size: 1, total: 2 })
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve
        }),
      )
      .mockResolvedValueOnce(empty)
    await open()
    await wrapper.get('.pages a').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenLastCalledWith({ boardId: 7, page: 2 })
    expect(wrapper.find('article').exists()).toBe(false)
    await wrapper.get('.boards a:nth-child(2)').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenLastCalledWith({ boardId: 9, page: 1 })
    finish(result(7, '过期响应'))
    await flushPromises()
    expect(wrapper.text()).not.toContain('过期响应')
    expect(wrapper.get('[role=status]').text()).toContain('本板块暂无帖子')
    expect(wrapper.get('.compose').attributes('href')).toBe('/posts/new?boardId=9')
  })

  it('recovers from a page beyond the end', async () => {
    vi.mocked(api.posts).mockResolvedValueOnce({ ...empty, page: 4, total: 1 })
    await open('/?boardId=7&page=4')
    expect(wrapper.text()).toContain('这一页暂无帖子')
    await wrapper.get('.notice a').trigger('click')
    await flushPromises()
    expect(wrapper.get('h3').text()).toBe('一起组队')
  })

  it('keeps the board and page in both entry links when browsing later pages', async () => {
    vi.mocked(api.posts).mockResolvedValue({ ...result(9, '第二页'), page: 2, total: 21 })
    await open('/?boardId=9&page=2')
    expect(wrapper.get('.compose').attributes('href')).toBe('/posts/new?boardId=9&page=2')
    expect(wrapper.get('h3 a').attributes('href')).toBe('/posts/55?boardId=9&page=2')
    expect(wrapper.get('.pages a').text()).toBe('上一页')
  })

  it('hides unavailable boards and never falls back to a different list', async () => {
    vi.mocked(api.boards).mockResolvedValueOnce({ items: [] })
    const router = await open()
    expect(wrapper.text()).toContain('暂无可浏览的板块')
    await router.push('/?boardId=400')
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('板块不存在或已停用')
    expect(api.posts).not.toHaveBeenCalled()
    expect(wrapper.find('.compose').exists()).toBe(false)
  })

  it('clears old content on failure and retries loading the same board', async () => {
    const router = await open()
    vi.mocked(api.posts).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(empty)
    await router.push('/?boardId=9')
    await flushPromises()
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.find('.compose').exists()).toBe(false)
    await wrapper.get('[role=alert] button').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenLastCalledWith({ boardId: 9, page: 1 })
    expect(wrapper.find('.compose').exists()).toBe(true)
  })

  it('clears protected state on account restriction', async () => {
    vi.mocked(api.posts).mockRejectedValue(new ApiError(403, 'ACCOUNT_RESTRICTED', '账号受限'))
    await open()
    expect(wrapper.get('[role=alert]').text()).toContain('账号受限')
    expect(useSessionStore().user).toBeNull()
    expect(wrapper.find('.compose').exists()).toBe(false)
    expect(wrapper.find('article').exists()).toBe(false)
  })

  it('returns to login when the session expires', async () => {
    vi.mocked(api.boards).mockRejectedValue(new ApiError(401, 'UNAUTHENTICATED', '请先登录'))
    const router = await open()
    expect(router.currentRoute.value.path).toBe('/login')
    expect(useSessionStore().user).toBeNull()
    expect(api.posts).not.toHaveBeenCalled()
  })
})
