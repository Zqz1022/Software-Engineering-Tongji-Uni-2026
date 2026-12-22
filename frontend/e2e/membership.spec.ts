import { expect, test, type Page } from '@playwright/test'
import type { Order, OrderInput } from '../src/api/client'

const orders = '/api/v1/membership/orders'

async function openVip(page: Page) {
  await page.goto('/login')
  await page.getByLabel('选择联调账号').selectOption('1001')
  await page.getByRole('button', { name: '进入论坛' }).click()
  await page.getByRole('link', { name: 'VIP', exact: true }).click()
  await expect(page.getByRole('radio', { name: /月度会员/ })).toBeChecked()
}

async function post(page: Page, path: string, data?: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  return page.request.post(path, { data, headers: { [csrf.headerName]: csrf.token } })
}

async function fits(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  )
}

test('US-22 支付宝下单只发送选择项，原单可重试，冲突及伪造价格被拒绝', async ({ page }, info) => {
  await openVip(page)
  const place = page.getByRole('button', { name: '创建订单' })
  await expect(place).toBeDisabled()
  await page.getByRole('radio', { name: /季度会员/ }).check()
  await page.getByRole('radio', { name: '支付宝' }).check()
  await expect(page.getByRole('complementary', { name: '订单确认' })).toContainText('¥27.00')
  await fits(page)
  await page.screenshot({ path: info.outputPath('vip-desktop.png'), fullPage: true })
  const response = page.waitForResponse(
    (res) => res.url().endsWith(orders) && res.request().method() === 'POST',
  )
  await place.click()
  const created = await response
  expect(created.status()).toBe(201)
  const input: OrderInput = created.request().postDataJSON()
  expect(input).toEqual({ planId: 2, channel: 'ALIPAY', clientRequestId: expect.any(String) })
  const order: Order = await created.json()
  expect(order.plan).toEqual({
    planId: 2,
    name: '季度会员',
    priceFen: 2700,
    currency: 'CNY',
    durationDays: 90,
  })
  expect(order.paymentStatus).toBe('PENDING')
  expect(order.grantStatus).toBe('NOT_GRANTED')
  await expect(page.getByRole('heading', { name: '订单已创建' })).toBeFocused()
  await expect(page.getByText(order.id)).toBeVisible()
  await expect(page.getByText('待支付 · 权益未发放')).toBeVisible()
  await page.screenshot({ path: info.outputPath('vip-receipt.png'), fullPage: true })

  const replay = await post(page, orders, input)
  expect(replay.status()).toBe(201)
  expect(await replay.json()).toEqual(order)
  const conflict = await post(page, orders, { ...input, channel: 'WECHAT_PAY' })
  expect(conflict.status()).toBe(409)
  expect(await conflict.json()).toMatchObject({ code: 'IDEMPOTENCY_CONFLICT' })
  expect((await post(page, orders, { ...input, priceFen: 1 })).status()).toBe(400)
  await page.getByRole('button', { name: '返回套餐' }).click()
  await expect(place).toBeDisabled()
})

test('US-22 手机微信订单的确认丢失后，刷新再重试取回同一单', async ({ page }, info) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await openVip(page)
  await page.getByRole('radio', { name: '微信支付' }).check()
  await fits(page)
  await expect(page.getByRole('button', { name: '创建订单' })).toBeInViewport({ ratio: 1 })
  await page.screenshot({ path: info.outputPath('vip-phone.png'), fullPage: true })
  let original: Order
  let input: OrderInput
  await page.route(
    '**' + orders,
    async (route) => {
      input = route.request().postDataJSON()
      const response = await route.fetch()
      expect(response.status()).toBe(201)
      original = await response.json()
      await route.abort('failed')
    },
    { times: 1 },
  )
  await page.getByRole('button', { name: '创建订单' }).click()
  await expect(page.getByRole('heading', { name: '订单结果待确认' })).toBeVisible()
  await page.reload()
  const retry = page.getByRole('button', { name: '重试原请求' })
  await expect(retry).toBeVisible()
  const response = page.waitForResponse((res) => res.url().endsWith(orders))
  await retry.click()
  const replay = await response
  expect(replay.status()).toBe(201)
  expect(replay.request().postDataJSON()).toEqual(input!)
  expect(await replay.json()).toEqual(original!)
  expect(original!.channel).toBe('WECHAT_PAY')
  await expect(page.getByText(original!.id)).toBeVisible()
  await fits(page)
  await page.screenshot({ path: info.outputPath('vip-phone-receipt.png'), fullPage: true })
})

test('US-22 创建订单前会话失效，返回登录页且不展示成功', async ({ page }) => {
  await openVip(page)
  await page.getByRole('radio', { name: '支付宝' }).check()
  expect((await post(page, '/api/v1/auth/logout')).status()).toBe(204)
  await page.getByRole('button', { name: '创建订单' }).click()
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: '订单已创建' })).toHaveCount(0)
})

test('US-22 极限套餐名称与金额适配窄屏，设备切换清除不可用的渠道', async ({ page }) => {
  // Catalog boundary fixtures only. No mock order or payment success.
  await page.route('**/api/v1/membership/plans', (route) =>
    route.fulfill({
      json: {
        items: [
          { id: 1, name: '月度会员', priceFen: 1, currency: 'CNY', durationDays: 1, enabled: true },
          {
            id: 2,
            name: '校园会员'.repeat(15),
            priceFen: 100000000,
            currency: 'CNY',
            durationDays: 3650,
            enabled: true,
          },
        ],
      },
    }),
  )
  await page.route('**/api/v1/membership/payment-options', (route) =>
    route.fulfill({
      json: {
        items: [
          { channel: 'ALIPAY', desktopEnabled: true, mobileEnabled: false },
          { channel: 'WECHAT_PAY', desktopEnabled: false, mobileEnabled: true },
        ],
      },
    }),
  )
  await openVip(page)
  await page.getByRole('radio', { name: /校园会员/ }).check()
  await page.getByRole('radio', { name: /支付宝/ }).check()
  await expect(page.getByRole('button', { name: '创建订单' })).toBeEnabled()
  for (const width of [768, 375, 320]) {
    await page.setViewportSize({ width, height: 812 })
    await fits(page)
  }
  await expect(page.getByRole('radio', { name: /支付宝/ })).toBeDisabled()
  await expect(page.getByRole('radio', { name: /微信支付/ })).toBeEnabled()
  await expect(page.getByRole('button', { name: '创建订单' })).toBeDisabled()
  await expect(page.getByRole('complementary', { name: '订单确认' })).toContainText('¥1000000.00')
})
