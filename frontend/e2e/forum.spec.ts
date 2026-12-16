import { expect, test, type Page } from '@playwright/test'
import type { Board, PostPage } from '../src/api/client'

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
