import { expect, test, type Page, type Browser } from '@playwright/test'

async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(/\/$/)
}
async function client(browser: Browser, id: number) {
  const context = await browser.newContext()
  const page = await context.newPage()
  await login(page, id)
  return { context, page }
}
async function write(page: Page, method: 'POST' | 'PUT', path: string, data: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  const response = await page.request.fetch('/api/v1' + path, {
    method,
    data,
    headers: { [csrf.headerName]: csrf.token },
  })
  expect(response.ok(), await response.text()).toBe(true)
  return response.json()
}

test('real administrator creates and disables a board, then verifies the audit trail', async ({
  page,
}, info) => {
  await login(page, 1005)
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '管理后台' }).click()
  await expect(page.getByRole('heading', { name: '管理概览', exact: true })).toBeVisible()
  await page
    .getByRole('navigation', { name: '管理导航' })
    .getByRole('link', { name: '板块管理', exact: true })
    .click()
  await page.getByRole('button', { name: '创建板块', exact: true }).click()
  const code = 'browser-' + Date.now()
  const name = '浏览器验收板块 ' + code
  await page.getByLabel('板块代码').fill(code)
  await page.getByLabel('板块名称').fill(name)
  await page.getByLabel('板块介绍').fill('用于验证板块管理')
  await page.getByLabel('展示顺序').fill('10000')
  await page.getByLabel('操作理由').fill('创建验收板块')
  await page.getByRole('button', { name: '确认保存' }).click()
  const card = page
    .locator('.admin-card')
    .filter({ has: page.getByRole('heading', { name, exact: true }) })
  await expect(card).toBeVisible()
  await card.getByRole('button', { name: '编辑板块' }).click()
  await page.getByLabel('启用板块').uncheck()
  await page.getByLabel('操作理由').fill('验收完成，停用板块 ' + code)
  await page.getByRole('button', { name: '确认保存' }).click()
  await expect(card).toContainText('已停用')
  const boards = await (await page.request.get('/api/v1/boards')).json()
  expect(boards.items.some((b: { code: string }) => b.code === code)).toBe(false)
  await page.getByRole('link', { name: '平台操作审计', exact: true }).click()
  await expect(
    page.locator('.admin-card').filter({ hasText: '验收完成，停用板块 ' + code }),
  ).toBeVisible()
  await expect(page.locator('.el-message')).toHaveCount(0)
  await page.evaluate(() => window.scrollTo(0, 0))
  await page.screenshot({ path: info.outputPath('admin-audit-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await expect(page.locator('.el-message')).toHaveCount(0)
  await page.evaluate(() => window.scrollTo(0, 0))
  await page.screenshot({ path: info.outputPath('admin-audit-mobile.png'), fullPage: true })
})

test('private report assignment, all selected evidence, restriction and recovery use real backend roles', async ({
  browser,
}, info) => {
  const admin = await client(browser, 1005)
  const sender = await client(browser, 1006)
  const reporter = await client(browser, 1004)
  try {
    const conversation = await write(sender.page, 'POST', '/chat/conversations', {
      targetUserId: 1004,
    })
    const first = await write(
      sender.page,
      'POST',
      '/chat/conversations/' + conversation.id + '/messages',
      { clientRequestId: crypto.randomUUID(), body: '私信核查选中消息一' },
    )
    await write(sender.page, 'POST', '/chat/conversations/' + conversation.id + '/messages', {
      clientRequestId: crypto.randomUUID(),
      body: '不应进入举报证据的消息',
    })
    const last = await write(
      sender.page,
      'POST',
      '/chat/conversations/' + conversation.id + '/messages',
      { clientRequestId: crypto.randomUUID(), body: '私信核查选中消息二' },
    )
    const report = await write(reporter.page, 'POST', '/reports', {
      targetType: 'MESSAGE',
      targetId: first.id,
      messageIds: [first.id, last.id],
      reason: '浏览器核查违规私信',
    })
    await admin.page.goto('/admin/message-reports')
    const card = admin.page
      .locator('.admin-card')
      .filter({ hasText: '对开发管理员二的私信的举报' })
      .last()
    await expect(card).not.toContainText('私信核查选中消息一')
    await card.getByRole('button', { name: '分派举报' }).click()
    await admin.page.getByLabel('处理管理员').selectOption('1005')
    await admin.page.getByLabel('分派理由').fill('本人核查此举报')
    await admin.page.getByRole('button', { name: '确认分派' }).click()
    await card.getByRole('link', { name: '核查详情' }).click()
    await expect(admin.page).toHaveURL(new RegExp('/admin/message-reports/' + report.id + '$'))
    await expect(admin.page.getByText('私信核查选中消息一', { exact: true })).toBeVisible()
    await expect(admin.page.getByText('私信核查选中消息二', { exact: true })).toBeVisible()
    await expect(admin.page.getByText('不应进入举报证据的消息', { exact: true })).toHaveCount(0)
    await expect(admin.page.locator('.el-message')).toHaveCount(0)
    await admin.page.evaluate(() => window.scrollTo(0, 0))
    await admin.page.screenshot({
      path: info.outputPath('private-evidence-desktop.png'),
      fullPage: true,
    })
    expect(
      (
        await sender.page.request.get('/api/v1/moderation/reports/' + report.id + '/evidence')
      ).status(),
    ).toBe(403)
    let closed = false
    let opened = false
    sender.page.on('websocket', (socket) => {
      if (socket.url().includes('/chat/events')) opened = true
      if (socket.url().includes('/chat/events'))
        socket.on('close', () => {
          closed = true
        })
    })
    await sender.page.reload()
    await expect.poll(() => opened).toBe(true)
    await expect
      .poll(async () => (await sender.page.request.get('/api/v1/auth/me')).status())
      .toBe(200)
    await admin.page.getByLabel('处理方式').selectOption('RESTRICT_ACCOUNT')
    await admin.page.getByLabel('处理理由').fill('核查确认违反社区规范')
    await admin.page.getByRole('button', { name: '确认处理' }).click()
    await expect(admin.page.locator('.admin-card')).toContainText('举报成立')
    expect((await sender.page.request.get('/api/v1/auth/me')).status()).toBe(403)
    await expect.poll(() => closed).toBe(true)
    const result = await (await reporter.page.request.get('/api/v1/reports/' + report.id)).json()
    expect(result.status).toBe('RESOLVED')
    await write(admin.page, 'PUT', '/admin/users/1006/restriction', {
      restricted: false,
      reason: '浏览器验收结束，恢复账号',
    })
    await login(sender.page, 1006)
    await sender.page.goto('/notifications')
    await expect(
      sender.page.getByRole('heading', { name: '私信举报处理通知' }).last(),
    ).toBeVisible()
    await admin.page.setViewportSize({ width: 390, height: 844 })
    expect(
      await admin.page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBe(true)
    await expect(admin.page.locator('.el-message')).toHaveCount(0)
    await admin.page.evaluate(() => window.scrollTo(0, 0))
    await admin.page.screenshot({
      path: info.outputPath('private-evidence-mobile.png'),
      fullPage: true,
    })
  } finally {
    await write(admin.page, 'PUT', '/admin/users/1006/restriction', {
      restricted: false,
      reason: '浏览器测试清理',
    })
    await Promise.all([admin.context.close(), sender.context.close(), reporter.context.close()])
  }
})
