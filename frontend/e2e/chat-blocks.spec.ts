import { expect, test } from '@playwright/test'

// Browser UI regression with explicit API substitutes; no shared demo accounts are mutated.
test('拉黑管理分页、加载重试、解除后保留对方拉黑限制与手机布局', async ({ page }, info) => {
  const membership = { active: false, expiresAt: null, goldName: false, decorationCode: null }
  const user = { id: 1001, displayName: '拉黑管理测试账号', status: 'ACTIVE' }
  const profile = { ...user, avatarUrl: null, campus: null, membership }
  const peer = { ...profile, id: 1002, displayName: '已拉黑的同学' }
  let removed = false
  let fail = true
  const deleted: string[] = []
  const conversation = {
    id: 1,
    peer,
    lastMessage: null,
    lastSequence: 0,
    readUpToSequence: 0,
    unreadCount: 0,
    blockedByMe: false,
    canSend: false,
    createdAt: '2026-12-29T00:00:00Z',
  }
  await page.route('**/api/v1/**', async (route) => {
    const url = new URL(route.request().url())
    const path = url.pathname.replace('/api/v1', '')
    let body: unknown
    if (path === '/auth/me') body = user
    else if (path === '/users/me/profile') body = profile
    else if (path === '/auth/permissions') body = { administrator: false, moderatedBoardIds: [] }
    else if (path === '/auth/csrf') body = { headerName: 'X-CSRF-TOKEN', token: 'ui-fixture' }
    else if (path === '/notifications/unread-count') body = { unreadCount: 0 }
    else if (path === '/chat/socket-tickets') {
      await route.fulfill({
        status: 503,
        json: { code: 'UNAVAILABLE', message: 'UI fixture: no socket server' },
      })
      return
    } else if (path === '/chat/conversations')
      body = { items: [conversation], page: 1, size: 100, total: 1 }
    else if (path === '/chat/conversations/1') body = conversation
    else if (path === '/chat/conversations/1/messages')
      body = {
        items: [],
        highWatermark: 0,
        hasMore: false,
        nextBeforeSequence: null,
        nextAfterSequence: null,
      }
    else if (path === '/chat/blocks/1002' && route.request().method() === 'DELETE') {
      removed = true
      deleted.push(path)
      await route.fulfill({ status: 204 })
      return
    } else if (path === '/chat/blocks') {
      if (fail) {
        fail = false
        await route.fulfill({ status: 503, json: { code: 'UNAVAILABLE', message: '测试加载失败' } })
        return
      }
      const current = Number(url.searchParams.get('page'))
      body = {
        items: removed
          ? []
          : [
              {
                user: current === 1 ? { ...peer, id: 1003, displayName: '第一页同学' } : peer,
                createdAt: '2026-12-29T00:00:00Z',
              },
            ],
        page: current,
        size: 100,
        total: removed ? 0 : 101,
      }
    } else throw new Error('Unexpected UI fixture request: ' + path)
    await route.fulfill({ json: body })
  })
  await page.goto('/chat')
  await page.getByRole('link', { name: '拉黑管理' }).click()
  await expect(page).toHaveURL(/\/chat\/blocks$/)
  await expect(page.getByRole('alert')).toContainText('测试加载失败')
  await page.getByRole('button', { name: '重新加载' }).click()
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.getByText('第 2 / 2 页')).toBeVisible()
  await page.screenshot({ path: info.outputPath('chat-blocks-desktop.png'), fullPage: true })
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: '解除拉黑', exact: true }).click()
  await expect(page.getByText('你还没有拉黑任何账号。')).toBeVisible()
  expect(deleted).toEqual(['/chat/blocks/1002'])
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(page.getByRole('heading', { name: '拉黑管理' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('chat-blocks-mobile.png'), fullPage: true })
  await page.getByRole('link', { name: '返回私聊' }).click()
  await page.locator('[data-conversation-id="1"]').click()
  await expect(page.getByLabel('消息内容')).toBeDisabled()
})
