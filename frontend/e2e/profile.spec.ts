import { expect, test } from '@playwright/test'

test('US-02 saves nickname and campus through the avatar menu and persists after reload and login', async ({
  page,
}, testInfo) => {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption('1002')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '编辑账号' }).click()
  await expect(page.getByLabel('昵称')).toBeVisible()
  await page.getByLabel('昵称').fill('  嘉定同学😀  ')
  await page.getByLabel('校区', { exact: true }).selectOption('JIADING')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page.getByRole('status')).toHaveText('资料已保存。')
  await expect(page.locator('.account-name')).toHaveText('嘉定同学😀')
  await page.reload()
  await expect(page.getByLabel('昵称')).toHaveValue('嘉定同学😀')
  await expect(page.getByLabel('校区', { exact: true })).toHaveValue('JIADING')
  await page.screenshot({ path: testInfo.outputPath('profile-desktop.png'), fullPage: true })
  await page.getByRole('button', { name: '账号菜单' }).click()
  await page.getByRole('menuitem', { name: '退出登录' }).click()
  await page.getByLabel('选择联调账号').selectOption('1002')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
  await page.goto('/account')
  await expect(page.getByLabel('昵称')).toHaveValue('嘉定同学😀')
  await expect(page.getByLabel('校区', { exact: true })).toHaveValue('JIADING')
})

test('US-02 validates on mobile and cannot update another account or protected fields', async ({
  page,
}, testInfo) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption('1003')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
  await page.goto('/account')
  await page.getByLabel('昵称').fill('😀')
  await page.getByRole('button', { name: '保存资料' }).click()
  await expect(page.getByRole('alert')).toContainText('昵称需为 2—40 个字符')
  const original = await (await page.request.get('/api/v1/users/me/profile')).json()
  const other = await (await page.request.get('/api/v1/users/1004/profile')).json()
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  const input = { displayName: '不能写入', campus: 'JIADING' }
  const forged = await page.request.patch('/api/v1/users/me/profile', {
    headers: { [csrf.headerName]: csrf.token },
    data: { ...input, userId: 1004, administrator: true },
  })
  expect(forged.status()).toBe(400)
  expect((await page.request.patch('/api/v1/users/me/profile', { data: input })).status()).toBe(403)
  expect(await (await page.request.get('/api/v1/users/me/profile')).json()).toEqual(original)
  expect(await (await page.request.get('/api/v1/users/1004/profile')).json()).toEqual(other)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  )
  await page.screenshot({ path: testInfo.outputPath('profile-mobile.png'), fullPage: true })
})
