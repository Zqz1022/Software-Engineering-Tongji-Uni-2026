import { expect, test, type Page, type Browser } from '@playwright/test'
import type { SystemNotificationPage } from '../src/api/client'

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

test('real administrator edits in place, deletes a disabled board and filters its audit trail', async ({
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
  const code = 'browser-' + crypto.randomUUID().slice(0, 12)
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
  await expect(card.locator('.admin-editor')).toBeVisible()
  await page.getByLabel('启用板块').uncheck()
  await page.getByLabel('操作理由').fill('验收完成，停用板块 ' + code)
  await page.getByRole('button', { name: '确认保存' }).click()
  await expect(card).toContainText('已停用')
  await card.getByRole('button', { name: '删除板块', exact: true }).click()
  await expect(card.locator('.admin-editor')).toBeVisible()
  await card.getByLabel('删除理由').fill('删除验收板块 ' + code)
  await card.getByRole('button', { name: '确认删除' }).click()
  await expect(card).toHaveCount(0)
  const boards = await (await page.request.get('/api/v1/boards')).json()
  expect(boards.items.some((b: { code: string }) => b.code === code)).toBe(false)
  await page.getByRole('link', { name: '平台操作审计', exact: true }).click()
  await page.getByLabel('操作人角色').selectOption('ADMINISTRATOR')
  await page.getByLabel('操作人昵称').fill('开发管理员一')
  await page.getByLabel('对象类型').selectOption('BOARD')
  await page.getByLabel('举报关联').selectOption('false')
  await page.getByRole('button', { name: '筛选', exact: true }).click()
  await expect(
    page.locator('.admin-card').filter({ hasText: '删除验收板块 ' + code }),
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

test('private report direct handling, all selected evidence, restriction and recovery use real backend roles', async ({
  browser,
}, info) => {
  const admin = await client(browser, 1005)
  const sender = await client(browser, 1006)
  const reporter = await client(browser, 1004)
  try {
    // This dedicated fixture acts as an ordinary sender; peer administrators are protected.
    await write(sender.page, 'PUT', '/admin/users/1006/roles', {
      administrator: false,
      moderatedBoardIds: [],
      reason: '作为普通账号验证举报处置',
    })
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
    const detail = admin.page.locator(`a[href="/admin/message-reports/${report.id}"]`)
    const card = admin.page.locator('.admin-card').filter({ has: detail })
    await expect(card).toContainText('对开发管理员二的私信的举报')
    await expect(card).not.toContainText('私信核查选中消息一')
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
    const notifications: SystemNotificationPage = await (
      await sender.page.request.get('/api/v1/notifications')
    ).json()
    const notice = notifications.items.find(
      (item) => item.targetType === 'MESSAGE' && item.targetId === first.id,
    )
    expect(notice).toBeDefined()
    await sender.page.goto('/notifications')
    const message = sender.page.locator('.messages li').filter({
      has: sender.page.locator(`time[datetime="${notice!.createdAt}"]`),
    })
    await expect(message.getByRole('heading', { name: '私信举报处理通知' })).toBeVisible()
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
    await write(admin.page, 'PUT', '/admin/users/1006/roles', {
      administrator: true,
      moderatedBoardIds: [],
      reason: '恢复测试前的管理员授权',
    })
    await Promise.all([admin.context.close(), sender.context.close(), reporter.context.close()])
  }
})

test('administrator adjusts and terminates VIP with Beijing dates and visible audit history', async ({
  page,
}, info) => {
  await login(page, 1005)
  const users = await (await page.request.get('/api/v1/admin/users')).json()
  const original = users.items.find((u: { id: number }) => u.id === 1005).membership.expiresAt
  const note = '浏览器验证会员改期 ' + crypto.randomUUID()
  try {
    await page.goto('/admin/users')
    const card = page
      .locator('.admin-card')
      .filter({ has: page.getByRole('heading', { name: '开发管理员一', exact: true }) })
    await card.getByRole('button', { name: '调整 VIP', exact: true }).click()
    await expect(card.locator('.admin-editor')).toBeVisible()
    await page.getByLabel('新到期时间（北京时间）').fill('2090-02-01T08:30:00.123')
    await page.getByLabel('操作理由').fill(note)
    await page.getByRole('button', { name: '确认保存', exact: true }).click()
    await expect(card).toContainText('VIP：有效')
    const active = await (await page.request.get('/api/v1/membership/me')).json()
    expect(active).toMatchObject({
      active: true,
      expiresAt: '2090-02-01T00:30:00.123Z',
      goldName: true,
    })
    await expect(page.locator('.el-message')).toHaveCount(0)
    await page.screenshot({ path: info.outputPath('vip-admin-desktop.png'), fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 })
    await card.getByRole('button', { name: '调整 VIP', exact: true }).click()
    await expect(card.locator('.admin-editor')).toBeVisible()
    await expect(page.getByLabel('新到期时间（北京时间）')).toHaveValue('2090-02-01T08:30:00.123')
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.screenshot({ path: info.outputPath('vip-admin-mobile.png'), fullPage: true })
    await page.getByLabel('调整方式').selectOption({ label: '立即终止 VIP' })
    await page.getByLabel('操作理由').fill(note + ' 终止')
    await page.getByRole('button', { name: '确认保存', exact: true }).click()
    await expect(card).toContainText('VIP：已到期')
    expect(await (await page.request.get('/api/v1/membership/me')).json()).toMatchObject({
      active: false,
      goldName: false,
    })
    await page.goto('/admin/audit?targetType=USER&reportRelated=false')
    const audit = page.locator('.admin-card').filter({ hasText: note + ' 终止' })
    await expect(audit.getByRole('heading', { name: '调整 VIP 到期时间' })).toBeVisible()
    await expect(audit).toContainText('到期时间（北京时间）')
    await expect(audit).toContainText('2090')
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  } finally {
    const current = await (await page.request.get('/api/v1/membership/me')).json()
    await write(page, 'PUT', '/admin/users/1005/membership', {
      expectedExpiresAt: current.expiresAt,
      expiresAt: original,
      reason: '浏览器验收结束，恢复原期限或结束临时权益',
    })
  }
})

test('peer protection, total pages, aligned filters and voluntary admin handover', async ({
  browser,
}, info) => {
  const admin = await client(browser, 1005)
  const other = await client(browser, 1006)
  try {
    for (const path of ['/admin/users', '/admin/message-reports', '/admin/audit']) {
      await admin.page.goto(path)
      await expect(admin.page.locator('.admin-pagination')).toContainText(/共 \d+ 页/)
      const input = await admin.page
        .locator('.admin-tools input, .admin-tools select')
        .last()
        .boundingBox()
      const button = await admin.page.locator('.admin-tools > button').boundingBox()
      expect(input).not.toBeNull()
      expect(button).not.toBeNull()
      expect(Math.abs(input!.y - button!.y)).toBeLessThanOrEqual(1)
      expect(Math.abs(input!.height - button!.height)).toBeLessThanOrEqual(1)
    }
    await admin.page.goto('/admin/users')
    const peer = admin.page
      .locator('.admin-card')
      .filter({ has: admin.page.getByRole('heading', { name: '开发管理员二', exact: true }) })
    for (const name of ['编辑授权', '调整 VIP', '限制账号'])
      await expect(peer.getByRole('button', { name, exact: true })).toBeDisabled()
    await admin.page.goto('/admin/users?keyword=开发管理员一')
    await admin.page.getByRole('button', { name: '编辑授权', exact: true }).click()
    await expect(admin.page.getByLabel('管理员', { exact: true })).toBeEnabled()
    await admin.page.getByRole('button', { name: '取消', exact: true }).click()

    await other.page.goto('/admin/users?keyword=开发管理员二')
    await other.page.getByRole('button', { name: '编辑授权', exact: true }).click()
    await other.page.getByLabel('管理员', { exact: true }).uncheck()
    await other.page.getByLabel('操作理由').fill('主动交接管理员权限')
    const adminReads: string[] = []
    other.page.on('request', (request) => {
      if (request.method() === 'GET' && /\/api\/v1\/admin\//.test(request.url()))
        adminReads.push(request.url())
    })
    await other.page.getByRole('button', { name: '确认保存', exact: true }).click()
    await expect(other.page).toHaveURL(/\/$/)
    await expect(other.page.getByRole('navigation', { name: '主要导航' })).toBeVisible()
    await expect(other.page.locator('.management-layout')).toHaveCount(0)
    expect(adminReads).toEqual([])
    expect((await other.page.request.get('/api/v1/admin/users')).status()).toBe(403)

    await admin.page.reload()
    await admin.page.getByRole('button', { name: '编辑授权', exact: true }).click()
    await expect(admin.page.getByLabel('管理员', { exact: true })).toBeChecked()
    await expect(admin.page.getByLabel('管理员', { exact: true })).toBeDisabled()
    await expect(admin.page.getByText('你是最后一名正常管理员', { exact: false })).toBeVisible()
    await admin.page.screenshot({ path: info.outputPath('last-admin-desktop.png'), fullPage: true })
    await admin.page.setViewportSize({ width: 390, height: 844 })
    await expect(admin.page.locator('.management-layout')).toHaveCount(1)
    await expect(admin.page.locator('.management-header')).toHaveCount(1)
    await admin.page.getByLabel('管理员', { exact: true }).scrollIntoViewIfNeeded()
    await expect(admin.page.getByLabel('管理员', { exact: true })).toBeDisabled()
    expect(
      await admin.page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBe(true)
    await admin.page.evaluate(() => window.scrollTo(0, 0))
    await admin.page.screenshot({ path: info.outputPath('last-admin-mobile.png'), fullPage: true })
  } finally {
    const current = await (
      await admin.page.request.get('/api/v1/admin/users?keyword=开发管理员二')
    ).json()
    if (!current.items.find((u: { id: number }) => u.id === 1006)?.permissions.administrator) {
      await write(admin.page, 'PUT', '/admin/users/1006/roles', {
        administrator: true,
        moderatedBoardIds: [],
        reason: '恢复测试前的管理员授权',
      })
    }
    await Promise.all([admin.context.close(), other.context.close()])
  }
})
