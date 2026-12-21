import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type CommentPage, type Post } from '../../api/client'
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
  vi.spyOn(api, 'updatePost').mockResolvedValue(saved)
  vi.spyOn(api, 'createPost').mockResolvedValue(saved)
  vi.spyOn(api, 'getPost').mockResolvedValue({ ...saved })
  vi.spyOn(api, 'listComments').mockResolvedValue({ items: [], total: 0, page: 1, size: 20 })
})
afterEach(() => wrapper.unmount())

async function open(path = '/posts/new?boardId=7&page=2') {
  const component = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component },
      { path: '/posts/new', name: 'post-new', component: PostEntryPage },
      { path: '/posts/:postId/edit', name: 'post-edit', component: PostEntryPage },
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

describe('US-09 返回搜索结果', () => {
  it('keeps cross-board search and list page through editing, excluding comment pagination', async () => {
    const router = await open('/posts/42?keyword=组队&campus=JIADING&page=2&commentPage=3')
    await wrapper.get('.edit').trigger('click')
    await flushPromises()
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(api.updatePost).toHaveBeenCalledOnce()
    await wrapper.get('header a').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({
      keyword: '组队',
      campus: 'JIADING',
      page: '2',
    })
  })
})

describe('US-05 查看帖子详情', () => {
  const comment: CommentPage['items'][number] = {
    id: 17,
    postId: saved.id,
    author: {
      ...saved.author,
      id: 1002,
      displayName: '同学乙',
      avatarUrl: '/avatar.png',
      membership: {
        active: true,
        goldName: true,
        expiresAt: '2099-01-01T00:00:00Z',
        decorationCode: null,
      },
    },
    body: '  <img src=x>😀\n第二行  ',
    createdAt: saved.createdAt,
    canDelete: false,
    canReport: true,
  }
  const first = { items: [comment], page: 1, size: 1, total: 2 }

  it('shows public authors, escaped text and Beijing time, keeping both page numbers independent', async () => {
    vi.mocked(api.listComments)
      .mockResolvedValueOnce(first)
      .mockResolvedValueOnce({
        ...first,
        page: 2,
        items: [{ ...comment, id: 18, author: saved.author, body: '收到' }],
      })
    const router = await open('/posts/42?boardId=9&page=3')
    expect(api.listComments).toHaveBeenCalledWith(42, 1)
    expect(wrapper.get('article .comments').text()).toContain('2 条评论')
    expect(wrapper.get('article .comments').attributes('href')).toBe('#comments')
    expect(wrapper.get('article button').attributes('disabled')).toBeDefined()
    const item = wrapper.get('#comments li')
    expect(item.get('a').attributes('href')).toBe('/users/1002')
    expect(item.get('img').attributes('src')).toBe('/avatar.png')
    expect(item.get('.gold').text()).toBe('同学乙')
    expect(item.get('time').text()).toMatch(/2026.12.13.*04:05/)
    expect(item.get('p').element.textContent).toBe(comment.body)
    expect(item.find('p img').exists()).toBe(false)
    expect(item.text()).not.toContain('楼主')
    await wrapper.get('#comments nav a').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ boardId: '9', page: '3', commentPage: '2' })
    expect(api.listComments).toHaveBeenLastCalledWith(42, 2)
    expect(api.getPost).toHaveBeenCalledTimes(1)
    expect(wrapper.get('#comments li').text()).toContain('楼主')
    expect(wrapper.get('#comments li p').text()).toBe('收到')
    expect(wrapper.get('#comments nav a').text()).toBe('上一页')
    expect(wrapper.get('header a').attributes('href')).toBe('/?boardId=9&page=3')
  })

  it('keeps public history when comments are closed and honors chat permissions independently', async () => {
    const other = {
      ...saved,
      author: comment.author,
      commentsEnabled: false,
      permissions: { ...saved.permissions, canComment: false, canChatWithAuthor: true },
    }
    vi.mocked(api.getPost)
      .mockResolvedValueOnce(other)
      .mockResolvedValueOnce({
        ...other,
        id: 43,
        commentsEnabled: true,
        permissions: { ...other.permissions, canChatWithAuthor: false },
      })
    vi.mocked(api.listComments).mockResolvedValueOnce(first)
    const router = await open('/posts/42')
    expect(wrapper.get('article').text()).toContain('已关闭评论')
    expect(wrapper.find('#comments textarea').exists()).toBe(false)
    expect(wrapper.find('article .comments').exists()).toBe(false)
    expect(wrapper.get('#comments p').element.textContent).toBe(comment.body)
    expect(wrapper.get('article button').attributes('disabled')).toBeUndefined()
    await router.push('/posts/43')
    await flushPromises()
    expect(wrapper.get('article').text()).toContain('暂不可评论')
    expect(wrapper.find('#comments textarea').exists()).toBe(false)
    expect(wrapper.get('article button').attributes('disabled')).toBeDefined()
    expect(wrapper.get('#comments').text()).toContain('暂无评论')
  })

  it('clears access when the session expires while opening a chat with the author', async () => {
    vi.mocked(api.getPost).mockResolvedValueOnce({
      ...saved,
      author: comment.author,
      permissions: { ...saved.permissions, canChatWithAuthor: true },
    })
    vi.spyOn(api, 'openConversation').mockRejectedValueOnce(
      new ApiError(401, 'UNAUTHENTICATED', '请登录'),
    )
    const router = await open('/posts/42')
    await wrapper.get('article button').trigger('click')
    await flushPromises()
    expect(api.openConversation).toHaveBeenCalledWith(comment.author.id)
    expect(useSessionStore().user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('recovers from malformed and out-of-range comment pages without changing the board', async () => {
    vi.mocked(api.listComments).mockResolvedValueOnce({ ...first, items: [], page: 999 })
    const router = await open('/posts/42?boardId=9&commentPage=0')
    expect(api.listComments).not.toHaveBeenCalled()
    expect(wrapper.get('#comments [role=alert]').text()).toContain('页码无效')
    await router.push('/posts/42?boardId=9&commentPage=999')
    await flushPromises()
    expect(wrapper.get('#comments').text()).toContain('这一页暂无评论')
    await wrapper.get('#comments a').trigger('click')
    await flushPromises()
    expect(api.listComments).toHaveBeenLastCalledWith(42, 1)
    expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=9')
  })

  it('retries just the comments and discards a late page after a post change', async () => {
    let finish!: (page: CommentPage) => void
    vi.mocked(api.listComments)
      .mockRejectedValueOnce(new Error('offline'))
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve
        }),
      )
    const router = await open('/posts/42?commentPage=2')
    expect(wrapper.get('article h2').text()).toBe(saved.title)
    await wrapper.get('#comments [role=alert] button').trigger('click')
    await flushPromises()
    expect(api.listComments).toHaveBeenLastCalledWith(42, 2)
    expect(api.getPost).toHaveBeenCalledTimes(1)
    vi.mocked(api.getPost).mockResolvedValueOnce({ ...saved, id: 43 })
    await router.push('/posts/43')
    await flushPromises()
    finish(first)
    await flushPromises()
    expect(api.listComments).toHaveBeenLastCalledWith(43, 1)
    expect(wrapper.get('#comments').text()).toContain('暂无评论')
    expect(wrapper.find('#comments li').exists()).toBe(false)
  })

  it.each([
    [401, 'UNAUTHENTICATED'],
    [403, 'ACCOUNT_RESTRICTED'],
    [404, 'NOT_FOUND'],
  ] as const)('removes the post and comments when access changes (%s)', async (status, code) => {
    vi.mocked(api.listComments)
      .mockResolvedValueOnce(first)
      .mockRejectedValueOnce(new ApiError(status, code, '账号受限'))
    const router = await open('/posts/42')
    await wrapper.get('#comments nav a').trigger('click')
    await flushPromises()
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.find('#comments').exists()).toBe(false)
    if (status === 404) {
      expect(wrapper.get('[role=alert]').text()).toContain('不可见')
      expect(useSessionStore().user?.id).toBe(1001)
    } else {
      expect(useSessionStore().user).toBeNull()
      if (status === 401) expect(router.currentRoute.value.name).toBe('login')
      else expect(wrapper.get('[role=alert]').text()).toContain('账号受限')
    }
  })
})

describe('US-06 发表评论', () => {
  const comment: CommentPage['items'][number] = {
    id: 20,
    postId: saved.id,
    author: saved.author,
    body: '  <b>好</b> 😀\n  ',
    createdAt: saved.createdAt,
    canDelete: true,
    canReport: false,
  }
  const first = { items: [comment], total: 1, size: 20, page: 1 }
  const draft = () => wrapper.get<HTMLTextAreaElement>('#comments textarea')
  const submit = () => wrapper.get('#comments form').trigger('submit')

  it('validates blank and oversized drafts, counts emoji and posts the untrimmed text once', async () => {
    let finish!: (saved: typeof comment) => void
    vi.spyOn(api, 'createComment').mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    await open('/posts/42')
    for (const body of ['', '\t　\n\u00A0\uFEFF', '😀'.repeat(2001)]) {
      await draft().setValue(body)
      await submit()
      expect(wrapper.get('#comments [role=alert]').text()).toContain('评论不能为空')
    }
    expect(api.createComment).not.toHaveBeenCalled()
    const body = ' \n' + '😀'.repeat(1997) + ' '
    await draft().setValue(body)
    expect(wrapper.get('#comment-count').text()).toBe('2000 / 2000')
    await submit()
    await submit()
    expect(api.createComment).toHaveBeenCalledExactlyOnceWith(42, { body })
    expect(draft().element.disabled).toBe(true)
    expect(wrapper.get('#comments form button').attributes('disabled')).toBeDefined()
    expect(wrapper.find('#comments li').exists()).toBe(false)
    vi.mocked(api.listComments).mockResolvedValueOnce({ ...first, items: [{ ...comment, body }] })
    finish({ ...comment, body })
    await flushPromises()
    expect(draft().element.value).toBe('')
    expect(wrapper.get('#comments li p').element.textContent).toBe(body)
    expect(wrapper.get('article .comments').text()).toContain('1 条评论')
    expect(api.listComments).toHaveBeenCalledTimes(2)
  })

  it('finds the published comment on a new last page even if the count changed meanwhile', async () => {
    vi.spyOn(api, 'createComment').mockResolvedValue(comment)
    const earlier = { ...comment, id: 19, body: '先到的评论' }
    vi.mocked(api.listComments)
      .mockResolvedValueOnce({ ...first, items: [], total: 0, size: 1 })
      .mockResolvedValueOnce({ ...first, items: [earlier], total: 2, size: 1 })
      .mockResolvedValueOnce({ ...first, total: 2, size: 1, page: 2 })
    const router = await open('/posts/42?boardId=9&page=3')
    await draft().setValue(comment.body)
    await submit()
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ boardId: '9', page: '3', commentPage: '2' })
    expect(api.listComments).toHaveBeenLastCalledWith(42, 2)
    expect(wrapper.get('#comments li p').element.textContent).toBe(comment.body)
    expect(wrapper.find('#comments li b').exists()).toBe(false)
    expect(wrapper.get('#comments li').text()).toContain('楼主')
    expect(wrapper.get('article .comments').text()).toContain('2 条评论')
  })

  it('retries just the list after a successful write and a failed refresh', async () => {
    vi.spyOn(api, 'createComment').mockResolvedValue(comment)
    await open('/posts/42')
    vi.mocked(api.listComments)
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce(first)
    await draft().setValue(comment.body)
    await submit()
    await flushPromises()
    expect(wrapper.get('#comments form').text()).toContain('评论已发表')
    expect(draft().element.value).toBe('')
    await wrapper.get('#comments [role=alert] button').trigger('click')
    await flushPromises()
    expect(api.createComment).toHaveBeenCalledTimes(1)
    expect(wrapper.get('#comments li p').element.textContent).toBe(comment.body)
  })

  it.each([new Error('offline'), new ApiError(500, 'INTERNAL_ERROR', '服务异常')])(
    'keeps the draft and avoids automatic resubmission on an uncertain write',
    async (cause) => {
      vi.spyOn(api, 'createComment').mockRejectedValue(cause)
      await open('/posts/42')
      await draft().setValue(comment.body)
      await submit()
      await flushPromises()
      expect(wrapper.get('#comments [role=alert]').text()).toContain('无法确认发表结果')
      expect(draft().element.value).toBe(comment.body)
      expect(draft().element.disabled).toBe(false)
      expect(wrapper.find('#comments li').exists()).toBe(false)
      vi.mocked(api.listComments).mockResolvedValueOnce(first)
      await wrapper.get('#comments [role=alert] button').trigger('click')
      await flushPromises()
      expect(wrapper.get('#comments li p').element.textContent).toBe(comment.body)
      expect(draft().element.value).toBe(comment.body)
      expect(api.createComment).toHaveBeenCalledTimes(1)
    },
  )

  it('keeps the existing comments and a copyable draft if the post just closed', async () => {
    vi.spyOn(api, 'createComment').mockRejectedValue(new ApiError(409, 'COMMENTS_CLOSED', '已关闭'))
    vi.mocked(api.listComments).mockResolvedValue(first)
    await open('/posts/42')
    await draft().setValue('我的草稿')
    await submit()
    await flushPromises()
    expect(wrapper.get('article').text()).toContain('已关闭评论')
    expect(wrapper.get('#comments li p').element.textContent).toBe(comment.body)
    expect(draft().element.value).toBe('我的草稿')
    expect(draft().element.readOnly).toBe(true)
    expect(wrapper.find('#comments form button').exists()).toBe(false)
    await submit()
    expect(api.createComment).toHaveBeenCalledTimes(1)
  })

  it.each([
    [401, 'UNAUTHENTICATED'],
    [403, 'ACCOUNT_RESTRICTED'],
    [404, 'NOT_FOUND'],
  ] as const)('removes inaccessible content on write rejection (%s)', async (status, code) => {
    vi.spyOn(api, 'createComment').mockRejectedValue(new ApiError(status, code, '不可用'))
    const router = await open('/posts/42')
    await draft().setValue(comment.body)
    await submit()
    await flushPromises()
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.find('#comments').exists()).toBe(false)
    if (status === 404) expect(useSessionStore().user?.id).toBe(1001)
    else expect(useSessionStore().user).toBeNull()
    if (status === 401) expect(router.currentRoute.value.name).toBe('login')
  })

  it('ignores a late submission after navigating to another post', async () => {
    let finish!: (saved: typeof comment) => void
    vi.spyOn(api, 'createComment').mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const router = await open('/posts/42')
    await draft().setValue(comment.body)
    await submit()
    vi.mocked(api.getPost).mockResolvedValueOnce({ ...saved, id: 43 })
    await router.push('/posts/43')
    await flushPromises()
    await draft().setValue('另一篇的评论')
    finish(comment)
    await flushPromises()
    expect(api.listComments).toHaveBeenCalledTimes(2)
    expect(draft().element.value).toBe('另一篇的评论')
    expect(wrapper.find('#comments li').exists()).toBe(false)
  })
})

describe('US-08 删除本人内容', () => {
  const own = {
    id: 21,
    postId: saved.id,
    author: saved.author,
    body: '我的评论',
    createdAt: saved.createdAt,
    canDelete: true,
    canReport: false,
  }
  const other = {
    ...own,
    id: 20,
    author: { ...saved.author, id: 1002 },
    body: '他人评论',
    canDelete: false,
  }
  const first = { items: [own], total: 1, page: 1, size: 20 }
  const deletePost = () =>
    wrapper.findAll('article button').find((button) => button.text() === '删除帖子')!
  const deleteComment = () => wrapper.get('#comment-21 button')

  beforeEach(() => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    vi.spyOn(api, 'deletePost').mockResolvedValue(undefined)
    vi.spyOn(api, 'deleteComment').mockResolvedValue(undefined)
    vi.mocked(api.listComments).mockResolvedValueOnce(first)
  })

  it('requires both author ownership and permission, independently of the comment switch', async () => {
    vi.mocked(api.getPost)
      .mockResolvedValueOnce({
        ...saved,
        commentsEnabled: false,
        permissions: { ...saved.permissions, canDelete: false },
      })
      .mockResolvedValueOnce({ ...saved, id: 43, author: other.author })
    vi.mocked(api.listComments).mockResolvedValueOnce({
      ...first,
      total: 2,
      items: [
        { ...own, canDelete: false },
        { ...other, canDelete: true },
      ],
    })
    const router = await open('/posts/42')
    expect(deletePost()).toBeUndefined()
    expect(deleteComment().text()).toBe('删除评论')
    expect(wrapper.find('textarea').exists()).toBe(false)
    await router.push('/posts/43')
    await flushPromises()
    expect(deletePost()).toBeUndefined()
    expect(wrapper.find('#comments li button').exists()).toBe(false)
  })

  it('cancels without a write, prevents duplicate confirmation, then returns to the source board', async () => {
    let finish!: () => void
    vi.mocked(api.deletePost).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    vi.mocked(window.confirm).mockReturnValueOnce(false).mockReturnValueOnce(false)
    const router = await open('/posts/42?boardId=9&page=3&commentPage=2')
    await deleteComment().trigger('click')
    expect(window.confirm).toHaveBeenLastCalledWith(expect.stringContaining('这条评论'))
    await deletePost().trigger('click')
    expect(window.confirm).toHaveBeenLastCalledWith(expect.stringContaining('所有评论'))
    expect(api.deletePost).not.toHaveBeenCalled()
    expect(api.deleteComment).not.toHaveBeenCalled()
    const button = deletePost()
    await button.trigger('click')
    expect(button.attributes('disabled')).toBeDefined()
    await button.trigger('click')
    expect(api.deletePost).toHaveBeenCalledExactlyOnceWith(42)
    expect(router.currentRoute.value.name).toBe('post-detail')
    finish()
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/?boardId=9&page=3')
    expect(wrapper.find('article').exists()).toBe(false)
  })

  it('refills the current page, keeps the draft, and uses the server count after a concurrent reply', async () => {
    vi.mocked(api.listComments).mockResolvedValueOnce({ ...first, items: [other] })
    await open('/posts/42')
    await wrapper.get('textarea').setValue('还没写完')
    await deleteComment().trigger('click')
    await flushPromises()
    expect(api.deleteComment).toHaveBeenCalledExactlyOnceWith(21)
    expect(api.listComments).toHaveBeenCalledTimes(2)
    expect(wrapper.get('#comments li p').text()).toBe('他人评论')
    expect(wrapper.get('article .comments').text()).toContain('1 条评论')
    expect(wrapper.get<HTMLTextAreaElement>('textarea').element.value).toBe('还没写完')
    expect(wrapper.get('#comments').text()).toContain('评论已删除')
  })

  it('returns from an emptied last page without losing the board page or reloading the article', async () => {
    vi.mocked(api.listComments)
      .mockReset()
      .mockResolvedValueOnce({ ...first, total: 2, page: 2, size: 1 })
      .mockResolvedValueOnce({ items: [], total: 1, page: 2, size: 1 })
      .mockResolvedValueOnce({ ...first, size: 1, items: [other] })
    const router = await open('/posts/42?boardId=9&page=3&commentPage=2')
    await deleteComment().trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=9&page=3')
    expect(api.listComments).toHaveBeenLastCalledWith(42, 1)
    expect(api.getPost).toHaveBeenCalledTimes(1)
    expect(wrapper.get('#comments li').text()).toContain('他人评论')
    expect(wrapper.get('article .comments').text()).toContain('1 条评论')
  })

  it('replaces the publication notice when deleting the new reply and clears it on further input', async () => {
    vi.spyOn(api, 'createComment').mockResolvedValueOnce(own)
    vi.mocked(api.listComments)
      .mockReset()
      .mockResolvedValueOnce({ ...first, items: [], total: 0 })
      .mockResolvedValueOnce(first)
      .mockResolvedValueOnce({ ...first, items: [], total: 0 })
    await open('/posts/42')
    await wrapper.get('textarea').setValue(own.body)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('评论已发表')
    await deleteComment().trigger('click')
    await flushPromises()
    expect(wrapper.text()).not.toContain('评论已发表')
    expect(wrapper.text()).toContain('评论已删除')
    await wrapper.get('textarea').setValue('接着讨论')
    expect(wrapper.text()).not.toContain('评论已删除')
  })

  it('distinguishes a missing comment from a missing post and retries only the failed read', async () => {
    const missing = new ApiError(404, 'NOT_FOUND', '内容不存在')
    vi.mocked(api.deleteComment).mockRejectedValueOnce(missing)
    vi.mocked(api.listComments).mockRejectedValueOnce(new Error('offline'))
    vi.mocked(api.deletePost).mockRejectedValueOnce(missing)
    await open('/posts/42')
    await deleteComment().trigger('click')
    await flushPromises()
    expect(wrapper.get('article .comments').text()).toContain('0 条评论')
    expect(wrapper.find('#comments li').exists()).toBe(false)
    await wrapper.get('#comments [role=alert] button').trigger('click')
    await flushPromises()
    expect(api.deleteComment).toHaveBeenCalledTimes(1)
    expect(wrapper.get('#comments').text()).toContain('暂无评论')
    await deletePost().trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('帖子不存在或已不可见')
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.find('#comments').exists()).toBe(false)
  })

  it('keeps the content and never reports success for a rejected or uncertain deletion', async () => {
    vi.mocked(api.deleteComment).mockRejectedValueOnce(new ApiError(403, 'FORBIDDEN', '无权操作'))
    vi.mocked(api.deletePost).mockRejectedValueOnce(new Error('offline'))
    await open('/posts/42')
    await deleteComment().trigger('click')
    await deletePost().trigger('click')
    await flushPromises()
    expect(wrapper.get('article [role=alert]').text()).toContain('无法确认删除结果')
    expect(wrapper.get('#comments [role=alert]').text()).toBe('无权操作')
    expect(wrapper.get('#comments li p').text()).toBe(own.body)
    expect(wrapper.text()).not.toContain('已删除')
    expect(api.listComments).toHaveBeenCalledTimes(1)
    expect(useSessionStore().user?.id).toBe(1001)
  })

  it.each([
    new ApiError(401, 'UNAUTHENTICATED', '请登录'),
    new ApiError(403, 'ACCOUNT_RESTRICTED', '账号不可用'),
  ])('clears the post and comments on $code', async (cause) => {
    vi.mocked(api.deleteComment).mockRejectedValueOnce(cause)
    const router = await open('/posts/42')
    await deleteComment().trigger('click')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(wrapper.find('article').exists()).toBe(false)
    expect(wrapper.find('#comments').exists()).toBe(false)
    if (cause.status === 401) expect(router.currentRoute.value.name).toBe('login')
    else expect(wrapper.text()).toContain(cause.message)
  })

  it('does not redirect another post when an old deletion finishes', async () => {
    let finish!: () => void
    vi.mocked(api.deletePost).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const router = await open('/posts/42')
    await deletePost().trigger('click')
    vi.mocked(api.getPost).mockResolvedValueOnce({ ...saved, id: 43, title: '另一篇帖子' })
    await router.push('/posts/43')
    await flushPromises()
    finish()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/posts/43')
    expect(wrapper.get('article h2').text()).toBe('另一篇帖子')
  })
})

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

describe('US-07 编辑本人帖子', () => {
  it('prefills from the post, submits once and reloads the moved post without the old board page', async () => {
    const router = await open('/posts/42?boardId=7&page=3&commentPage=2')
    await wrapper.get('article .edit').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/posts/42/edit')
    expect(wrapper.find('#comments').exists()).toBe(false)
    expect(wrapper.get<HTMLSelectElement>('#post-board').element.value).toBe('9')
    expect(wrapper.get<HTMLSelectElement>('#post-campus').element.value).toBe(saved.campus)
    expect(wrapper.get<HTMLInputElement>('#post-title').element.value).toBe(saved.title)
    expect(wrapper.get<HTMLTextAreaElement>('#post-body').element.value).toBe(saved.body)
    const changed = { ...saved, title: '新标题', body: '  正文\n😀  ', boardId: 7 }
    let finish!: (post: Post) => void
    vi.mocked(api.updatePost).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    await wrapper.get('#post-board').setValue('7')
    await wrapper.get('#post-title').setValue(' 新标题　')
    await wrapper.get('#post-body').setValue(changed.body)
    await wrapper.get('form').trigger('submit')
    await wrapper.get('form').trigger('submit')
    expect(wrapper.get('form button').attributes('disabled')).toBeDefined()
    expect(api.createPost).not.toHaveBeenCalled()
    expect(api.updatePost).toHaveBeenCalledTimes(1)
    expect(api.updatePost).toHaveBeenCalledWith(42, {
      title: changed.title,
      body: changed.body,
      boardId: 7,
      campus: saved.campus,
    })
    vi.mocked(api.getPost).mockResolvedValueOnce(changed)
    finish(changed)
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=7&commentPage=2')
    expect(wrapper.get('article h2').text()).toBe('新标题')
    expect(wrapper.get('article p').element.textContent).toBe(changed.body)
    expect(wrapper.get('header a').attributes('href')).toBe('/?boardId=7')
  })

  it('keeps pagination on the same board and validates text before saving', async () => {
    const router = await open('/posts/42/edit?boardId=9&page=4&commentPage=2')
    expect(api.listComments).not.toHaveBeenCalled()
    await wrapper.get('textarea').setValue('　')
    await wrapper.get('form').trigger('submit')
    expect(wrapper.get('[role=alert]').text()).toContain('正文不能为空')
    expect(api.updatePost).not.toHaveBeenCalled()
    await wrapper.get('textarea').setValue(saved.body)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=9&page=4&commentPage=2')
  })

  it.each([
    { ...saved, permissions: { ...saved.permissions, canEdit: false } },
    { ...saved, author: { ...saved.author, id: 1002 } },
  ])('checks permission and ownership on both the detail and direct edit routes', async (post) => {
    vi.mocked(api.getPost).mockResolvedValue(post)
    const router = await open('/posts/42')
    expect(wrapper.find('.edit').exists()).toBe(false)
    await router.push('/posts/42/edit')
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('只能编辑本人')
    expect(wrapper.find('form').exists()).toBe(false)
    expect(wrapper.find('#comments').exists()).toBe(false)
    expect(api.updatePost).not.toHaveBeenCalled()
  })

  it.each([
    [new ApiError(403, 'FORBIDDEN', '无权限'), '无权限'],
    [new ApiError(404, 'NOT_FOUND', '不可见'), '原帖不可见或板块已停用'],
    [new Error('offline'), '无法确认保存结果'],
  ] as const)(
    'keeps changes after a failed edit and allows cancellation (%s)',
    async (cause, message) => {
      vi.mocked(api.updatePost).mockRejectedValueOnce(cause)
      const router = await open('/posts/42/edit?boardId=9&page=2')
      await wrapper.get('textarea').setValue('未保存草稿')
      await wrapper.get('form').trigger('submit')
      await flushPromises()
      expect(wrapper.get('[role=alert]').text()).toContain(message)
      expect(wrapper.get<HTMLTextAreaElement>('textarea').element.value).toBe('未保存草稿')
      expect(wrapper.get('[role=alert] a').attributes('href')).toBe('/posts/42')
      await wrapper.get('footer a').trigger('click')
      await flushPromises()
      expect(router.currentRoute.value.fullPath).toBe('/posts/42?boardId=9&page=2')
      expect(wrapper.get('article p').element.textContent).toBe(saved.body)
      expect(api.updatePost).toHaveBeenCalledTimes(1)
    },
  )

  it('leaves the edit page when the session expires during save', async () => {
    vi.mocked(api.updatePost).mockRejectedValueOnce(new ApiError(401, 'UNAUTHENTICATED', '请登录'))
    const router = await open('/posts/42/edit')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('ignores an old save after switching to another post', async () => {
    let finish!: (post: Post) => void
    vi.mocked(api.updatePost).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const router = await open('/posts/42/edit')
    await wrapper.get('form').trigger('submit')
    vi.mocked(api.getPost).mockResolvedValueOnce({ ...saved, id: 43, title: '另一篇' })
    await router.push('/posts/43/edit')
    await flushPromises()
    finish(saved)
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/posts/43/edit')
    expect(wrapper.get<HTMLInputElement>('#post-title').element.value).toBe('另一篇')
  })
})
