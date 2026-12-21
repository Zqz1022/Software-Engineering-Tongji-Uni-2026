import { expect, test, type Page } from '@playwright/test'

async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(/\/$/)
}
async function write(page: Page, path: string, data: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  const result = await page.request.post('/api/v1' + path, {
    data,
    headers: { [csrf.headerName]: csrf.token },
  })
  expect(result.ok()).toBe(true)
  return result.json()
}

test('US-15 举报帖子与评论，刷新查看本人记录，手机页面和纯文本展示', async ({ browser }, info) => {
  const authorContext = await browser.newContext()
  const reporterContext = await browser.newContext()
  const author = await authorContext.newPage()
  const reporter = await reporterContext.newPage()
  try {
    await login(author, 1001)
    await login(reporter, 1004)
    const authorName = (await (await author.request.get('/api/v1/auth/me')).json()).displayName
    const boards = (await (await author.request.get('/api/v1/boards')).json()).items
    const post = await write(author, '/posts', {
      title: '举报验收 ' + crypto.randomUUID(),
      body: '验收内容',
      boardId: boards[0].id,
      campus: 'JIADING',
    })
    const comment = await write(author, '/posts/' + post.id + '/comments', { body: '评论验收内容' })
    await reporter.goto('/posts/' + post.id)
    await reporter.getByRole('button', { name: '举报帖子', exact: true }).click()
    const dialog = reporter.getByRole('dialog', { name: '提交举报' })
    await expect(dialog.getByRole('button', { name: '提交举报', exact: true })).toBeDisabled()
    const reason = '<img src=x onerror=alert(1)> 举报原因 ' + crypto.randomUUID()
    await dialog.getByLabel('举报原因').fill(reason)
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    await expect(dialog.getByRole('status')).toContainText('我们会尽快核实处理')
    await dialog.getByRole('link', { name: '查看举报记录' }).click()
    await expect(reporter.getByRole('heading', { name: '举报详情', exact: true })).toBeVisible()
    const path = new URL(reporter.url()).pathname
    await reporter.reload()
    await expect(reporter.locator('.report-detail')).toContainText(reason)
    await expect(reporter.locator('.report-detail img')).toHaveCount(0)
    await expect(reporter.locator('.report-detail h2')).toHaveText(
      '对' + authorName + '的帖子的举报',
    )
    await expect(reporter.locator('.report-detail .target-link')).toHaveAttribute(
      'href',
      '/posts/' + post.id,
    )
    expect((await author.request.get('/api/v1' + path)).status()).toBe(404)
    await reporter.goto('/posts/' + post.id)
    await reporter.getByRole('button', { name: '举报帖子', exact: true }).click()
    await dialog.getByLabel('举报原因').fill('换个理由再次举报')
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    await expect(dialog.getByRole('alert')).toContainText(
      '你对这篇帖子的举报仍待处理，请勿重复提交。',
    )
    await expect(dialog.getByRole('button', { name: '提交举报', exact: true })).toBeDisabled()
    await expect(dialog.getByRole('link', { name: '查看我的举报' })).toBeVisible()
    await dialog.getByRole('button', { name: '取消', exact: true }).click()
    await reporter
      .locator('#comment-' + comment.id)
      .getByRole('button', { name: '举报评论' })
      .click()
    await dialog.getByLabel('举报原因').fill('评论不当')
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    await expect(dialog.getByRole('status')).toContainText('举报已提交')
    await dialog.getByRole('link', { name: '查看举报记录' }).click()
    await expect(reporter.locator('.report-detail .target-link')).toContainText('评论验收内容')
    const commentReportPath = new URL(reporter.url()).pathname
    await reporter.locator('.report-detail .target-link').click()
    await expect(reporter).toHaveURL(new RegExp('#comment-' + comment.id + '$'))
    await expect(reporter.locator('#comment-' + comment.id)).toBeInViewport()
    await reporter.goto(commentReportPath)
    reporter.once('dialog', (dialog) => dialog.dismiss())
    await reporter.getByRole('button', { name: '撤回举报', exact: true }).click()
    await expect(reporter.locator('.report-detail .status')).toHaveText('待处理')
    reporter.once('dialog', (dialog) => dialog.accept())
    await reporter.getByRole('button', { name: '撤回举报', exact: true }).click()
    await expect(reporter.locator('.report-detail .status')).toHaveText('已撤回')
    await reporter.reload()
    await expect(reporter.getByRole('button', { name: '删除记录', exact: true })).toBeVisible()
    reporter.once('dialog', (dialog) => dialog.accept())
    await reporter.getByRole('button', { name: '删除记录', exact: true }).click()
    await expect(reporter).toHaveURL(/\/reports$/)
    expect((await reporter.request.get('/api/v1' + commentReportPath)).status()).toBe(404)
    await reporter.getByRole('button', { name: '账号菜单' }).click()
    await expect(reporter.getByRole('menuitem', { name: '我的举报' }).locator('svg')).toBeVisible()
    await reporter.getByRole('menuitem', { name: '我的举报' }).click()
    await expect(reporter.getByRole('heading', { name: '我的举报', exact: true })).toBeVisible()
    await expect(reporter.locator('.reports')).not.toContainText(reason)
    await expect(reporter.locator('.reports .target-link')).toHaveCount(0)
    await expect(reporter.locator('.report-main').first()).toContainText(
      '对' + authorName + '的帖子的举报',
    )
    // Clicking the card padding also opens details, not the reported content.
    await reporter
      .locator('.report-card')
      .first()
      .click({ position: { x: 8, y: 8 } })
    await expect(reporter).toHaveURL(new RegExp(path + '$'))
    await reporter.getByRole('link', { name: '返回我的举报' }).click()
    await expect(reporter.getByRole('menu')).toBeHidden()
    await reporter.screenshot({
      path: info.outputPath('reports-desktop.png'),
      fullPage: true,
      animations: 'disabled',
    })
    await reporter.setViewportSize({ width: 375, height: 812 })
    expect(await reporter.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    )
    await reporter.screenshot({
      path: info.outputPath('reports-mobile.png'),
      fullPage: true,
      animations: 'disabled',
    })
  } finally {
    await authorContext.close()
    await reporterContext.close()
  }
})

test('US-15 多条非连续私信按完整选择集展示，旧消息仍可定位', async ({ browser }, info) => {
  test.setTimeout(60000)
  const a = await browser.newContext()
  const b = await browser.newContext()
  const sender = await a.newPage()
  const receiver = await b.newPage()
  try {
    await login(sender, 1002)
    await login(receiver, 1004)
    const conversation = await write(sender, '/chat/conversations', { targetUserId: 1004 })
    const body = '待举报消息 ' + crypto.randomUUID()
    const received = await write(sender, '/chat/conversations/' + conversation.id + '/messages', {
      body,
      clientRequestId: crypto.randomUUID(),
    })
    for (let i = 0; i < 55; i++)
      await write(sender, '/chat/conversations/' + conversation.id + '/messages', {
        body: '未选择上下文 ' + i,
        clientRequestId: crypto.randomUUID(),
      })
    const lastBody = '第二条被举报私信 ' + crypto.randomUUID()
    const last = await write(sender, '/chat/conversations/' + conversation.id + '/messages', {
      body: lastBody,
      clientRequestId: crypto.randomUUID(),
    })
    const own = await write(receiver, '/chat/conversations/' + conversation.id + '/messages', {
      body: '本人消息',
      clientRequestId: crypto.randomUUID(),
    })
    await receiver.goto('/chat/' + conversation.id)
    await receiver.getByRole('button', { name: '举报消息', exact: true }).click()
    await expect(receiver.getByRole('button', { name: '举报所选消息' })).toBeDisabled()
    await expect(receiver.locator('[data-message-id="' + own.id + '"] input')).toHaveCount(0)
    // Select in reverse chronology and span more than the newest history window.
    await receiver.getByRole('checkbox', { name: '选择消息 ' + lastBody, exact: true }).check()
    await receiver.getByRole('button', { name: '加载更早消息' }).click()
    await receiver.getByRole('checkbox', { name: '选择消息 ' + body, exact: true }).check()
    await receiver.getByRole('button', { name: '举报所选消息' }).click()
    const dialog = receiver.getByRole('dialog', { name: '提交举报' })
    await expect(dialog).toContainText('已选择 2 条收到的消息')
    await dialog.getByLabel('举报原因').fill('私信违规')
    await receiver.setViewportSize({ width: 390, height: 844 })
    await expect(receiver.locator('.el-overlay').last()).toHaveCSS('position', 'fixed')
    await expect(receiver.locator('.el-overlay').last()).toHaveCSS('opacity', '1')
    const bounds = await dialog.boundingBox()
    expect(bounds!.x).toBeGreaterThanOrEqual(0)
    expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(390)
    await receiver.screenshot({
      path: info.outputPath('message-report-mobile.png'),
      fullPage: true,
      animations: 'disabled',
    })
    const submitted = receiver.waitForRequest(
      (request) => request.url().endsWith('/api/v1/reports') && request.method() === 'POST',
    )
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    expect((await submitted).postDataJSON()).toEqual({
      targetType: 'MESSAGE',
      targetId: last.id,
      messageIds: [last.id, received.id],
      reason: '私信违规',
    })
    await expect(dialog.getByRole('status')).toContainText('举报已提交')
    await dialog.getByRole('link', { name: '查看举报记录' }).click()
    await expect(receiver.locator('.report-detail .target-link')).toContainText(body + '等2条私信')
    const senderName = (await (await sender.request.get('/api/v1/auth/me')).json()).displayName
    await expect(receiver.locator('.report-detail h2')).toHaveText(
      '对' + senderName + '的私信的举报',
    )
    // Push the target outside the newest 50-message window; the link must still locate it.
    for (let i = 0; i < 55; i++)
      await write(sender, '/chat/conversations/' + conversation.id + '/messages', {
        body: '后续消息 ' + i,
        clientRequestId: crypto.randomUUID(),
      })
    await receiver.locator('.report-detail .target-link').click()
    await expect(receiver.locator('.message-row.targeted')).toHaveCount(2)
    await expect(receiver.locator('.message-bubble')).toHaveText([body, lastBody])
    await expect(receiver.locator('.message-row.targeted').first()).toBeInViewport()
    await expect(receiver.locator('.focused-notice')).toContainText('本次举报的私信（2 条）')
    await receiver.reload()
    await expect(receiver.locator('.message-bubble')).toHaveText([body, lastBody])
    await receiver.screenshot({
      path: info.outputPath('reported-messages-mobile.png'),
      animations: 'disabled',
    })
    await receiver.getByRole('link', { name: '返回最新消息' }).click()
    await expect(receiver.locator('.message-row').last()).toContainText('后续消息 54')
    await receiver.getByRole('button', { name: '举报消息', exact: true }).click()
    await receiver.getByRole('checkbox', { name: '选择消息 后续消息 54', exact: true }).check()
    await receiver.getByRole('button', { name: '加载更早消息' }).click()
    await receiver.getByRole('checkbox', { name: '选择消息 ' + lastBody, exact: true }).check()
    await receiver.getByRole('button', { name: '举报所选消息' }).click()
    await dialog.getByLabel('举报原因').fill('新消息混入已举报消息')
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    await expect(dialog.getByRole('alert')).toContainText('所选私信中有消息已在你的待处理举报中')
    await expect(dialog.getByRole('button', { name: '提交举报', exact: true })).toBeDisabled()
    await dialog.getByRole('button', { name: '取消', exact: true }).click()
    await receiver.getByRole('checkbox', { name: '选择消息 ' + lastBody, exact: true }).uncheck()
    await receiver.getByRole('button', { name: '举报所选消息' }).click()
    await dialog.getByLabel('举报原因').fill('仅举报未被处理的新消息')
    await dialog.getByRole('button', { name: '提交举报', exact: true }).click()
    await expect(dialog.getByRole('status')).toContainText('举报已提交')
  } finally {
    await a.close()
    await b.close()
  }
})
