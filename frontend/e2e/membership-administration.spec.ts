import { expect, test, type Page } from '@playwright/test'
async function login(page: Page, id: number) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption(String(id))
  await page.getByRole('button', { name: '进入论坛' }).click()
  await expect(page).toHaveURL(/\/$/)
}
async function write(page: Page, path: string, data: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  return page.request.post('/api/v1' + path, { data, headers: { [csrf.headerName]: csrf.token } })
}
test('administrator maintains offers in place and looks up immutable buyer orders', async ({
  page,
  browser,
}, info) => {
  await login(page, 1005)
  await page.goto('/admin')
  await page
    .getByRole('navigation', { name: '管理导航' })
    .getByRole('link', { name: 'VIP 套餐', exact: true })
    .click()
  await page.getByRole('button', { name: '创建套餐', exact: true }).click()
  const name = '浏览器套餐 ' + Date.now()
  await page.getByLabel('套餐名称').fill(name)
  await page.getByLabel('价格（元）', { exact: true }).fill('12.34')
  await page.getByLabel('有效时长（天）', { exact: true }).fill('45')
  await page.getByLabel('上架套餐').check()
  await page.getByLabel('操作理由').fill('创建验收套餐 ' + name)
  await page.getByRole('button', { name: '确认保存' }).click()
  const card = page
    .locator('.admin-card')
    .filter({ has: page.getByRole('heading', { name, exact: true }) })
  await expect(card).toContainText('已上架')
  const plan = (await (await page.request.get('/api/v1/admin/membership/plans')).json()).items.find(
    (p: { name: string }) => p.name === name,
  )
  const buyerContext = await browser.newContext(),
    buyer = await buyerContext.newPage()
  try {
    await login(buyer, 1001)
    // Use the configured test payment channel; no external money or credentials.
    const options = (await (await buyer.request.get('/api/v1/membership/payment-options')).json())
      .items
    const channel = options.find((o: { desktopEnabled: boolean }) => o.desktopEnabled)?.channel
    expect(channel).toBeTruthy()
    const result = await write(buyer, '/membership/orders', {
      planId: plan.id,
      channel,
      clientRequestId: crypto.randomUUID(),
    })
    expect(result.status()).toBe(201)
    const order = await result.json()
    await card.getByRole('button', { name: '编辑套餐' }).click()
    await expect(card.locator('.admin-editor')).toBeVisible()
    await page.getByLabel('价格（元）', { exact: true }).fill('25.00')
    await page.getByLabel('有效时长（天）', { exact: true }).fill('90')
    await page.getByLabel('上架套餐').uncheck()
    await page.getByLabel('操作理由').fill('调价并下架 ' + name)
    await page.getByRole('button', { name: '确认保存' }).click()
    await expect(card).toContainText('已下架')
    await expect(card).toContainText('25.00')
    const publicPlans = await (await buyer.request.get('/api/v1/membership/plans')).json()
    expect(publicPlans.items.some((p: { id: number }) => p.id === plan.id)).toBe(false)
    expect(
      (await (await buyer.request.get('/api/v1/membership/orders/' + order.id)).json()).plan
        .priceFen,
    ).toBe(1234)
    expect((await buyer.request.get('/api/v1/admin/membership/orders')).status()).toBe(403)
    await page.goto('/admin/users?keyword=开发用户一')
    await page.getByRole('link', { name: '查看充值订单', exact: true }).click()
    await expect(page).toHaveURL(/buyerId=1001/)
    await page.getByLabel('订单号', { exact: true }).fill(order.id)
    await page.getByRole('button', { name: '筛选', exact: true }).click()
    const orderCard = page.locator('.admin-card').filter({ hasText: order.id })
    await expect(orderCard).toContainText('12.34')
    await expect(orderCard).toContainText('45 天')
    await expect(orderCard).toContainText('待支付')
    await orderCard.getByText('查看订单详情', { exact: true }).click()
    await expect(orderCard).toContainText('尚未发放')
    await expect(page.locator('.admin-pagination')).toContainText('共 1 页')
    const input = await page.getByLabel('订单号', { exact: true }).boundingBox()
    const filter = await page.getByRole('button', { name: '筛选', exact: true }).boundingBox()
    expect(Math.abs(input!.y - filter!.y)).toBeLessThanOrEqual(1)
    expect(Math.abs(input!.height - filter!.height)).toBeLessThanOrEqual(1)
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath('admin-orders-desktop.png'), fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 })
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await orderCard.scrollIntoViewIfNeeded()
    await expect(page.locator('.management-layout')).toHaveCount(1)
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath('admin-orders-mobile.png'), fullPage: true })
    await page.goto('/admin/membership/plans')
    await card.getByRole('button', { name: '编辑套餐' }).click()
    await card.scrollIntoViewIfNeeded()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath('admin-plan-mobile.png'), fullPage: true })
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await card.getByRole('button', { name: '删除套餐', exact: true }).click()
    await expect(card.locator('.admin-editor')).toBeVisible()
    await expect(card.getByRole('button', { name: '确认删除', exact: true })).toBeDisabled()
    await card.getByLabel('删除理由', { exact: true }).fill('清理测试套餐 ' + name)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.evaluate(() => window.scrollTo(0, 0))
    await page.screenshot({ path: info.outputPath('delete-plan-mobile.png'), fullPage: true })
    await card.getByRole('button', { name: '确认删除', exact: true }).click()
    await expect(card).toHaveCount(0)
    const adminPlans = await (await page.request.get('/api/v1/admin/membership/plans')).json()
    expect(adminPlans.items.some((p: { id: number }) => p.id === plan.id)).toBe(false)
    const history = await (
      await page.request.get('/api/v1/admin/membership/orders?orderId=' + order.id)
    ).json()
    expect(history.items[0].plan.priceFen).toBe(1234)
    expect(
      (await (await buyer.request.get('/api/v1/membership/orders/' + order.id)).json()).plan
        .priceFen,
    ).toBe(1234)
    await page.goto('/admin/audit?targetType=PLAN&reportRelated=false')
    const event = page.locator('.admin-card').filter({ hasText: '调价并下架 ' + name })
    await expect(event.getByRole('heading', { name: '更新 VIP 套餐' })).toBeVisible()
    await expect(
      page
        .locator('.admin-card')
        .filter({ hasText: '清理测试套餐 ' + name })
        .getByRole('heading', { name: '删除 VIP 套餐' }),
    ).toBeVisible()
  } finally {
    await buyerContext.close()
  }
})
