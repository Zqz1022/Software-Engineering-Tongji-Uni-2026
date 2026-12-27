import { expect, test, type Page } from '@playwright/test'
import type { Checkout, MembershipView, Order, OrderInput } from '../src/api/client'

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

async function put(page: Page, path: string, data?: unknown) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  return page.request.put(path, { data, headers: { [csrf.headerName]: csrf.token } })
}

async function del(page: Page, path: string) {
  const csrf = await (await page.request.get('/api/v1/auth/csrf')).json()
  return page.request.delete(path, { headers: { [csrf.headerName]: csrf.token } })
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
  await expect(page.locator('.result').getByText(order.id)).toBeVisible()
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
  await expect(page.locator('.result').getByText(original!.id)).toBeVisible()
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

test('US-23 支付宝充值发起、回跳服务端核对、取消关单与手机适配', async ({ page }, info) => {
  await page.setViewportSize({ width: 1280, height: 720 })
  await openVip(page)
  const membership = async () => (await page.request.get('/api/v1/membership/me')).json()
  const before = await membership()
  const responseFor = (path: string) =>
    page.waitForResponse(
      (response) => response.url().endsWith(path) && response.request().method() === 'POST',
    )
  await page.getByRole('radio', { name: '支付宝' }).check()
  const creation = responseFor(orders)
  await page.getByRole('button', { name: '创建订单' }).click()
  const order: Order = await (await creation).json()
  const pay = page.getByRole('button', { name: '前往支付宝支付' })
  await expect(pay).toBeVisible()
  await fits(page)
  await page.screenshot({
    path: info.outputPath('us23-alipay-receipt-desktop.png'),
    fullPage: true,
  })
  const path = `${orders}/${order.id}`
  const card = page.getByRole('region', { name: '订单记录' })
  async function launch(clientType: 'DESKTOP' | 'MOBILE', method: string) {
    type Capture = { status: number; posted: unknown; result: Checkout }
    let resolveCheckout!: (capture: Capture) => void
    const checkout = new Promise<Capture>((resolve) => {
      resolveCheckout = resolve
    })
    await page.route(
      '**' + path + '/checkout',
      async (route) => {
        const posted = route.request().postDataJSON()
        const fetched = await route.fetch()
        const status = fetched.status()
        const result = (await fetched.json()) as Checkout
        await route.fulfill({ response: fetched })
        resolveCheckout({ status, posted, result })
      },
      { times: 1 },
    )
    const refresh = responseFor(path + '/refresh')
    await pay.click()
    const [{ status, posted, result }, checked] = await Promise.all([checkout, refresh])
    expect(status).toBe(200)
    expect(posted).toEqual({ clientType })
    expect(result).toMatchObject({
      orderId: order.id,
      mode: 'REDIRECT',
      expiresAt: order.expiresAt,
    })
    const url = new URL(result.url)
    expect(url.origin).toBe(new URL(page.url()).origin)
    expect(url.pathname).toBe('/vip/orders/' + order.id)
    expect(url.searchParams.get('method')).toBe(method)
    expect(url.searchParams.get('sign_type')).toBe('RSA2')
    expect(url.searchParams.get('sign')).toBeTruthy()
    expect(clientType === 'DESKTOP' ? [503] : [503, 429]).toContain(checked.status())
    await expect(page).toHaveURL(url.toString())
    await expect(card.getByRole('alert')).toContainText(/支付渠道暂时不可用|查询过于频繁/)
    await expect(card.locator('dl')).toContainText('待支付')
    await expect(card.locator('dl')).toContainText('未发放')
    await fits(page)
  }
  await launch('DESKTOP', 'alipay.trade.page.pay')
  await page.screenshot({ path: info.outputPath('us23-alipay-detail-desktop.png'), fullPage: true })
  for (const width of [320, 375]) {
    await page.setViewportSize({ width, height: 812 })
    await fits(page)
  }
  await page.screenshot({ path: info.outputPath('us23-alipay-detail-mobile.png'), fullPage: true })
  await launch('MOBILE', 'alipay.trade.wap.pay')
  async function create(channel: OrderInput['channel']): Promise<Order> {
    const response = await post(page, orders, {
      channel,
      planId: 1,
      clientRequestId: crypto.randomUUID(),
    })
    expect(response.status()).toBe(201)
    return response.json()
  }
  const unstarted = await create('ALIPAY')
  await page.goto('/vip/orders/' + unstarted.id)
  await card.getByRole('button', { name: '取消并关闭订单' }).click()
  await expect(card.locator('dl')).toContainText('已关闭')
  await expect(card.getByRole('status')).toContainText('原有会员权益保持不变')
  const closed = await post(page, orders + '/' + unstarted.id + '/checkout', {
    clientType: 'MOBILE',
  })
  expect(closed.status()).toBe(409)
  expect(await closed.json()).toMatchObject({ code: 'ORDER_NOT_PAYABLE' })
  expect(await membership()).toEqual(before)
})

test('US-24 微信支付桌面扫码、手机 H5 跳转核对与未支付关闭', async ({ page }, info) => {
  await page.setViewportSize({ width: 1280, height: 720 })
  await openVip(page)
  const membership = async () => (await page.request.get('/api/v1/membership/me')).json()
  const before = await membership()
  const responseFor = (path: string) =>
    page.waitForResponse(
      (response) => response.url().endsWith(path) && response.request().method() === 'POST',
    )
  await page.getByRole('radio', { name: '微信支付' }).check()
  const created = responseFor(orders)
  await page.getByRole('button', { name: '创建订单' }).click()
  const order: Order = await (await created).json()
  expect(order.channel).toBe('WECHAT_PAY')
  const path = orders + '/' + order.id
  const image = page.getByRole('img', { name: '微信支付二维码' })
  const card = page.getByRole('region', { name: '订单记录' })
  for (const file of ['us24-wechat-qr-desktop.png', 'us24-wechat-detail-desktop.png']) {
    if (file.includes('detail')) await page.goto('/vip/orders/' + order.id)
    const checkout = responseFor(path + '/checkout')
    await page.getByRole('button', { name: '微信扫码支付' }).click()
    const response = await checkout
    expect(response.request().postDataJSON()).toEqual({ clientType: 'DESKTOP' })
    expect(response.status()).toBe(200)
    expect(await response.json()).toMatchObject({
      orderId: order.id,
      mode: 'QR_CODE',
      url: expect.stringMatching(/^weixin:\/\//),
    })
    await expect(image).toBeVisible()
    await fits(page)
    await page.screenshot({ path: info.outputPath(file), fullPage: true })
  }
  const pay = page.getByRole('button', { name: '前往微信支付' })
  for (const width of [320, 375]) {
    await page.setViewportSize({ width, height: 812 })
    await expect(image).toBeHidden()
    await expect(pay).toBeVisible()
    await fits(page)
  }
  await page.screenshot({ path: info.outputPath('us24-wechat-detail-mobile.png'), fullPage: true })
  let capture: { posted: unknown; status: number; result: Checkout } | undefined
  await page.route(
    '**' + path + '/checkout',
    async (route) => {
      const fetched = await route.fetch()
      capture = {
        posted: route.request().postDataJSON(),
        status: fetched.status(),
        result: await fetched.json(),
      }
      await route.fulfill({ response: fetched })
    },
    { times: 1 },
  )
  const refresh = responseFor(path + '/refresh')
  const back = new URL('/vip/orders/' + order.id + '?from=wechat&mode=h5', page.url()).href
  await pay.click()
  expect([503, 429]).toContain((await refresh).status())
  expect(capture).toMatchObject({
    posted: { clientType: 'MOBILE' },
    status: 200,
    result: { orderId: order.id, mode: 'REDIRECT', url: back },
  })
  await expect(page).toHaveURL(back)
  await expect(card.getByRole('alert')).toContainText(/支付渠道暂时不可用|查询过于频繁/)
  await expect(card.locator('dl')).toContainText('待支付')
  await expect(card.locator('dl')).toContainText('未发放')
  await fits(page)
  const next = await post(page, orders, {
    planId: 1,
    channel: 'WECHAT_PAY',
    clientRequestId: crypto.randomUUID(),
  })
  expect(next.status()).toBe(201)
  const unstarted: Order = await next.json()
  await page.goto('/vip/orders/' + unstarted.id)
  await card.getByRole('button', { name: '取消并关闭订单' }).click()
  await expect(card.locator('dl')).toContainText('已关闭')
  const closed = await post(page, orders + '/' + unstarted.id + '/checkout', {
    clientType: 'MOBILE',
  })
  expect(closed.status()).toBe(409)
  expect(await closed.json()).toMatchObject({ code: 'ORDER_NOT_PAYABLE' })
  expect(await membership()).toEqual(before)
})

test('US-27 本人订单、会员总期限、刷新限流与跨账号隔离', async ({ page, browser }, info) => {
  await page.setViewportSize({ width: 1280, height: 720 })
  await openVip(page)
  const membership: MembershipView = await (await page.request.get('/api/v1/membership/me')).json()
  await page.getByRole('radio', { name: '支付宝' }).check()
  const creation = page.waitForResponse(
    (response) => response.url().endsWith(orders) && response.request().method() === 'POST',
  )
  await page.getByRole('button', { name: '创建订单' }).click()
  const response = await creation
  expect(response.status()).toBe(201)
  const order: Order = await response.json()
  const history = page.getByRole('region', { name: '我的充值订单' })
  const item = history.getByRole('listitem').filter({ hasText: order.id })
  const createdAt = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    dateStyle: 'medium',
    timeStyle: 'medium',
    hour12: false,
  }).format(new Date(order.createdAt))
  for (const text of ['月度会员', '支付宝', '¥10.00', '待支付', '未发放', createdAt])
    await expect(item).toContainText(text)
  await fits(page)
  await page.screenshot({ path: info.outputPath('us27-vip-orders.png'), fullPage: true })
  for (const width of [320, 375]) {
    await page.setViewportSize({ width, height: 812 })
    await fits(page)
  }
  await page.setViewportSize({ width: 1280, height: 720 })
  await item.getByRole('link', { name: '查看详情' }).click()
  const path = '/vip/orders/' + order.id
  await expect(page).toHaveURL(path)
  const card = page.getByRole('region', { name: '订单记录' })
  const summary = page.getByRole('region', { name: '当前会员总期限' })
  if (membership.expiresAt)
    await expect(summary.locator('time')).toHaveAttribute('datetime', membership.expiresAt)
  else await expect(summary).toContainText('普通账号')
  for (const text of [order.id, '支付宝', '¥10.00 CNY', '待支付', '未发放', createdAt, '北京时间'])
    await expect(card).toContainText(text)
  await fits(page)
  await page.screenshot({ path: info.outputPath('us27-order-detail-desktop.png'), fullPage: true })
  for (const width of [320, 375]) {
    await page.setViewportSize({ width, height: 812 })
    await fits(page)
  }
  await page.screenshot({ path: info.outputPath('us27-order-detail-mobile.png'), fullPage: true })
  const refresh = card.locator('button.refresh')
  for (const expected of [200, 429]) {
    const result = page.waitForResponse(
      (res) =>
        res.url().endsWith(orders + '/' + order.id + '/refresh') &&
        res.request().method() === 'POST',
    )
    await refresh.click()
    const response = await result
    expect(response.status()).toBe(expected)
    if (expected === 200) await expect(card.getByRole('status')).toContainText('仍为待支付')
    else {
      expect(await response.json()).toMatchObject({ code: 'RATE_LIMITED' })
      expect(Number(response.headers()['retry-after'])).toBeGreaterThan(0)
    }
  }
  await expect(refresh).toBeDisabled()
  await expect(refresh).toHaveText(/秒后可刷新/)
  await expect(card.getByRole('alert')).toContainText('查询过于频繁')
  await expect(card).toContainText(order.id)
  await expect(card).toContainText('待支付')
  await fits(page)
  const context = await browser.newContext()
  try {
    const other = await context.newPage()
    await other.goto('/login')
    await other.getByLabel('选择联调账号').selectOption('1004')
    await other.getByRole('button', { name: '进入论坛' }).click()
    await expect(other.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
    const denied = other.waitForResponse((res) => res.url().endsWith(orders + '/' + order.id))
    await other.goto(path)
    expect((await denied).status()).toBe(404)
    await expect(other.getByText('订单不存在或无权查看')).toBeVisible()
    expect((await other.request.get(orders + '?buyerId=1001')).status()).toBe(400)
  } finally {
    await context.close()
  }
})

test('US-25 有效 VIP 统一显示金色昵称并保存主页装扮，普通、管理身份与到期状态均受约束', async ({
  browser,
  page,
}, info) => {
  const decorationEndpoint = '/api/v1/membership/me/decoration'
  const adminContext = await browser.newContext()
  const adminPage = await adminContext.newPage()
  const modContext = await browser.newContext()
  const modPage = await modContext.newPage()
  let postId: number | undefined
  let original: MembershipView | undefined
  let originalDecorationCode: string | null = null
  let lastAdjustment: MembershipView | undefined
  let decorationTouched = false
  const future = new Date(Date.now() + 30 * 86_400_000)
  future.setMilliseconds(0)

  async function loginAs(target: Page, userId: number) {
    await target.goto('/login')
    await target.getByLabel('选择联调账号').selectOption(String(userId))
    await target.getByRole('button', { name: '进入论坛' }).click()
    await expect(target.getByRole('heading', { name: '广场', exact: true })).toBeVisible()
  }

  async function readMembership(): Promise<MembershipView> {
    const response = await page.request.get('/api/v1/membership/me')
    expect(response.status()).toBe(200)
    return response.json()
  }

  async function setVipFor1001(expiresAt: string | null, reason: string) {
    const updated = await put(adminPage, '/api/v1/admin/users/1001/membership', {
      expectedExpiresAt: lastAdjustment?.expiresAt ?? original?.expiresAt,
      expiresAt,
      reason,
    })
    expect(updated.status()).toBe(200)
    const membership: MembershipView = await updated.json()
    lastAdjustment = membership
    return membership
  }

  async function restoreMembership(snapshot: MembershipView) {
    if (snapshot.active) {
      await setVipFor1001(snapshot.expiresAt, 'US-25 恢复原会员期限')
    }
    try {
      if (!decorationTouched) return
      let current = await readMembership()
      if (!current.active) {
        current = await setVipFor1001(future.toISOString(), 'US-25 临时恢复会员以还原装扮')
      }
      if (current.decorationCode !== originalDecorationCode) {
        const restored = await put(page, decorationEndpoint, {
          decorationCode: originalDecorationCode,
        })
        expect(restored.status()).toBe(200)
      }
    } finally {
      if (
        snapshot.expiresAt === null
          ? lastAdjustment?.active
          : lastAdjustment?.expiresAt !== snapshot.expiresAt
      ) {
        await setVipFor1001(snapshot.expiresAt, 'US-25 还原测试前会员期限')
      }
    }
  }

  try {
    await loginAs(adminPage, 1005)
    await loginAs(modPage, 1002)
    await loginAs(page, 1001)
    original = await readMembership()
    originalDecorationCode = original.decorationCode
    if (original.active) await setVipFor1001(null, 'US-25 临时终止会员验证普通账号权限')

    // Non-VIP moderator and administrator cannot set exclusive decorations.
    for (const nonVip of [modPage, adminPage]) {
      const denied = await put(nonVip, decorationEndpoint, { decorationCode: 'tongji-gold' })
      expect(denied.status()).toBe(403)
      expect(await denied.json()).toMatchObject({ code: 'VIP_REQUIRED' })
    }

    // Ordinary user can browse built-in catalog on /vip, cannot save.
    await page.goto('/vip')
    await expect(page.getByRole('radio', { name: /月度会员/ })).toBeChecked()
    for (const label of ['嘉定星湖', '四平樱韵', '同济金辉', '梧桐秋叶']) {
      await expect(page.getByText(label, { exact: true })).toBeVisible()
    }
    await expect(page.getByRole('button', { name: '有效 VIP 可保存装扮' })).toBeDisabled()
    const ordinaryDenied = await put(page, decorationEndpoint, { decorationCode: 'tongji-gold' })
    expect(ordinaryDenied.status()).toBe(403)
    expect(await ordinaryDenied.json()).toMatchObject({ code: 'VIP_REQUIRED' })

    // Grant active VIP to 1001 via real administration endpoint.
    const granted = await setVipFor1001(future.toISOString(), 'US-25 浏览器验收临时开通 VIP')
    if (!original.active) originalDecorationCode = granted.decorationCode
    decorationTouched = true
    if (granted.decorationCode === 'tongji-gold') {
      expect((await put(page, decorationEndpoint, { decorationCode: null })).status()).toBe(200)
    }

    await page.reload()
    await expect(page.getByText('VIP 有效至')).toBeVisible()
    await page.locator('.decor-card', { hasText: '同济金辉' }).click()
    const saveBtn = page.getByRole('button', { name: '保存装扮' })
    await expect(saveBtn).toBeEnabled()
    await saveBtn.click()
    await expect(page.getByText('已保存主页装扮「同济金辉」')).toBeVisible()
    await fits(page)
    await page.screenshot({ path: info.outputPath('us25-vip-decorations.png'), fullPage: true })

    // Invalid codes, arbitrary markup/CSS, and unknown codes are rejected by the server.
    expect(
      (await put(page, decorationEndpoint, { decorationCode: 'unknown-theme' })).status(),
    ).toBe(404)
    expect(
      (
        await put(page, decorationEndpoint, { decorationCode: '<style>body{color:red}</style>' })
      ).status(),
    ).toBe(400)
    expect(
      (
        await put(page, decorationEndpoint, { decorationCode: 'tongji-gold', active: true })
      ).status(),
    ).toBe(400)

    // Reload /vip and jump to personal homepage to verify persistence and static banner rendering.
    await page.reload()
    await expect(page.getByText('当前生效装扮：同济金辉')).toBeVisible()
    await page.getByRole('link', { name: '查看我的主页' }).click()
    await expect(page).toHaveURL(/\/users\/1001$/)
    await expect(page.locator('section.public-profile')).toHaveAttribute(
      'data-decoration',
      'tongji-gold',
    )
    await expect(page.locator('h1.gold')).toHaveText('开发用户一')
    await expect(page.getByText('VIP 主页装扮 · 同济金辉')).toBeVisible()
    const bannerLoaded = await page
      .locator('.profile-banner img')
      .evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)
    expect(bannerLoaded).toBe(true)
    await fits(page)
    await page.screenshot({ path: info.outputPath('us25-profile-desktop.png'), fullPage: true })

    // Verify phone viewport layout with decoration banner.
    await page.setViewportSize({ width: 375, height: 812 })
    await fits(page)
    await page.screenshot({ path: info.outputPath('us25-profile-mobile.png'), fullPage: true })
    await page.setViewportSize({ width: 1280, height: 720 })

    // Verify unified gold nickname on forum post list, post detail, and comment.
    const createdPost = await post(page, '/api/v1/posts', {
      title: 'US-25 金色昵称展示核对',
      body: '用于验证帖子、评论与个人主页金色昵称一致。',
      boardId: 1,
      campus: 'SIPING',
    })
    expect(createdPost.status()).toBe(201)
    postId = (await createdPost.json()).id
    const createdComment = await post(page, `/api/v1/posts/${postId}/comments`, {
      body: 'VIP 评论金名核对',
    })
    expect(createdComment.status()).toBe(201)

    await page.goto(`/posts/${postId}`)
    await expect(page.locator('article.detail .byline .gold')).toHaveText('开发用户一')
    await expect(page.locator('#comments .byline .gold')).toHaveText('开发用户一')
    await page.screenshot({ path: info.outputPath('us25-post-gold-name.png'), fullPage: true })

    // Clear decoration while still VIP: banner disappears, gold name remains.
    await page.goto('/vip')
    await page.getByRole('button', { name: '恢复默认主页' }).click()
    await expect(page.getByText('已清除主页装扮')).toBeVisible()
    await page.goto('/users/1001')
    await expect(page.locator('.profile-banner')).toHaveCount(0)
    await expect(page.locator('h1.gold')).toHaveText('开发用户一')

    // Re-apply siping-sakura, then terminate VIP via admin: both gold name and decoration stop.
    await page.goto('/vip')
    await page.locator('.decor-card', { hasText: '四平樱韵' }).click()
    await page.getByRole('button', { name: '保存装扮' }).click()
    await expect(page.getByText('已保存主页装扮「四平樱韵」')).toBeVisible()

    await setVipFor1001(null, 'US-25 浏览器验收终止 VIP 验证停用')
    await page.goto('/users/1001')
    await expect(page.locator('.profile-banner')).toHaveCount(0)
    await expect(page.locator('h1.gold')).toHaveCount(0)
    await expect(page.getByRole('heading', { name: '开发用户一' })).toBeVisible()

    // Ordinary/expired user can still clear stored decoration and manage own post.
    expect((await put(page, decorationEndpoint, { decorationCode: null })).status()).toBe(200)
    decorationTouched = originalDecorationCode !== null
    await page.goto(`/posts/${postId}`)
    await expect(page.locator('article.detail .byline .gold')).toHaveCount(0)
    await expect(page.locator('#comments .byline .gold')).toHaveCount(0)
  } finally {
    if (postId) await del(page, `/api/v1/posts/${postId}`).catch(() => {})
    try {
      if (original && lastAdjustment) await restoreMembership(original)
    } finally {
      await Promise.all([adminContext.close(), modContext.close()])
    }
  }
})
