import { expect, test, type WebSocketRoute } from '@playwright/test'

test.use({ viewport: { width: 1280, height: 1000 } })

// HTTP/WebSocket substitutes isolate viewport behavior from shared fixture data.
test('翻历史保持锚点，上翻收消息不跳底或误标已读，主动返回最新才标读', async ({ page }, info) => {
  const membership = { active: false, expiresAt: null, goldName: false, decorationCode: null }
  const user = { id: 1001, displayName: '历史阅读测试账号', status: 'ACTIVE' }
  const profile = { ...user, avatarUrl: null, campus: null, membership }
  const peer = { ...profile, id: 1002, displayName: '对话同学' }
  const message = (sequence: number) => ({
    id: sequence,
    sequence,
    conversationId: 1,
    senderId: 1002,
    clientRequestId: 'fixture-' + sequence,
    body: '历史消息 ' + sequence + '：保留当前阅读位置。',
    createdAt: '2026-12-29T00:00:00Z',
  })
  let last = 100
  let read = 0
  const reads: number[] = []
  let socket: WebSocketRoute | undefined
  const conversation = () => ({
    id: 1,
    peer,
    lastMessage: message(last),
    lastSequence: last,
    readUpToSequence: read,
    unreadCount: last - read,
    canSend: true,
    blockedByMe: false,
    createdAt: '2026-12-29T00:00:00Z',
  })
  await page.routeWebSocket('**/chat/events**', (route) => {
    socket = route
  })
  await page.route('**/api/v1/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname.replace('/api/v1', '')
    let body: unknown
    if (path === '/auth/me') body = user
    else if (path === '/users/me/profile') body = profile
    else if (path === '/auth/permissions') body = { administrator: false, moderatedBoardIds: [] }
    else if (path === '/auth/csrf') body = { headerName: 'X-CSRF-TOKEN', token: 'ui-fixture' }
    else if (path === '/notifications/unread-count') body = { unreadCount: 0 }
    else if (path === '/chat/socket-tickets')
      body = {
        ticket: 'fixture',
        expiresAt: '2099-01-01T00:00:00Z',
        webSocketPath: '/api/v1/chat/events',
      }
    else if (path === '/chat/conversations')
      body = { items: [conversation()], page: 1, size: 100, total: 1 }
    else if (path === '/chat/conversations/1') body = conversation()
    else if (path === '/chat/conversations/1/read') {
      const position = route.request().postDataJSON().readUpToSequence
      reads.push(position)
      read = Math.max(read, position)
      body = conversation()
    } else if (path === '/chat/conversations/1/messages') {
      const before = Number(url.searchParams.get('beforeSequence'))
      const after = url.searchParams.get('afterSequence')
      const first = before ? 1 : after !== null ? Number(after) + 1 : Math.max(1, last - 49)
      const through = before ? before - 1 : last
      const items = Array.from({ length: Math.max(0, through - first + 1) }, (_, i) =>
        message(first + i),
      )
      body = {
        items,
        highWatermark: last,
        hasMore: false,
        nextBeforeSequence: first > 1 ? first : null,
        nextAfterSequence: null,
      }
    } else throw new Error('Unexpected reading fixture request: ' + path)
    await route.fulfill({ json: body })
  })
  await page.goto('/chat/1')
  await expect(page.getByRole('status').filter({ hasText: '已连接' })).toBeVisible()
  const log = page.getByRole('log')
  await expect(log.locator('[data-message-id="100"]')).toBeVisible()
  await expect.poll(() => reads.includes(100)).toBe(true)
  await log.evaluate((element) => {
    element.scrollTop = 0
    element.dispatchEvent(new Event('scroll'))
  })
  const offset = await log
    .locator('[data-message-id="51"]')
    .evaluate((row) => row.getBoundingClientRect().top)
  await page.getByRole('button', { name: '加载更早消息' }).click()
  await expect(log.locator('[data-message-id="1"]')).toBeAttached()
  await expect
    .poll(async () =>
      Math.abs(
        (await log
          .locator('[data-message-id="51"]')
          .evaluate((row) => row.getBoundingClientRect().top)) - offset,
      ),
    )
    .toBeLessThan(2)
  const position = await log.evaluate((element) => element.scrollTop)
  last = 101
  socket!.send(
    JSON.stringify({
      type: 'message.created',
      eventId: 'event-101',
      occurredAt: '2026-12-29T00:00:00Z',
      payload: message(101),
    }),
  )
  await expect(page.getByRole('button', { name: '有新消息，回到最新' })).toBeVisible()
  expect(Math.abs((await log.evaluate((element) => element.scrollTop)) - position)).toBeLessThan(2)
  expect(reads.includes(101)).toBe(false)
  await page.screenshot({ path: info.outputPath('chat-reading-history.png'), fullPage: true })
  await page.getByRole('button', { name: '有新消息，回到最新' }).click()
  await expect(log.locator('[data-message-id="101"]')).toBeVisible()
  await expect.poll(() => reads.includes(101)).toBe(true)
  await page.screenshot({ path: info.outputPath('chat-reading-latest.png'), fullPage: true })
})
