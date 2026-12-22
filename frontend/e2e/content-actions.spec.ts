import { expect, test, type Page } from '@playwright/test'

async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(new RegExp('/$'))
}
async function write(page: Page, path: string, data: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  const response = await page.request.post('/api/v1' + path, {
    data,
    headers: { [csrf.headerName]: csrf.token },
  })
  expect(response.ok()).toBe(true)
  return response.json()
}

for (const type of ['POST', 'COMMENT'] as const) {
  test(
    'direct ' + type + ' hiding has history and can be restored without a report',
    async ({ browser }, info) => {
      const authorContext = await browser.newContext()
      const moderatorContext = await browser.newContext()
      const author = await authorContext.newPage()
      const moderator = await moderatorContext.newPage()
      try {
        await login(author, 1004)
        await login(moderator, 1003)
        const boards = (await (await author.request.get('/api/v1/boards')).json()).items
        const post = await write(author, '/posts', {
          title: '直接管理验收 ' + crypto.randomUUID(),
          body: '等待复核的正文',
          boardId: boards.find((board: { code: string }) => board.code === 'team-up').id,
          campus: 'JIADING',
        })
        const target =
          type === 'POST'
            ? post
            : await write(author, '/posts/' + post.id + '/comments', {
                body: '待复核评论 <img src=x>',
              })
        await moderator.goto('/posts/' + post.id)
        if (type === 'POST')
          await moderator.getByRole('button', { name: '管理帖子', exact: true }).click()
        else
          await moderator
            .locator('#comment-' + target.id)
            .getByRole('button', { name: '管理评论', exact: true })
            .click()
        const dialog = moderator.getByRole('dialog', { name: '管理公开内容' })
        await dialog.getByLabel('管理操作').selectOption('HIDE')
        await dialog.getByLabel('操作理由').fill('直接核查后隐藏，等待复核')
        await dialog.getByRole('button', { name: '确认操作' }).click()
        await expect(dialog).not.toBeVisible()
        await moderator.getByRole('button', { name: '账号菜单' }).click()
        await moderator.getByRole('menuitem', { name: '版主工作台' }).click()
        await moderator
          .getByRole('navigation', { name: '管理导航' })
          .getByRole('link', { name: '处理记录', exact: true })
          .click()
        const entry = moderator.locator(
          'a[href="/moderation/content/' + type + '/' + target.id + '"]',
        )
        await expect(entry).toHaveCount(1)
        await expect(entry.locator('..')).toContainText('直接核查后隐藏，等待复核')
        await entry.click()
        await expect(moderator.locator('.content-detail .badge')).toHaveText('已隐藏')
        await expect(moderator.locator('.activity-list li')).toHaveCount(1)
        await expect(moderator.locator('.content-body img')).toHaveCount(0)
        await moderator.getByLabel('恢复理由').fill('复核无违规，恢复展示')
        await moderator.getByRole('button', { name: '确认恢复展示' }).click()
        await expect(moderator.locator('.content-detail .badge')).toHaveText('未隐藏')
        await expect(moderator.locator('.activity-list li')).toHaveCount(2)
        await expect(moderator.locator('.activity-list li').first()).toContainText('恢复展示')
        await expect(moderator.locator('.activity-list li').last()).toContainText(
          '直接核查后隐藏，等待复核',
        )
        await expect(moderator.getByRole('link', { name: '查看原位置' })).toBeVisible()
        if (type === 'POST')
          expect((await author.request.get('/api/v1/posts/' + post.id)).status()).toBe(200)
        else {
          const comments = await (
            await author.request.get('/api/v1/posts/' + post.id + '/comments')
          ).json()
          expect(comments.items.some((comment: { id: number }) => comment.id === target.id)).toBe(
            true,
          )
        }
        await moderator.reload()
        await expect(moderator.locator('.activity-list li')).toHaveCount(2)
        await moderator.setViewportSize({ width: 390, height: 844 })
        expect(
          await moderator.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
        ).toBe(true)
        await moderator.screenshot({
          path: info.outputPath('restored-' + type.toLowerCase() + '-mobile.png'),
          fullPage: true,
        })
      } finally {
        await authorContext.close()
        await moderatorContext.close()
      }
    },
  )
}
