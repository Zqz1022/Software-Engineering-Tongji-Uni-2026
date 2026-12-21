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

test('US-16 scoped moderation, immutable evidence, hiding and reporter result', async ({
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
    expect(
      (
        await outsider!.request.get('/api/v1/moderation/reports/' + report.id + '/evidence')
      ).status(),
    ).toBe(403)
    await moderator!.getByRole('button', { name: '账号菜单' }).click()
    await moderator!.getByRole('menuitem', { name: '举报管理' }).click()
    await expect(moderator!.getByRole('heading', { name: '举报管理', exact: true })).toBeVisible()
    await moderator!.locator('a[href="/moderation/reports/' + report.id + '"]').click()
    await expect(moderator!.getByLabel('举报时的内容快照')).toContainText('举报时的原文')
    await expect(moderator!.getByLabel('举报时的内容快照').locator('img')).toHaveCount(0)
    await moderator!.getByLabel('处理方式').selectOption('HIDE_CONTENT')
    await moderator!.getByLabel('处理理由').fill('确认违反板块规范，隐藏内容')
    await moderator!.getByRole('button', { name: '确认处理', exact: true }).click()
    await expect(moderator!.locator('.badge')).toHaveText('已处理')
    await expect(moderator!.getByRole('button', { name: '确认处理', exact: true })).toHaveCount(0)
    await moderator!.reload()
    await expect(moderator!.getByLabel('举报时的内容快照')).toContainText('举报时的原文')
    expect((await reporter!.request.get('/api/v1/posts/' + post.id)).status()).toBe(404)
    await reporter!.goto('/reports/' + report.id)
    await expect(reporter!.locator('.report-detail')).toContainText('确认违反板块规范，隐藏内容')
    await moderator!.setViewportSize({ width: 390, height: 844 })
    await moderator!.reload()
    await expect(moderator!.getByLabel('举报时的内容快照')).toBeVisible()
    await expect(moderator!.locator('.app-header')).toHaveCount(1)
    expect(
      await moderator!.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    ).toBe(true)
    await moderator!.screenshot({ path: info.outputPath('moderation-mobile.png'), fullPage: true })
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
    await moderator.goto('/moderation/reports/' + report.id)
    await expect(moderator.getByRole('button', { name: '确认处理' })).toBeVisible()
    await write(author, '/reports/' + report.id + '/withdrawal', undefined)
    await moderator.getByLabel('处理方式').selectOption('DISMISS')
    await moderator.getByLabel('处理理由').fill('并发状态检查')
    await moderator.getByRole('button', { name: '确认处理' }).click()
    await expect(moderator.locator('.badge')).toHaveText('已撤回')
    await expect(moderator.getByRole('button', { name: '确认处理' })).toHaveCount(0)
  } finally {
    await authorContext.close()
    await moderatorContext.close()
  }
})
