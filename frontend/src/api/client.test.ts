import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError } from './client'

afterEach(() => vi.unstubAllGlobals())

describe('API client', () => {
  it('lists platform decorations and updates decoration selection with CSRF', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        Response.json({
          items: [
            {
              code: 'tongji-gold',
              name: '同济金辉',
              previewPath: '/decorations/tongji-gold.svg',
              vipOnly: true,
            },
          ],
        }),
      )
      .mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'decor-token' }))
      .mockResolvedValueOnce(
        Response.json({
          active: true,
          expiresAt: '2028-05-31T12:00:00.000Z',
          goldName: true,
          decorationCode: 'tongji-gold',
        }),
      )
    vi.stubGlobal('fetch', fetch)
    await expect(api.listDecorations()).resolves.toMatchObject({
      items: [{ code: 'tongji-gold', vipOnly: true }],
    })
    await expect(api.setMyDecoration({ decorationCode: 'tongji-gold' })).resolves.toMatchObject({
      goldName: true,
      decorationCode: 'tongji-gold',
    })
    const sameOrigin = { credentials: 'same-origin' }
    expect(fetch.mock.calls).toEqual([
      ['/api/v1/membership/decorations', sameOrigin],
      ['/api/v1/auth/csrf', sameOrigin],
      [
        '/api/v1/membership/me/decoration',
        {
          ...sameOrigin,
          method: 'PUT',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': 'decor-token' },
          body: JSON.stringify({ decorationCode: 'tongji-gold' }),
        },
      ],
    ])
  })

  it('loads the VIP catalog and creates an order with only the selection and a request key', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ items: [] }))
      .mockResolvedValueOnce(Response.json({ items: [] }))
      .mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', token: 'order-token' }))
      .mockResolvedValueOnce(Response.json({ paymentStatus: 'PENDING' }, { status: 201 }))
    vi.stubGlobal('fetch', fetch)
    const input = {
      planId: 1,
      channel: 'WECHAT_PAY',
      clientRequestId: '4435adb7-d455-45b5-ad13-e2069c647271',
    } as const
    await api.listPlans()
    await api.listPaymentOptions()
    await expect(api.createOrder(input)).resolves.toEqual({ paymentStatus: 'PENDING' })
    const sameOrigin = { credentials: 'same-origin' }
    expect(fetch.mock.calls).toEqual([
      ['/api/v1/membership/plans', sameOrigin],
      ['/api/v1/membership/payment-options', sameOrigin],
      ['/api/v1/auth/csrf', sameOrigin],
      [
        '/api/v1/membership/orders',
        {
          ...sameOrigin,
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': 'order-token' },
          body: JSON.stringify(input),
        },
      ],
    ])
  })

  it('updates an existing post via PUT with the current CSRF header and complete input', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ headerName: 'X-EDIT-CSRF', token: 'edit-token' }))
      .mockResolvedValueOnce(Response.json({ id: 42, title: '更新' }))
    vi.stubGlobal('fetch', fetch)
    const input = { title: '更新', body: '  新正文  ', boardId: 9, campus: 'HUBEI' } as const
    await expect(api.updatePost(42, input)).resolves.toMatchObject({ id: 42, title: '更新' })
    expect(fetch).toHaveBeenNthCalledWith(1, '/api/v1/auth/csrf', { credentials: 'same-origin' })
    expect(fetch).toHaveBeenNthCalledWith(2, '/api/v1/posts/42', {
      method: 'PUT',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-EDIT-CSRF': 'edit-token' },
      body: JSON.stringify(input),
    })
  })

  it('publishes the four post fields with session CSRF and reads the resulting post', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ headerName: 'X-POST-CSRF', token: 'test-token' }))
      .mockResolvedValueOnce(Response.json({ id: 42 }, { status: 201 }))
      .mockResolvedValueOnce(Response.json({ id: 42 }))
    vi.stubGlobal('fetch', fetch)
    const input = { title: '组队', body: '  原文  ', boardId: 7, campus: 'SIPING' } as const
    const saved = await api.createPost(input)
    await api.getPost(saved.id)
    expect(fetch).toHaveBeenNthCalledWith(1, '/api/v1/auth/csrf', { credentials: 'same-origin' })
    expect(fetch).toHaveBeenNthCalledWith(2, '/api/v1/posts', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-POST-CSRF': 'test-token' },
      body: JSON.stringify(input),
    })
    expect(fetch).toHaveBeenNthCalledWith(3, '/api/v1/posts/42', { credentials: 'same-origin' })
  })

  it('encodes post filters and omits absent query parameters', async () => {
    const fetch = vi.fn().mockImplementation(() => Promise.resolve(new Response('{}')))
    vi.stubGlobal('fetch', fetch)
    await api.posts({ boardId: 7, page: 2, campus: undefined, keyword: 'a&b + 50%' })
    expect(fetch).toHaveBeenCalledWith('/api/v1/posts?boardId=7&page=2&keyword=a%26b+%2B+50%25', {
      credentials: 'same-origin',
    })
  })

  it('reads comments with the session and keeps the page size default on the server', async () => {
    const fetch = vi.fn().mockImplementation(() => Promise.resolve(Response.json({})))
    vi.stubGlobal('fetch', fetch)
    await api.listComments(42)
    await api.listComments(42, 3)
    expect(fetch.mock.calls).toEqual([
      ['/api/v1/posts/42/comments?page=1', { credentials: 'same-origin' }],
      ['/api/v1/posts/42/comments?page=3', { credentials: 'same-origin' }],
    ])
  })

  it('posts only the original comment body with the current session CSRF header', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(Response.json({ headerName: 'X-COMMENT-CSRF', token: 'current' }))
      .mockResolvedValueOnce(Response.json({ id: 18, postId: 42 }, { status: 201 }))
    vi.stubGlobal('fetch', fetch)
    const body = '  你好 😀\n  '
    await expect(api.createComment(42, { body })).resolves.toMatchObject({ id: 18, postId: 42 })
    expect(fetch.mock.calls).toEqual([
      ['/api/v1/auth/csrf', { credentials: 'same-origin' }],
      [
        '/api/v1/posts/42/comments',
        {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'Content-Type': 'application/json', 'X-COMMENT-CSRF': 'current' },
          body: JSON.stringify({ body }),
        },
      ],
    ])
  })

  it.each([
    ['deletePost', '/api/v1/posts/42'],
    ['deleteComment', '/api/v1/comments/42'],
  ] as const)(
    'uses session CSRF and no body for %s, accepting an empty 204',
    async (operation, path) => {
      const fetch = vi
        .fn()
        .mockResolvedValueOnce(Response.json({ headerName: 'X-DELETE-CSRF', token: 'current' }))
        .mockResolvedValueOnce(new Response(null, { status: 204 }))
      vi.stubGlobal('fetch', fetch)
      await expect(api[operation](42)).resolves.toBeUndefined()
      expect(fetch.mock.calls).toEqual([
        ['/api/v1/auth/csrf', { credentials: 'same-origin' }],
        [
          path,
          {
            method: 'DELETE',
            credentials: 'same-origin',
            headers: { 'Content-Type': 'application/json', 'X-DELETE-CSRF': 'current' },
            body: undefined,
          },
        ],
      ])
    },
  )

  it('uploads multipart with CSRF and lets the browser set the boundary', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ headerName: 'X-CSRF-TOKEN', token: 'avatar-token' })),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ avatarUrl: '/saved.png' })))
    vi.stubGlobal('fetch', fetch)
    const file = new File(['png'], 'avatar.png', { type: 'image/png' })
    await api.updateMyAvatar(file)
    const [url, request] = fetch.mock.calls[1]!
    expect(url).toBe('/api/v1/users/me/avatar')
    expect(request.method).toBe('PUT')
    expect(request.headers).toEqual({ 'X-CSRF-TOKEN': 'avatar-token' })
    expect(request.body).toBeInstanceOf(FormData)
    expect(request.body.get('file')).toBe(file)
  })
  it('uses PATCH and a fresh CSRF token when saving only the editable profile fields', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ headerName: 'X-CSRF-TOKEN', token: 'profile-token' })),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ id: 1001 })))
    vi.stubGlobal('fetch', fetch)
    await api.updateMyProfile({ displayName: '同济同学', campus: 'JIADING' })
    expect(fetch).toHaveBeenNthCalledWith(
      2,
      '/api/v1/users/me/profile',
      expect.objectContaining({
        method: 'PATCH',
        credentials: 'same-origin',
        headers: expect.objectContaining({ 'X-CSRF-TOKEN': 'profile-token' }),
        body: JSON.stringify({ displayName: '同济同学', campus: 'JIADING' }),
      }),
    )
  })

  it('uses the current session CSRF token for writes', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ headerName: 'X-CSRF-TOKEN', token: 'first' })),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ id: 1001, displayName: '开发用户一', status: 'ACTIVE' })),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ headerName: 'X-CSRF-TOKEN', token: 'rotated' })),
      )
      .mockResolvedValueOnce(new Response(null, { status: 204 }))
    vi.stubGlobal('fetch', fetch)

    await api.devLogin(1001)
    await api.logout()

    expect(fetch).toHaveBeenNthCalledWith(
      2,
      '/api/v1/dev/session',
      expect.objectContaining({
        method: 'POST',
        credentials: 'same-origin',
        headers: expect.objectContaining({ 'X-CSRF-TOKEN': 'first' }),
        body: JSON.stringify({ userId: 1001 }),
      }),
    )
    expect(fetch).toHaveBeenNthCalledWith(
      4,
      '/api/v1/auth/logout',
      expect.objectContaining({
        headers: expect.objectContaining({ 'X-CSRF-TOKEN': 'rotated' }),
      }),
    )
  })

  it('preserves unauthorized errors so pages can return to login', async () => {
    vi.stubGlobal(
      'fetch',
      vi
        .fn()
        .mockResolvedValue(
          new Response(
            JSON.stringify({ code: 'UNAUTHENTICATED', message: '请先登录', status: 401 }),
            { status: 401 },
          ),
        ),
    )
    await expect(api.boards()).rejects.toMatchObject({ status: 401, code: 'UNAUTHENTICATED' })
  })

  it('reports a proxy failure without trying to parse HTML as JSON', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(new Response('<h1>Bad gateway</h1>', { status: 502 })),
    )
    await expect(api.boards()).rejects.toBeInstanceOf(ApiError)
  })
})
