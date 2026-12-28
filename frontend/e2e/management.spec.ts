import { expect, test, type Page } from '@playwright/test'

async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(new RegExp('/$'))
}

test('ordinary users cannot enter either workspace, including by direct URL', async ({ page }) => {
  await login(page, 1004)
  await page.getByRole('button', { name: '账号菜单' }).click()
  await expect(page.getByRole('menuitem', { name: '版主工作台' })).toHaveCount(0)
  await expect(page.getByRole('menuitem', { name: '管理后台' })).toHaveCount(0)
  for (const path of [
    '/moderation',
    '/moderation/reports/POST/1',
    '/moderation/actions',
    '/moderation/content/POST/1',
    '/admin',
  ]) {
    await page.goto(path)
    await expect(page).toHaveURL(new RegExp('/forbidden$'))
    await expect(page.getByRole('heading', { name: '无权访问' })).toBeVisible()
    await expect(page.locator('.management-layout')).toHaveCount(0)
  }
  expect((await page.request.get('/api/v1/moderation/reports')).status()).toBe(403)
})

test('moderator switches workspace without reconnecting chat, then logs out', async ({
  page,
}, info) => {
  let connections = 0
  page.on('websocket', (socket) => {
    // Ignore Vite's development connection; only count the application's chat socket.
    if (new URL(socket.url()).pathname === '/api/v1/chat/events') connections++
  })
  await login(page, 1002)
  await expect.poll(() => connections).toBe(1)
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '版主工作台' }).click()
  await expect(page.getByRole('navigation', { name: '管理导航' })).toBeVisible()
  await expect(page.getByRole('navigation', { name: '主要导航' })).toHaveCount(0)
  await expect(page.getByRole('region', { name: '管理范围' })).toContainText('学习交流')
  await expect(page.getByRole('link', { name: '管理概览' })).toHaveCount(0)
  await page.screenshot({ path: info.outputPath('moderator-desktop.png'), fullPage: true })
  await page.getByRole('link', { name: '返回论坛', exact: true }).click()
  await expect(page.getByRole('navigation', { name: '主要导航' })).toBeVisible()
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '版主工作台' }).click()
  await expect(page.getByRole('heading', { name: '举报管理', exact: true })).toBeVisible()
  expect(connections).toBe(1)
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(page.getByRole('link', { name: '返回论坛', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('moderator-mobile.png'), fullPage: true })
  await page.goto('/admin')
  await expect(page).toHaveURL(new RegExp('/forbidden$'))
  await page.goto('/moderation')
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '退出登录' }).click()
  await expect(page).toHaveURL(new RegExp('/login$'))
  await page.goBack()
  await expect(page).toHaveURL(new RegExp('/login$'))
  await page.goto('/moderation')
  await expect(page).toHaveURL(new RegExp('/login$'))
})

test('administrator overview and revoked-access navigation (permission response fixture)', async ({
  page,
}, info) => {
  // UI-only administrator fixture; it never grants backend privileges or changes dev accounts.
  let administrator = true
  await page.route('**/api/v1/auth/permissions', (route) =>
    route.fulfill({
      json: {
        administrator,
        moderatedBoardIds: [1],
      },
    }),
  )
  await login(page, 1002)
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '管理后台' }).click()
  await expect(page.getByRole('heading', { name: '管理概览' })).toBeVisible()
  await expect(page.locator('.management-content a[href="/admin/membership/plans"]')).toBeVisible()
  await expect(page.locator('.management-content a[href="/admin/membership/orders"]')).toBeVisible()
  await expect(page.locator('.upcoming-tools')).toHaveCount(0)
  await page.screenshot({ path: info.outputPath('admin-desktop.png'), fullPage: true })
  await page
    .getByRole('navigation', { name: '管理导航' })
    .getByRole('link', { name: '公开举报' })
    .click()
  await expect(page.getByRole('heading', { name: '举报管理', exact: true })).toBeVisible()
  await expect(page.locator('.management-header')).toContainText('管理后台')
  await page.getByRole('link', { name: '管理概览', exact: true }).click()
  await expect(page.getByRole('heading', { name: '管理概览', exact: true })).toBeVisible()
  await expect(page.locator('.management-header')).toHaveCount(1)
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('admin-mobile.png'), fullPage: true })
  administrator = false
  await page.reload()
  await expect(page).toHaveURL(new RegExp('/forbidden$'))
  await expect(page.locator('.management-layout')).toHaveCount(0)
})
