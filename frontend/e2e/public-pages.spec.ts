import { expect, test } from '@playwright/test'

test('公开说明不依赖账号或后端，展示本地截图与联系渠道', async ({ page }, info) => {
  await page.setViewportSize({ width: 1440, height: 1000 })
  const apiRequests: string[] = []
  await page.route('**/api/v1/**', (route) => {
    apiRequests.push(route.request().url())
    return route.abort()
  })
  for (const [path, title] of [
    ['/about', '相聚校园，让交流发生。'],
    ['/terms', '用户协议'],
    ['/privacy', '隐私说明'],
  ]) {
    await page.goto(path)
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(title)
    await page.reload()
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(title)
    await expect(
      page.getByRole('navigation', { name: '网站信息' }).getByRole('link', { name: '联系项目组' }),
    ).toHaveAttribute(
      'href',
      'https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues',
    )
  }
  await page.goto('/about')
  for (const image of await page.locator('main img').all()) {
    await image.scrollIntoViewIfNeeded()
    await expect
      .poll(() => image.evaluate((element: HTMLImageElement) => element.naturalWidth))
      .toBeGreaterThan(0)
  }
  expect(apiRequests).toEqual([])
  await page.evaluate(() => window.scrollTo(0, 0))
  await page.screenshot({ path: info.outputPath('about-desktop.png'), fullPage: true })
})

test('登录页可阅读介绍和协议，业务与管理路由仍要求登录', async ({ page }) => {
  await page.route('**/api/v1/**', (route) =>
    route.fulfill({
      status: route.request().url().endsWith('/auth/options') ? 200 : 401,
      contentType: 'application/json',
      body: JSON.stringify(
        route.request().url().endsWith('/auth/options')
          ? { devLoginEnabled: false, emailVerificationEnabled: false }
          : { code: 'UNAUTHENTICATED', message: '请先登录', status: 401 },
      ),
    }),
  )
  await page.goto('/login')
  await expect(page.getByLabel('选择联调账号')).toHaveCount(0)
  await page.getByRole('link', { name: '了解项目，看看论坛的样子 →' }).click()
  await expect(page).toHaveURL(new RegExp('/about$'))
  await page
    .getByRole('navigation', { name: '网站信息' })
    .getByRole('link', { name: '用户协议' })
    .click()
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('用户协议')
  await page.getByRole('link', { name: '继续阅读隐私说明 →' }).click()
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('隐私说明')
  for (const path of ['/', '/chat', '/vip', '/account', '/admin', '/moderation']) {
    await page.goto(path)
    await expect(page).toHaveURL(new RegExp('/login$'))
  }
})

test('公开页面与登录页适配手机，图片可打开完整版本', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.route('**/api/v1/**', (route) =>
    route.fulfill({
      contentType: 'application/json',
      body: JSON.stringify({ devLoginEnabled: false, emailVerificationEnabled: false }),
    }),
  )
  for (const path of ['/about', '/terms', '/privacy', '/login', '/forgot-password']) {
    await page.goto(path)
    await expect(page.getByRole('navigation', { name: '网站信息' })).toBeAttached()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    for (const image of await page.locator('main img').all()) {
      await image.scrollIntoViewIfNeeded()
      await expect
        .poll(() => image.evaluate((element: HTMLImageElement) => element.naturalWidth))
        .toBeGreaterThan(0)
    }
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath(path.slice(1) + '-mobile.png'), fullPage: true })
  }
  await page.goto('/about')
  const popup = page.waitForEvent('popup')
  await page.getByRole('link', { name: '查看广场界面大图' }).click()
  const imagePage = await popup
  await imagePage.waitForLoadState()
  expect(new URL(imagePage.url()).pathname).toBe('/previews/forum.jpg')
  await imagePage.close()
})
