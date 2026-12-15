import { expect, test, type Page } from '@playwright/test'
import type { Board, Post, PostPage, User } from '../src/api/client'

async function login(page: Page) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption('1003')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
}

test('US-03 四个板块显示对应的帖子、校区和受保护的发帖与详情入口', async ({ page }, info) => {
  await login(page)
  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items
  const nav = page.getByRole('navigation', { name: '校园板块' })
  await expect(nav.getByRole('link')).toHaveText(['课程组队', '学习交流', '校园生活', '活动信息'])
  for (const board of boards) {
    const tab = nav.getByRole('link', { name: board.name })
    await tab.click()
    await expect(tab).toHaveAttribute('aria-current', 'page')
    await expect(nav.locator('[aria-current=page]')).toHaveCount(1)
    await expect(page.getByRole('heading', { name: board.name, exact: true })).toBeVisible()
    const response = await page.request.get('/api/v1/posts?boardId=' + board.id)
    expect(response.ok()).toBeTruthy()
    const { items }: PostPage = await response.json()
    expect(items.length).toBeGreaterThan(0)
    expect(items.every((post) => post.boardId === board.id)).toBe(true)
    await expect(page.locator('article h3')).toHaveText(items.map((post) => post.title))
    await expect(page.getByRole('link', { name: '发帖' })).toHaveAttribute(
      'href',
      '/posts/new?boardId=' + board.id,
    )
    if (board.code === 'team-up') {
      const first = page.getByRole('article').first()
      await expect(first).toContainText('软件工程课程设计')
      await expect(first).toContainText('嘉定')
      await expect(first).toContainText('2 条评论')
      await page.screenshot({ path: info.outputPath('forum-desktop.png'), fullPage: true })
    }
  }

  const selected = boards[3]!
  await page.reload()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  await page.getByRole('link', { name: '发帖' }).click()
  await expect(page).toHaveURL(new RegExp('/posts/new[?]boardId=' + selected.id + '$'))
  await page.getByRole('link', { name: '返回广场' }).click()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  await page.locator('article h3 a').first().click()
  await expect(page).toHaveURL(/\/posts\/\d+\?boardId=\d+$/)
  await expect(page.getByRole('heading', { name: '帖子详情' })).toBeVisible()
  await page.goBack()
  await expect(page.getByRole('heading', { name: selected.name, exact: true })).toBeVisible()
  await page.context().clearCookies()
  expect((await page.request.get('/api/v1/posts')).status()).toBe(401)
  for (const path of ['/', '/posts/new', '/posts/1']) {
    await page.goto(path)
    await expect(page).toHaveURL(/\/login$/)
  }
})

test('US-03 手机端可切换板块，从无效板块和空页恢复', async ({ page }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  await page.goto('/?boardId=999999')
  await expect(page.getByRole('alert')).toContainText('板块不存在或已停用')
  await expect(page.getByRole('link', { name: '发帖' })).toHaveCount(0)
  await page.getByRole('link', { name: '学习交流', exact: true }).click()
  await expect(page.getByRole('article').first()).toContainText('高数期末复习')
  await page.goto(page.url() + '&page=999999')
  await expect(page.getByRole('article')).toHaveCount(0)
  await page.getByRole('link', { name: '回到第一页' }).click()
  await expect(page.getByRole('article').first()).toContainText('高数期末复习')
  await page.getByRole('link', { name: '课程组队', exact: true }).click()
  await expect(page.getByRole('article').first()).toContainText('软件工程课程设计')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('forum-mobile.png'), fullPage: true })
})

test('US-04 切换发帖板块，发布后刷新详情并从对应广场重新打开', async ({ page }, info) => {
  await login(page)
  const user: User = await (await page.request.get('/api/v1/auth/me')).json()
  const boards: Board[] = (await (await page.request.get('/api/v1/boards')).json()).items
  const target = boards.find((board) => board.code === 'events')!
  await page.getByRole('link', { name: '发帖' }).click()
  const board = page.getByLabel('板块', { exact: true })
  await expect(board).toHaveValue(String(boards[0]!.id))
  await board.selectOption(String(target.id))
  await page.getByLabel('校区', { exact: true }).selectOption({ label: '沪北' })
  const title = '周末读书会 ' + Date.now()
  const body = '  周六下午三点，图书馆门口见。\n请带一本书 📚 <b>欢迎参加</b>  '
  await page.getByLabel('标题', { exact: true }).fill('　' + title + ' ')
  await page.getByLabel('正文', { exact: true }).fill(body)
  await page.screenshot({ path: info.outputPath('post-compose.png'), fullPage: true })
  const created = page.waitForResponse(
    (response) =>
      response.url().endsWith('/api/v1/posts') && response.request().method() === 'POST',
  )
  await page.getByRole('button', { name: '发布帖子' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  const post: Post = await response.json()
  expect(post).toMatchObject({
    title,
    body,
    boardId: target.id,
    campus: 'HUBEI',
    author: { id: user.id },
  })
  await expect(page).toHaveURL(new RegExp('/posts/' + post.id + '[?]boardId=' + target.id + '$'))
  const article = page.getByRole('article')
  await expect(article.getByRole('heading', { name: title })).toBeVisible()
  await page.reload()
  await expect(article.locator('.author')).toContainText(user.displayName)
  await expect(article.locator('time')).toHaveAttribute('datetime', post.createdAt)
  await expect(article.locator('p')).toHaveJSProperty('textContent', body)
  await expect(article.locator('b')).toHaveCount(0)
  await expect(article).toContainText('沪北')
  await expect(article).toContainText(target.name)
  await page.getByRole('link', { name: '返回广场' }).click()
  await expect(page.getByRole('heading', { name: target.name, exact: true })).toBeVisible()
  await page.reload()
  const entry = page.getByRole('link', { name: title, exact: true })
  await expect(entry).toHaveCount(1)
  await entry.click()
  await expect(page.getByRole('heading', { name: '帖子详情' })).toBeVisible()
  await expect(article.locator('p')).toHaveJSProperty('textContent', body)
  await page.setViewportSize({ width: 375, height: 812 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-published-mobile.png'), fullPage: true })
})

test('US-04 手机端拒绝空白，结果不明时保留输入且不自动重发', async ({ page }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await login(page)
  await page.getByRole('link', { name: '发帖' }).click()
  await page.getByLabel('校区', { exact: true }).selectOption({ label: '嘉定' })
  await page.getByLabel('标题', { exact: true }).fill('约自习')
  const body = page.getByLabel('正文', { exact: true })
  const publish = page.getByRole('button', { name: '发布帖子' })
  let writes = 0
  await page.route('**/api/v1/posts', async (route) => {
    writes++
    await route.fulfill({
      status: 500,
      json: { code: 'INTERNAL_ERROR', status: 500, message: '保存异常' },
    })
  })
  await body.fill('　 ')
  await publish.click()
  await expect(page.getByRole('alert')).toContainText('正文不能为空')
  expect(writes).toBe(0)
  await body.fill('明天在图书馆复习。')
  await publish.click()
  await expect(page.getByRole('alert')).toContainText('无法确认发布结果')
  await expect(body).toHaveValue('明天在图书馆复习。')
  await expect(page).toHaveURL(/\/posts\/new/)
  await expect(publish).toBeEnabled()
  expect(writes).toBe(1)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('post-recovery-mobile.png'), fullPage: true })
})
