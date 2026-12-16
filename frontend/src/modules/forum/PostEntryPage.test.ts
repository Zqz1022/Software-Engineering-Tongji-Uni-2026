import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type Post } from '../../api/client'
import { useSessionStore } from '../auth/session'
import PostEntryPage from './PostEntryPage.vue'

const saved: Post = {
  id: 42,
  boardId: 9,
  title: '找队友',
  campus: 'JIADING',
  body: '  <img src=x>\n第二行  ',
  excerpt: '摘要',
  author: {
    id: 1001,
    displayName: '同学甲',
    campus: null,
    avatarUrl: null,
    membership: { active: false, goldName: false, expiresAt: null, decorationCode: null },
  },
  createdAt: '2026-12-12T20:05:00Z',
  updatedAt: '2026-12-12T20:05:00Z',
  commentCount: 0,
  commentsEnabled: true,
  permissions: {
    canEdit: true,
    canDelete: true,
    canReport: false,
    canComment: true,
    canChatWithAuthor: false,
  },
}
let wrapper: ReturnType<typeof mount>

beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '同学甲', status: 'ACTIVE' }
  vi.spyOn(api, 'boards').mockResolvedValue({
    items: [
      { id: 7, name: '课程组队', description: '', code: 'team-up' },
      { id: 9, name: '学习交流', description: '', code: 'study' },
    ],
  })
  vi.spyOn(api, 'campuses').mockResolvedValue({ items: [{ code: 'JIADING', name: '嘉定' }] })
  vi.spyOn(api, 'createPost').mockResolvedValue(saved)
  vi.spyOn(api, 'getPost').mockResolvedValue(saved)
})
afterEach(() => wrapper.unmount())

async function open(path = '/posts/new?boardId=7&page=2') {
  const component = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component },
      { path: '/posts/new', name: 'post-new', component: PostEntryPage },
      { path: '/posts/:postId', name: 'post-detail', component: PostEntryPage },
      { path: '/users/:userId', name: 'user-profile', component },
      { path: '/login', name: 'login', component },
    ],
  })
  await router.push(path)
  wrapper = mount({ template: '<RouterView />' }, { global: { plugins: [router] } })
  await flushPromises()
  return router
}

async function fill() {
  await wrapper.get('#post-board').setValue('9')
  await wrapper.get('#post-campus').setValue('JIADING')
  await wrapper.get('input').setValue('　找队友 ')
  await wrapper.get('textarea').setValue(saved.body)
}

describe('US-04 发布帖子', () => {
  it('prefills the board, submits only once and renders the persisted body as plain text', async () => {
    let finish!: (post: Post) => void
    vi.mocked(api.createPost).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const router = await open()
    expect(wrapper.get<HTMLSelectElement>('#post-board').element.value).toBe('7')
    expect(wrapper.get('header a').attributes('href')).toBe('/?boardId=7&page=2')
    await fill()
    await wrapper.get('form').trigger('submit')
    await wrapper.get('form').trigger('submit')
    expect(api.createPost).toHaveBeenCalledTimes(1)
    expect(api.createPost).toHaveBeenCalledWith({
      title: '找队友',
      body: saved.body,
      campus: 'JIADING',
      boardId: 9,
    })
    expect(wrapper.get('button').attributes('disabled')).toBeDefined()
    expect(api.getPost).not.toHaveBeenCalled()
    finish(saved)
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=9')
    expect(api.getPost).toHaveBeenCalledWith(42)
    expect(wrapper.get('article p').element.textContent).toBe(saved.body)
    expect(wrapper.find('article p img').exists()).toBe(false)
    expect(wrapper.get('article .author').text()).toBe('同学甲')
    expect(wrapper.get('header a').attributes('href')).toBe('/?boardId=9')
  })

  it('validates the selected board, campus, whitespace and Unicode limits before posting', async () => {
    await open('/posts/new?boardId=404')
    expect(wrapper.get('[role=alert]').text()).toContain('板块不存在')
    await wrapper.get('form').trigger('submit')
    expect(wrapper.get('[role=alert]').text()).toContain('校区')
    await fill()
    for (const [field, text] of [
      ['input', '　'],
      ['input', '😀'.repeat(121)],
      ['textarea', '\n '],
      ['textarea', '😀'.repeat(20001)],
    ] as const) {
      await wrapper.get(field).setValue(text)
      await wrapper.get('form').trigger('submit')
      expect(wrapper.get('[role=alert]').text()).toContain(field === 'input' ? '标题' : '正文')
      await fill()
    }
    expect(api.createPost).not.toHaveBeenCalled()
    await wrapper.get('input').setValue('😀'.repeat(120))
    await wrapper.get('textarea').setValue('😀'.repeat(20000))
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(api.createPost).toHaveBeenCalledTimes(1)
  })

  it.each([new Error('offline'), new ApiError(500, 'INTERNAL_ERROR', '服务异常')])(
    'retains the draft and offers to check the board without replaying an uncertain write',
    async (cause) => {
      vi.mocked(api.createPost).mockRejectedValueOnce(cause)
      const router = await open()
      await fill()
      await wrapper.get('form').trigger('submit')
      await flushPromises()
      expect(router.currentRoute.value.name).toBe('post-new')
      expect(wrapper.get('[role=alert] a').attributes('href')).toBe('/?boardId=9')
      expect(wrapper.get<HTMLTextAreaElement>('textarea').element.value).toBe(saved.body)
      expect(wrapper.get('button').attributes('disabled')).toBeUndefined()
      expect(api.createPost).toHaveBeenCalledTimes(1)
    },
  )

  it('removes a disabled board after a rejection while preserving the draft', async () => {
    vi.mocked(api.createPost).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', '板块已停用'))
    await open()
    await fill()
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('重新选择')
    expect(wrapper.get('#post-board').text()).not.toContain('学习交流')
    expect(wrapper.get<HTMLTextAreaElement>('textarea').element.value).toBe(saved.body)
    expect(api.getPost).not.toHaveBeenCalled()
  })

  it.each([
    [401, 'UNAUTHENTICATED'],
    [403, 'ACCOUNT_RESTRICTED'],
  ] as const)('clears session and prevents further writes after %s', async (status, code) => {
    vi.mocked(api.createPost).mockRejectedValueOnce(new ApiError(status, code, '无法发布'))
    const router = await open()
    await fill()
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(wrapper.find('form').exists()).toBe(false)
    if (status === 401) expect(router.currentRoute.value.name).toBe('login')
    else expect(wrapper.get('[role=alert]').text()).toContain('无法发布')
  })

  it('does not leave a previous post visible when a different post is unavailable', async () => {
    const router = await open('/posts/42')
    expect(wrapper.get('h2').text()).toBe(saved.title)
    vi.mocked(api.getPost).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', '不可见'))
    await router.push('/posts/43')
    await flushPromises()
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.get('[role=alert]').text()).toContain('不可见')
  })
})
