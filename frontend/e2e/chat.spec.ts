import { expect, test, type Page } from '@playwright/test'
test.setTimeout(90_000)

async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(/\/$/)
}
async function write(page: Page, method: string, path: string, data?: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  return page.request.fetch('/api/v1' + path, {
    method,
    data,
    headers: { [csrf.headerName]: csrf.token },
  })
}

test('作者入口、实时显示、刷新、双向拉黑与解除', async ({ browser }, info) => {
  const contextA = await browser.newContext()
  const contextB = await browser.newContext()
  const a = await contextA.newPage()
  const b = await contextB.newPage()
  try {
    await login(a, 1001)
    await login(b, 1002)
    // Reset only the disposable development pair's block relations.
    await write(a, 'DELETE', '/chat/blocks/1002')
    await write(b, 'DELETE', '/chat/blocks/1001')
    await a.goto('/users/1002')
    await a.getByRole('button', { name: '私聊', exact: true }).click()
    await expect(a).toHaveURL(/\/chat\/\d+$/)
    const path = new URL(a.url()).pathname
    await b.goto(path)
    await expect(b.getByRole('status').filter({ hasText: '已连接' })).toBeVisible()
    const body = '浏览器验收 ' + crypto.randomUUID() + ' <img src=x onerror=alert(1)> 😀'
    await a.getByLabel('消息内容').fill(body)
    await a.getByRole('button', { name: '发送消息' }).click()
    await expect(b.getByRole('log').getByText(body, { exact: true })).toBeVisible()
    await expect(b.getByRole('log').locator('img')).toHaveCount(0)
    await expect(a.getByRole('log').getByText(body, { exact: true })).toHaveCount(1)
    await b.reload()
    await expect(b.getByRole('log').getByText(body, { exact: true })).toBeVisible()
    b.once('dialog', (dialog) => dialog.accept())
    await b.getByRole('button', { name: '拉黑', exact: true }).click()
    await expect(a.getByLabel('消息内容')).toBeDisabled()
    await expect(b.getByLabel('消息内容')).toBeDisabled()
    await expect(b.getByRole('log').getByText(body, { exact: true })).toBeVisible()
    await b.getByRole('button', { name: '解除拉黑', exact: true }).click()
    await expect(a.getByLabel('消息内容')).toBeEnabled()
    await a.screenshot({ path: info.outputPath('chat-desktop.png'), fullPage: true })
    await b.setViewportSize({ width: 390, height: 844 })
    await expect(b.getByLabel('消息内容')).toBeVisible()
    expect(await b.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await b.screenshot({ path: info.outputPath('chat-mobile.png'), fullPage: true })
  } finally {
    await contextA.close()
    await contextB.close()
  }
})

test('HTTP确认丢失后保留原键重试、第三人拒绝、后台未读和多标签同步', async ({ browser }) => {
  const ca = await browser.newContext()
  const cb = await browser.newContext()
  const cc = await browser.newContext()
  const a = await ca.newPage()
  const b = await cb.newPage()
  const other = await cb.newPage()
  const outsider = await cc.newPage()
  try {
    await login(a, 1001)
    // Use a separate conversation from the block/unblock scenario.
    await login(b, 1004)
    await login(outsider, 1003)
    await write(a, 'DELETE', '/chat/blocks/1004')
    await write(b, 'DELETE', '/chat/blocks/1001')
    const conversation = await (
      await write(a, 'POST', '/chat/conversations', { targetUserId: 1004 })
    ).json()
    const path = `/chat/${conversation.id}`
    await a.goto(path)
    await b.goto('/chat')
    await other.goto('/chat')
    let dropped = false
    let requestId = ''
    await a.route(`**/chat/conversations/${conversation.id}/messages`, async (route) => {
      if (route.request().method() === 'POST' && !dropped) {
        dropped = true
        requestId = route.request().postDataJSON().clientRequestId
        await route.fetch()
        await route.abort('failed')
      } else await route.continue()
    })
    const body = '丢失确认验收 ' + crypto.randomUUID()
    await a.getByLabel('消息内容').fill(body)
    await a.getByRole('button', { name: '发送消息' }).click()
    await expect(b.locator(`[data-conversation-id="${conversation.id}"] .unread`)).toBeVisible()
    await expect(other.locator(`[data-conversation-id="${conversation.id}"] .unread`)).toBeVisible()
    await expect(a.getByRole('log').getByText(body, { exact: true })).toHaveCount(1)
    // A committed message may arrive via WebSocket despite the lost HTTP response.
    // If the push arrives first, the UI already reconciles it without a duplicate retry.
    const retry = a.getByRole('button', { name: '发送失败，点击重试' })
    if (await retry.isVisible()) await retry.click()
    const repeated = await write(a, 'POST', `/chat/conversations/${conversation.id}/messages`, {
      clientRequestId: requestId,
      body,
    })
    expect(repeated.ok()).toBe(true)
    await expect(a.locator(`[data-request-id="${requestId}"]`)).toHaveCount(1)
    await b.goto(path)
    await expect(b.getByRole('log').getByText(body, { exact: true })).toBeVisible()
    await expect(other.locator(`[data-conversation-id="${conversation.id}"] .unread`)).toHaveCount(
      0,
    )
    expect(
      (
        await outsider.request.get('/api/v1' + path.replace('/chat/', '/chat/conversations/'))
      ).status(),
    ).toBe(404)
    await a.unrouteAll()
    const reconnect = '重连补齐 ' + crypto.randomUUID()
    // Only the receiver needs an open page while the sender prepares the backlog.
    await Promise.all([b.close(), other.close()])
    const csrf = await (await cb.request.get('/api/v1/auth/csrf')).json()
    await ca.setOffline(true)
    for (let i = 0; i < 105; i++) {
      const response = await cb.request.post(
        `/api/v1/chat/conversations/${conversation.id}/messages`,
        {
          headers: { [csrf.headerName]: csrf.token },
          data: { clientRequestId: crypto.randomUUID(), body: `${reconnect} ${i}` },
        },
      )
      expect(response.ok()).toBe(true)
    }
    await ca.setOffline(false)
    await expect(a.getByRole('log').getByText(`${reconnect} 0`, { exact: true })).toBeAttached({
      timeout: 45000,
    })
    await expect(a.getByRole('log').getByText(`${reconnect} 104`, { exact: true })).toBeVisible()
    await expect(a.getByRole('log').getByText(`${reconnect} 0`, { exact: true })).toHaveCount(1)
  } finally {
    await ca.close()
    await cb.close()
    await cc.close()
  }
})
