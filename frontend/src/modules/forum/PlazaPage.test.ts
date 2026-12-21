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

describe('US-09 搜索与校区筛选', () => {
  const input = () => wrapper.get<HTMLInputElement>('input[type=search]')
  const campus = () => wrapper.get<HTMLSelectElement>('select[aria-label="筛选校区"]')
  const scope = () => wrapper.get<HTMLSelectElement>('select[aria-label="搜索范围"]')
  async function search() {
    await wrapper.get('form[role=search]').trigger('submit')
    await flushPromises()
  }

  it('searches all boards by default, keeps special characters literal and labels the board', async () => {
    const router = await open()
    const keyword = '<b>组队</b> + 50%_!&?#'
    await input().setValue('　' + keyword + ' ')
    await campus().setValue('JIADING')
    expect(api.posts).toHaveBeenCalledTimes(1)
    vi.mocked(api.posts).mockResolvedValueOnce(result(9, '正文命中'))
    await search()
    expect(vi.mocked(api.posts).mock.lastCall?.[0]).toStrictEqual({
      keyword,
      campus: 'JIADING',
      page: 1,
    })
    expect(router.currentRoute.value.query).toEqual({ keyword, campus: 'JIADING' })
    expect(wrapper.get('h2').text()).toBe('全部板块')
    expect(wrapper.get('article .board').text()).toBe('学习交流')
    expect(wrapper.get('.summary').text()).toContain(keyword)
    expect(wrapper.find('.summary b').exists()).toBe(false)
    await wrapper.get('h3 a').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('post-detail')
    expect(router.currentRoute.value.query).toEqual({
      keyword,
      campus: 'JIADING',
    })
  })

  it('keeps submitted filters on pagination and board changes, resets page, and clears optional parameters', async () => {
    vi.mocked(api.posts).mockResolvedValueOnce({ ...result(9, '第二页'), page: 2, total: 21 })
    const router = await open('/?boardId=9&campus=JIADING&keyword=组队&page=2')
    expect(input().element.value).toBe('组队')
    expect(scope().element.value).toBe('9')
    expect(campus().element.value).toBe('JIADING')
    await input().setValue('未提交')
    await wrapper.get('.pages a').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenLastCalledWith({
      boardId: 9,
      campus: 'JIADING',
      keyword: '组队',
      page: 1,
    })
    expect(input().element.value).toBe('组队')
    await wrapper.get('.boards a').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({
      boardId: '7',
      campus: 'JIADING',
      keyword: '组队',
    })
    await input().setValue('')
    await search()
    expect(vi.mocked(api.posts).mock.lastCall?.[0]).toStrictEqual({
      boardId: 7,
      campus: 'JIADING',
      page: 1,
    })
    await wrapper.get('button[aria-label="清除筛选"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ boardId: '7' })
    expect(campus().element.value).toBe('')
    expect(vi.mocked(api.posts).mock.lastCall?.[0]).toStrictEqual({ boardId: 7, page: 1 })
  })

  it('distinguishes no matches from an out-of-range page and retries the original search', async () => {
    vi.mocked(api.posts)
      .mockResolvedValueOnce({ ...empty, page: 5, total: 2 })
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce(empty)
    await open('/?keyword=图书馆&page=5')
    await wrapper.get('.notice a').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('重试')
    await input().setValue('其他草稿')
    await wrapper.get('[role=alert] button').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenLastCalledWith({ keyword: '图书馆', page: 1 })
    expect(wrapper.get('[role=status]').text()).toContain('没有找到符合条件的帖子')
    expect(wrapper.find('article').exists()).toBe(false)
  })

  it('rejects blank and oversized queries and counts code points after trimming', async () => {
    await open('/?boardId=7&page=3')
    for (const invalid of ['', '　 ', '😀'.repeat(101)]) {
      await input().setValue(invalid)
      await search()
      expect(wrapper.get('form [role=alert]').text()).toContain('关键词')
    }
    expect(api.posts).toHaveBeenCalledTimes(1)
    const keyword = '😀'.repeat(100)
    await input().setValue(' ' + keyword + '　')
    await scope().setValue('9')
    await search()
    expect(api.posts).toHaveBeenLastCalledWith({ boardId: 9, keyword, page: 1 })
    expect(wrapper.find('[role=alert]').exists()).toBe(false)
  })

  it.each([
    'keyword=',
    'keyword',
    'keyword=a&keyword=b',
    'campus=OTHER',
    'campus=JIADING&campus=JIADING',
  ])('refuses malformed URL filters instead of fetching more posts: %s', async (params) => {
    await open('/?' + params)
    expect(wrapper.get('[role=alert]').text()).toMatch(/校区|关键词/)
    expect(api.posts).not.toHaveBeenCalled()
    await wrapper.get('button[aria-label="清除筛选"]').trigger('click')
    await flushPromises()
    expect(api.posts).toHaveBeenCalledExactlyOnceWith({ boardId: 7, page: 1 })
  })

  it('ignores late results, refreshes a repeated search and removes results on session expiry', async () => {
    let resolve!: (page: PostPage) => void
    vi.mocked(api.posts).mockReturnValueOnce(
      new Promise((finish) => {
        resolve = finish
      }),
    )
    const router = await open('/?keyword=旧')
    await input().setValue('新')
    await search()
    resolve(result(9, '过期结果'))
    await flushPromises()
    expect(wrapper.get('h3').text()).toBe('一起组队')
    vi.mocked(api.posts).mockRejectedValueOnce(new ApiError(401, 'UNAUTHENTICATED', '请先登录'))
    await search()
    expect(router.currentRoute.value.path).toBe('/login')
    expect(useSessionStore().user).toBeNull()
    expect(wrapper.find('article').exists()).toBe(false)
  })
})
