import { expect, test } from '@playwright/test'

test('avatar preview, cancel and save persist across refresh and login', async ({
  page,
}, testInfo) => {
  await page.goto('/login')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
  await page.goto('/account')
  await expect(page.getByLabel('选择头像')).toBeVisible()
  const before = await (await page.request.get('/api/v1/users/me/profile')).json()
  const png = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 200
    const context = canvas.getContext('2d')!
    context.fillStyle = '#1d5a7a'
    context.fillRect(0, 0, 200, 200)
    context.fillStyle = '#fff'
    context.font = 'bold 110px sans-serif'
    context.textAlign = 'center'
    context.fillText('同', 100, 140)
    return canvas.toDataURL('image/png').split(',')[1]!
  })
  const file = { name: 'campus.png', mimeType: 'image/png', buffer: Buffer.from(png, 'base64') }
  await page.getByLabel('选择头像').setInputFiles(file)
  await expect(page.getByAltText('账号头像', { exact: true })).toHaveAttribute('src', /^blob:/)
  expect(await (await page.request.get('/api/v1/users/me/profile')).json()).toEqual(before)
  await page.getByRole('button', { name: '取消选择' }).click()
  await expect(page.getByRole('button', { name: '保存头像' })).not.toBeVisible()
  await page.getByLabel('选择头像').setInputFiles(file)
  await page.getByRole('button', { name: '保存头像' }).click()
  await expect(page.getByText('头像已保存。', { exact: true })).toBeVisible()
  const saved = await (await page.request.get('/api/v1/users/me/profile')).json()
  expect(saved.avatarUrl).toMatch(/^\/api\/v1\/users\/1001\/avatar\?v=/)
  expect(saved.avatarUrl).not.toBe(before.avatarUrl)
  for (const alt of ['账号头像', '当前账号头像']) {
    await expect(page.getByAltText(alt, { exact: true })).toHaveAttribute('src', saved.avatarUrl)
    await expect
      .poll(() =>
        page
          .getByAltText(alt, { exact: true })
          .evaluate((img: HTMLImageElement) => img.naturalWidth),
      )
      .toBe(200)
  }
  await page.reload()
  await expect(page.getByAltText('当前账号头像')).toHaveAttribute('src', saved.avatarUrl)
  await page.screenshot({ path: testInfo.outputPath('avatar-desktop.png'), fullPage: true })
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '退出登录' }).click()
  await expect(page).toHaveURL(/\/login$/)
  expect((await page.request.get(saved.avatarUrl)).status()).toBe(401)
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
  await expect(page.getByAltText('当前账号头像')).toHaveAttribute('src', saved.avatarUrl)
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/account')
  await expect(page.getByAltText('账号头像', { exact: true })).toHaveAttribute(
    'src',
    saved.avatarUrl,
  )
  await page
    .getByLabel('选择头像')
    .setInputFiles({ name: 'bad.svg', mimeType: 'image/svg+xml', buffer: Buffer.from('<svg/>') })
  await expect(page.getByRole('alert')).toContainText('请选择 JPEG 或 PNG')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('avatar-mobile.png'), fullPage: true })
})
