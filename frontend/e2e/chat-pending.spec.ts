import { expect, test } from '@playwright/test'

for (const committed of [false, true]) {
  test(
    committed
      ? '确认丢失后跨页返回，由历史确认保存，不再重发'
      : '失败消息跨页返回后使用原键原文重试，仅保存一次',
    async ({ page }, info) => {
      const membership = { active: false, expiresAt: null, goldName: false, decorationCode: null }
      const user = { id: 1001, displayName: '重试测试账号', status: 'ACTIVE' }
      const profile = { ...user, avatarUrl: null, campus: null, membership }
      const peer = { ...profile, id: 1002, displayName: '对话同学' }
      const requests: { clientRequestId: string; body: string }[] = []
      let saved:
        | {
            id: number
            sequence: number
            conversationId: number
            senderId: number
            clientRequestId: string
            body: string
            createdAt: string
          }
        | undefined
      const conversation = () => ({
        id: 1,
        peer,
        lastMessage: saved ?? null,
        lastSequence: saved ? 1 : 0,
        readUpToSequence: 0,
        unreadCount: 0,
        canSend: true,
        blockedByMe: false,
        createdAt: '2026-12-29T00:00:00Z',
      })
      await page.route('**/api/v1/**', async (route) => {
        const path = new URL(route.request().url()).pathname.replace('/api/v1', '')
        let body: unknown
        if (path === '/auth/me') body = user
        else if (path === '/users/me/profile') body = profile
        else if (path === '/auth/permissions')
          body = { administrator: false, moderatedBoardIds: [] }
        else if (path === '/auth/csrf') body = { headerName: 'X-CSRF-TOKEN', token: 'ui-fixture' }
        else if (path === '/notifications/unread-count') body = { unreadCount: 0 }
        else if (path === '/notifications') body = { items: [], page: 1, size: 20, total: 0 }
        else if (path === '/chat/socket-tickets') {
          await route.fulfill({
            status: 503,
            json: { code: 'UNAVAILABLE', message: 'UI fixture: no socket server' },
          })
          return
        } else if (path === '/chat/conversations')
          body = { items: [conversation()], page: 1, size: 100, total: 1 }
        else if (path === '/chat/conversations/1' || path === '/chat/conversations/1/read')
          body = conversation()
        else if (path === '/chat/conversations/1/messages') {
          if (route.request().method() === 'POST') {
            const input = route.request().postDataJSON()
            requests.push(input)
            if (requests.length === 1 && !committed) {
              await route.abort('failed')
              return
            }
            saved ??= {
              ...input,
              id: 1,
              sequence: 1,
              conversationId: 1,
              senderId: 1001,
              createdAt: '2026-12-29T00:00:00Z',
            }
            if (requests.length === 1 && committed) {
              await route.abort('failed')
              return
            }
            body = saved
          } else
            body = {
              items: saved ? [saved] : [],
              highWatermark: saved ? 1 : 0,
              hasMore: false,
              nextBeforeSequence: null,
              nextAfterSequence: null,
            }
        } else throw new Error('Unexpected pending fixture request: ' + path)
        await route.fulfill({ json: body })
      })
      await page.goto('/chat/1')
      const text = '跨页面重试 😀\n保留原文'
      await page.getByLabel('消息内容').fill(text)
      await page.getByRole('button', { name: '发送消息', exact: true }).click()
      await expect(page.getByRole('button', { name: '发送失败，点击重试' })).toBeVisible()
      await page.getByRole('link', { name: '系统消息', exact: true }).click()
      await expect(page.getByRole('heading', { name: '系统消息' })).toBeVisible()
      await page.getByRole('link', { name: '聊天', exact: true }).click()
      await page.locator('[data-conversation-id="1"]').click()
      if (!committed) {
        await expect(page.getByRole('button', { name: '发送失败，点击重试' })).toBeVisible()
        expect(requests).toHaveLength(1)
        await page.screenshot({ path: info.outputPath('chat-pending-return.png'), fullPage: true })
        await page.getByRole('button', { name: '发送失败，点击重试' }).click()
        await expect.poll(() => requests.length).toBe(2)
        expect(requests[1]).toEqual(requests[0])
      }
      await expect(page.getByRole('button', { name: '发送失败，点击重试' })).toHaveCount(0)
      await expect(page.getByRole('log').locator('[data-message-id="1"]')).toHaveCount(1)
      expect(requests).toHaveLength(committed ? 1 : 2)
      expect(requests[0]!.body).toBe(text)
      await page.screenshot({
        path: info.outputPath(committed ? 'chat-pending-history.png' : 'chat-pending-saved.png'),
        fullPage: true,
      })
    },
  )
}
