import { expect, test as base, type APIRequestContext } from '@playwright/test'
import type { Board, CommentPage, Post, PostInput } from '../src/api/client'

type PostOptions = Partial<Omit<PostInput, 'boardId'>> & { authorId?: number; board?: string }
export type ForumData = {
  createPost(options?: PostOptions): Promise<Post>
  createComment(post: Post, body: string, authorId?: number): Promise<CommentPage['items'][number]>
  trackPost(post: Post): void
}

export async function csrfHeaders(request: APIRequestContext) {
  const response = await request.get('/api/v1/auth/csrf')
  await expect(response).toBeOK()
  const { headerName, token } = await response.json()
  return { [headerName]: token }
}

export const test = base.extend<{ forum: ForumData }>({
  forum: async ({ playwright, baseURL }, use) => {
    // Each test (including a retry) owns its API sessions, independent of UI login/logout.
    const sessions = new Map<number, APIRequestContext>()
    const posts: Post[] = []
    let boards: Board[] | undefined

    async function asUser(userId: number) {
      const existing = sessions.get(userId)
      if (existing) return existing
      const request = await playwright.request.newContext({ baseURL })
      sessions.set(userId, request)
      const login = await request.post('/api/v1/dev/session', {
        headers: await csrfHeaders(request),
        data: { userId },
      })
      await expect(login).toBeOK()
      return request
    }

    async function createPost({
      authorId = 1003,
      board = 'team-up',
      title = '测试帖子',
      body = '欢迎参与讨论。',
      campus = 'JIADING',
    }: PostOptions = {}) {
      const request = await asUser(authorId)
      if (!boards) {
        const response = await request.get('/api/v1/boards')
        await expect(response).toBeOK()
        boards = (await response.json()).items as Board[]
      }
      const target = boards.find((item) => item.code === board)
      if (!target) throw new Error('未找到测试板块 ' + board)
      const response = await request.post('/api/v1/posts', {
        headers: await csrfHeaders(request),
        data: { boardId: target.id, title: title + ' ' + crypto.randomUUID(), body, campus },
      })
      expect(response.status()).toBe(201)
      const post: Post = await response.json()
      posts.push(post)
      return post
    }

    async function createComment(post: Post, body: string, authorId = post.author.id) {
      const request = await asUser(authorId)
      const response = await request.post(`/api/v1/posts/${post.id}/comments`, {
        headers: await csrfHeaders(request),
        data: { body },
      })
      expect(response.status()).toBe(201)
      return response.json()
    }

    try {
      await use({ createPost, createComment, trackPost: (post) => posts.push(post) })
    } finally {
      try {
        // Author deletion is idempotent and hides the whole discussion, including UI replies.
        for (const post of posts) {
          const request = await asUser(post.author.id)
          const response = await request.delete(`/api/v1/posts/${post.id}`, {
            headers: await csrfHeaders(request),
          })
          expect.soft(response.status(), `清理测试帖 ${post.id}`).toBe(204)
        }
      } finally {
        await Promise.all([...sessions.values()].map((request) => request.dispose()))
      }
    }
  },
})
