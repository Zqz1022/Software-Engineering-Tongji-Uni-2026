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

test('US-16 grouped reasons, withdrawn privacy and one author notification', async ({
  browser,
}, info) => {
  const contexts = await Promise.all([
    browser.newContext(),
    browser.newContext(),
    browser.newContext(),
  ])
  const [reporter, moderator, outsider] = await Promise.all(contexts.map((c) => c.newPage()))
  try {
    await login(reporter!, 1004)
    await login(moderator!, 1003)
    await login(outsider!, 1002)
    const boards = (await (await reporter!.request.get('/api/v1/boards')).json()).items
    const board = boards.find((b: { code: string }) => b.code === 'team-up')
    const post = await write(reporter!, '/posts', {
      title: 'US16 验收 ' + crypto.randomUUID(),
      body: '<img src=x onerror=alert(1)> 举报时的原文',
      boardId: board.id,
      campus: 'JIADING',
    })
    const report = await write(reporter!, '/reports', {
      targetType: 'POST',
      targetId: post.id,
      reason: '请核查违规内容',
    })
    await write(outsider!, '/reports', {
      targetType: 'POST',
      targetId: post.id,
      reason: '另一个用户的举报原因',
    })
    const withdrawn = await write(moderator!, '/reports', {
      targetType: 'POST',
      targetId: post.id,
      reason: '此原因撤回后不可见',
    })
    await write(moderator!, '/reports/' + withdrawn.id + '/withdrawal', undefined)
    expect(
      (
        await outsider!.request.get('/api/v1/moderation/reports/POST/' + post.id + '/evidence')
      ).status(),
    ).toBe(403)
    await moderator!.getByRole('button', { name: '账号菜单' }).click()
    await moderator!.getByRole('menuitem', { name: '版主工作台' }).click()
    await expect(moderator!.getByRole('heading', { name: '举报管理', exact: true })).toBeVisible()
    await expect(moderator!.getByRole('navigation', { name: '主要导航' })).toHaveCount(0)
    await expect(moderator!.getByRole('region', { name: '管理范围' })).toContainText('课程组队')
    const card = moderator!.locator('a[href="/moderation/reports/POST/' + post.id + '"]')
    await expect(card).toHaveCount(1)
    await expect(card).toContainText('2 条有效举报')
    await card.click()
    await expect(moderator!.locator('.reasons')).not.toHaveAttribute('open', '')
    await moderator!.locator('.reasons > summary').click()
    await expect(moderator!.locator('.reason')).toHaveCount(2)
    await expect(moderator!.locator('.reasons')).toContainText('另一个用户的举报原因')
    await expect(moderator!.locator('.detail')).not.toContainText('此原因撤回后不可见')
    await moderator!.locator('.snapshot > summary').first().click()
    await expect(moderator!.locator('.snapshot').first()).toContainText('举报时的原文')
    await expect(moderator!.locator('.snapshot img')).toHaveCount(0)
    await expect(moderator!.locator('option[value=NO_ACTION]')).toHaveCount(0)
    await moderator!.getByLabel('处理方式').selectOption('HIDE_CONTENT')
    await moderator!.getByLabel('处理理由').fill('确认违反板块规范，隐藏内容')
    await moderator!.getByRole('button', { name: '确认处理', exact: true }).click()
    await expect(moderator!.locator('.detail > .heading > .badge')).toHaveText('举报成立')
    await expect(moderator!.getByRole('button', { name: '确认处理', exact: true })).toHaveCount(0)
    await moderator!.reload()
    await moderator!.locator('.reasons > summary').click()
    await expect(moderator!.locator('.snapshot').first()).toContainText('举报时的原文')
    expect((await reporter!.request.get('/api/v1/posts/' + post.id)).status()).toBe(404)
    await reporter!.goto('/reports/' + report.id)
    await expect(reporter!.locator('.report-detail')).toContainText('确认违反板块规范，隐藏内容')
    await reporter!.getByRole('link', { name: /系统消息/ }).click()
    const notice = reporter!.locator('.messages li').filter({ hasText: post.title })
    await expect(notice).toHaveCount(1)
    await expect(notice).toContainText('你的帖子举报成立')
    await expect(notice).toContainText('确认违反板块规范，隐藏内容')
    await expect(notice).not.toContainText('另一个用户的举报原因')
    await notice.getByRole('button', { name: '标记已读' }).click()
    await expect(notice.locator('.badge')).toHaveText('已读')
    await reporter!.reload()
    await expect(notice.locator('.badge')).toHaveText('已读')
    const otherNotices = await (await outsider!.request.get('/api/v1/notifications')).json()
    expect(
      otherNotices.items.filter((item: { targetId: number }) => item.targetId === post.id),
    ).toHaveLength(0)
    await reporter!.setViewportSize({ width: 390, height: 844 })
    await reporter!.reload()
    await expect(notice).toBeVisible()
    expect(await reporter!.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(
      true,
    )
    await reporter!.screenshot({
      path: info.outputPath('system-messages-mobile.png'),
      fullPage: true,
      animations: 'disabled',
    })
    await moderator!.setViewportSize({ width: 390, height: 844 })
    await moderator!.reload()
    await expect(moderator!.locator('.reasons > summary')).toBeVisible()
    await moderator!.locator('.reasons > summary').click()
    await expect(moderator!.locator('.management-header')).toHaveCount(1)
    expect(
      await moderator!.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBe(true)
    await moderator!.screenshot({ path: info.outputPath('moderation-mobile.png'), fullPage: true })
    await moderator!.getByRole('link', { name: '查看内容状态与处理记录' }).click()
    await moderator!.getByLabel('恢复理由').fill('复核后允许重新展示，保留原结案记录')
    await moderator!.getByRole('button', { name: '确认恢复展示' }).click()
    await expect(moderator!.locator('.content-detail .badge')).toHaveText('未隐藏')
    expect((await reporter!.request.get('/api/v1/posts/' + post.id)).status()).toBe(200)
    const originalReport = await (
      await reporter!.request.get('/api/v1/reports/' + report.id)
    ).json()
    expect(originalReport.status).toBe('RESOLVED')
  } finally {
    await Promise.all(contexts.map((c) => c.close()))
  }
})

test('US-16 content controls close and reopen comments; withdrawn report cannot be handled', async ({
  browser,
}) => {
  const authorContext = await browser.newContext()
  const moderatorContext = await browser.newContext()
  const author = await authorContext.newPage()
  const moderator = await moderatorContext.newPage()
  try {
    await login(author, 1004)
    await login(moderator, 1003)
    const boards = (await (await author.request.get('/api/v1/boards')).json()).items
    const post = await write(author, '/posts', {
      title: '管理验收 ' + crypto.randomUUID(),
      body: '用于评论开关测试',
      boardId: boards.find((b: { code: string }) => b.code === 'team-up').id,
      campus: 'JIADING',
    })
    await moderator.goto('/posts/' + post.id)
    await moderator.getByRole('button', { name: '管理帖子' }).click()
    const dialog = moderator.getByRole('dialog', { name: '管理公开内容' })
    await dialog.getByLabel('管理操作').selectOption('CLOSE_COMMENTS')
    await dialog.getByLabel('操作理由').fill('临时关闭评论')
    await dialog.getByRole('button', { name: '确认操作' }).click()
    await expect(dialog).not.toBeVisible()
    await expect(moderator.getByRole('button', { name: '管理帖子' })).toBeVisible()
    expect(
      (await (await author.request.get('/api/v1/posts/' + post.id)).json()).commentsEnabled,
    ).toBe(false)
    await moderator.getByRole('button', { name: '管理帖子' }).click()
    await dialog.getByLabel('管理操作').selectOption('OPEN_COMMENTS')
    await dialog.getByLabel('操作理由').fill('恢复评论')
    await dialog.getByRole('button', { name: '确认操作' }).click()
    await expect(dialog).not.toBeVisible()
    expect(
      (await (await author.request.get('/api/v1/posts/' + post.id)).json()).commentsEnabled,
    ).toBe(true)
    const comment = await write(author, '/posts/' + post.id + '/comments', { body: '需隐藏评论' })
    await moderator.reload()
    await moderator
      .locator('#comment-' + comment.id)
      .getByRole('button', { name: '管理评论' })
      .click()
    await dialog.getByLabel('操作理由').fill('核查后隐藏')
    await dialog.getByRole('button', { name: '确认操作' }).click()
    await expect(moderator.locator('#comment-' + comment.id)).toHaveCount(0)
    const report = await write(author, '/reports', {
      targetType: 'POST',
      targetId: post.id,
      reason: '将撤回',
    })
    await moderator.goto('/moderation/reports/POST/' + post.id)
    await expect(moderator.getByRole('button', { name: '确认处理' })).toBeVisible()
    await write(author, '/reports/' + report.id + '/withdrawal', undefined)
    await moderator.getByLabel('处理方式').selectOption('DISMISS')
    await moderator.getByLabel('处理理由').fill('并发状态检查')
    await moderator.getByRole('button', { name: '确认处理' }).click()
    await expect(moderator.locator('.moderation').getByRole('alert')).toContainText(
      '没有可查看的举报',
    )
    await expect(moderator.locator('.reasons')).toHaveCount(0)
    await expect(moderator.getByRole('button', { name: '确认处理' })).toHaveCount(0)
  } finally {
    await authorContext.close()
    await moderatorContext.close()
  }
})
