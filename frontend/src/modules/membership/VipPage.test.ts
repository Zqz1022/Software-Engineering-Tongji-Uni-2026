import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, type MembershipView, type Order, type Plan } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { pendingOrder as order } from './orderFixtures'
import { checkoutNavigator } from './checkoutRedirect'
import VipPage from './VipPage.vue'

const push = vi.fn()
vi.mock('vue-router', () => ({ useRouter: () => ({ replace: vi.fn(), push }) }))

const plans: Plan[] = [
  { id: 1, name: '月度会员', priceFen: 1000, currency: 'CNY', durationDays: 30, enabled: true },
  { id: 9, name: '假期套餐', priceFen: 1, currency: 'CNY', durationDays: 7, enabled: true },
]
const options = {
  items: [
    { channel: 'ALIPAY' as const, desktopEnabled: true, mobileEnabled: false },
    { channel: 'WECHAT_PAY' as const, desktopEnabled: false, mobileEnabled: true },
  ],
}

let wrapper: ReturnType<typeof mount>
let screen: EventTarget

beforeEach(() => {
  vi.clearAllMocks()
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '同学甲', status: 'ACTIVE' }
  vi.spyOn(api, 'listOrders').mockResolvedValue({ items: [], page: 1, size: 10, total: 0 })
  vi.spyOn(api, 'listPlans').mockResolvedValue({ items: plans })
  vi.spyOn(api, 'getMyMembership').mockResolvedValue({
    active: false,
    expiresAt: null,
    goldName: false,
    decorationCode: null,
  })
  vi.spyOn(api, 'listDecorations').mockResolvedValue({ items: [] })
  vi.spyOn(api, 'listPaymentOptions').mockResolvedValue(options)
  vi.spyOn(api, 'createOrder').mockResolvedValue(order)
  screen = Object.assign(new EventTarget(), { matches: false })
  vi.stubGlobal('matchMedia', () => screen)
})
afterEach(() => {
  wrapper.unmount()
  sessionStorage.clear()
  vi.unstubAllGlobals()
})

async function open() {
  wrapper = mount(VipPage, {
    global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } },
  })
  await flushPromises()
}
async function submit() {
  await wrapper.get('input[value="ALIPAY"]').setValue()
  await wrapper.get('form').trigger('submit')
  await flushPromises()
}

it('US-25 ignores an older focus read after a decoration save', async () => {
  const previous = {
    active: true,
    goldName: true,
    expiresAt: '2090-01-01T00:00:00Z',
    decorationCode: 'jiading-lake',
  }
  const saved = { ...previous, expiresAt: '2090-02-01T00:00:00Z', decorationCode: 'tongji-gold' }
  const session = useSessionStore()
  session.profile = {
    id: 1001,
    displayName: '同学甲',
    avatarUrl: null,
    campus: 'SIPING',
    membership: previous,
  }
  vi.mocked(api.getMyMembership).mockResolvedValueOnce(previous)
  vi.mocked(api.listDecorations).mockResolvedValueOnce({
    items: [
      {
        code: 'jiading-lake',
        name: '嘉定星湖',
        previewPath: '/decorations/jiading-lake.svg',
        vipOnly: true,
      },
      {
        code: 'tongji-gold',
        name: '同济金辉',
        previewPath: '/decorations/tongji-gold.svg',
        vipOnly: true,
      },
    ],
  })
  vi.spyOn(api, 'setMyDecoration').mockResolvedValue(saved)
  await open()
  await wrapper.get('input[value="tongji-gold"]').setValue()
  let finish!: (value: MembershipView) => void
  vi.mocked(api.getMyMembership).mockReturnValueOnce(
    new Promise((resolve) => {
      finish = resolve
    }),
  )
  window.dispatchEvent(new Event('focus'))
  expect(api.getMyMembership).toHaveBeenCalledTimes(2)
  await wrapper.get('.decor-actions .primary').trigger('click')
  await flushPromises()
  expect(session.profile?.membership).toEqual(saved)
  finish(previous)
  await flushPromises()
  expect(wrapper.get('time').attributes('datetime')).toBe(saved.expiresAt)
  expect(wrapper.get('.decorations-head').text()).toContain('当前生效装扮：同济金辉')
  expect(session.profile?.membership).toEqual(saved)
})

describe('US-23 支付宝订单回执', () => {
  it.each(['DESKTOP', 'MOBILE'] as const)(
    'checks out the same receipt on %s',
    async (clientType) => {
      const go = vi.spyOn(checkoutNavigator, 'go').mockImplementation(() => {})
      const url = 'https://openapi.alipay.com/gateway.do?sign=example'
      vi.spyOn(api, 'checkoutOrder').mockResolvedValue({
        orderId: order.id,
        mode: 'REDIRECT',
        url,
        expiresAt: order.expiresAt,
      })
      await open()
      await submit()
      if (clientType === 'MOBILE')
        screen.dispatchEvent(Object.assign(new Event('change'), { matches: true }))
      const pay = wrapper.get('.receipt-actions .primary')
      expect(pay.text()).toBe('前往支付宝支付')
      await pay.trigger('click')
      await flushPromises()
      expect(api.checkoutOrder).toHaveBeenCalledWith(order.id, { clientType })
      expect(go).toHaveBeenCalledWith(url)
      expect(api.createOrder).toHaveBeenCalledTimes(1)
    },
  )

  it.each([
    [409, 'ORDER_NOT_PAYABLE', '刷新'],
    [503, 'FEATURE_UNAVAILABLE', '暂未开放'],
    [503, 'PROVIDER_UNAVAILABLE', '稍后重试'],
  ] as const)('preserves the receipt on %s %s', async (status, code, hint) => {
    vi.spyOn(api, 'checkoutOrder').mockRejectedValue(new ApiError(status, code, ''))
    await open()
    await submit()
    await wrapper.get('.receipt-actions .primary').trigger('click')
    await flushPromises()
    expect(wrapper.get('.result [role=alert]').text()).toContain(hint)
    expect(wrapper.get('.result').text()).toContain(order.id)
    expect(api.createOrder).toHaveBeenCalledTimes(1)
    await wrapper.get('.receipt-actions .secondary').trigger('click')
    await flushPromises()
    expect(wrapper.find('[role=alert]').exists()).toBe(false)
  })
})

describe('US-24 微信支付订单回执', () => {
  it.each(['DESKTOP', 'MOBILE'] as const)(
    'opens the appropriate payment mode for %s',
    async (clientType) => {
      const desktop = clientType === 'DESKTOP'
      const go = vi.spyOn(checkoutNavigator, 'go').mockImplementation(() => {})
      const url = desktop ? 'weixin://wxpay/bizpayurl?pr=test' : 'https://pay.example.org/h5'
      vi.mocked(api.listPaymentOptions).mockResolvedValueOnce({
        items: [{ channel: 'WECHAT_PAY', desktopEnabled: true, mobileEnabled: true }],
      })
      vi.mocked(api.createOrder).mockResolvedValueOnce({ ...order, channel: 'WECHAT_PAY' })
      vi.spyOn(api, 'checkoutOrder').mockResolvedValue({
        orderId: order.id,
        expiresAt: order.expiresAt,
        mode: desktop ? 'QR_CODE' : 'REDIRECT',
        url,
      })
      Object.assign(screen, { matches: !desktop })
      await open()
      await wrapper.get('input[value="WECHAT_PAY"]').setValue()
      await wrapper.get('form').trigger('submit')
      await flushPromises()
      const pay = wrapper.get('.receipt-actions .primary')
      expect(pay.text()).toBe(desktop ? '微信扫码支付' : '前往微信支付')
      await pay.trigger('click')
      await flushPromises()
      if (desktop) {
        expect(wrapper.find('svg[role="img"][aria-label="微信支付二维码"]').exists()).toBe(true)
        expect(wrapper.get('.wechat-qr code').text()).toBe(url)
        expect(go).not.toHaveBeenCalled()
        await wrapper.get('.qr-actions button:first-child').trigger('click')
        expect(push).toHaveBeenCalledWith(`/vip/orders/${order.id}?from=wechat`)
        await wrapper.get('.qr-actions button:last-child').trigger('click')
        expect(wrapper.find('.wechat-qr').exists()).toBe(false)
      } else expect(go).toHaveBeenCalledWith(url)
      expect(api.checkoutOrder).toHaveBeenCalledWith(order.id, { clientType })
    },
  )
})

describe('US-22 VIP 套餐与下单', () => {
  it('updates exact cent prices and disables unavailable channels after a viewport change', async () => {
    await open()
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
    expect(wrapper.get('input[value="WECHAT_PAY"]').attributes('disabled')).toBeDefined()
    await wrapper.get('input[value="9"]').setValue()
    expect(wrapper.get('aside').text()).toContain('¥0.01')
    await wrapper.get('input[value="ALIPAY"]').setValue()
    screen.dispatchEvent(Object.assign(new Event('change'), { matches: true }))
    await flushPromises()
    expect(wrapper.get('input[value="ALIPAY"]').attributes('disabled')).toBeDefined()
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
    await wrapper.get('form').trigger('submit')
    expect(api.createOrder).not.toHaveBeenCalled()
    await wrapper.get('input[value="WECHAT_PAY"]').setValue()
    await wrapper.get('form').trigger('submit')
    expect(api.createOrder).toHaveBeenCalledWith({
      planId: 9,
      channel: 'WECHAT_PAY',
      clientRequestId: expect.any(String),
    })
  })

  it('locks the form until the server responds, then shows its snapshot and Beijing time', async () => {
    let finish!: (result: Order) => void
    vi.mocked(api.createOrder).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    await open()
    await submit()
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
    await wrapper.get('form').trigger('submit')
    expect(api.createOrder).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).not.toContain('订单已创建')
    finish(order)
    await flushPromises()
    expect(wrapper.get('.detail-link').attributes('to')).toBe('/vip/orders/' + order.id)
    expect(api.listOrders).toHaveBeenCalledTimes(2)
    expect(api.listOrders).toHaveBeenLastCalledWith(1, 10)
    for (const text of [
      order.id,
      '下单时的套餐',
      '31 天',
      '¥12.34',
      '待支付',
      '权益未发放',
      '00:30:00',
    ]) {
      expect(wrapper.text()).toContain(text)
    }
    expect(sessionStorage.length).toBe(0)
    await wrapper.get('.receipt-actions .secondary').trigger('click')
    await flushPromises()
    await submit()
    const calls = vi.mocked(api.createOrder).mock.calls
    expect(calls[0][0].clientRequestId).not.toBe(calls[1][0].clientRequestId)
  })

  it('keeps an uncertain request across reloads and only retries on explicit confirmation', async () => {
    vi.mocked(api.createOrder).mockRejectedValueOnce(
      new ApiError(500, 'INTERNAL_ERROR', '暂时失败'),
    )
    await open()
    await submit()
    expect(wrapper.text()).toContain('订单结果待确认')
    wrapper.unmount()
    await open()
    expect(api.createOrder).toHaveBeenCalledTimes(1)
    await wrapper.get('.primary').trigger('click')
    await flushPromises()
    const calls = vi.mocked(api.createOrder).mock.calls
    expect(calls[1]).toEqual(calls[0])
    expect(wrapper.text()).toContain(order.id)
    expect(sessionStorage.length).toBe(0)
  })

  it('isolates pending requests and ignores a late receipt after an account switch', async () => {
    let finish!: (result: Order) => void
    vi.mocked(api.createOrder).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    await open()
    await submit()
    const session = useSessionStore()
    session.user = { id: 1002, displayName: '同学乙', status: 'ACTIVE' }
    finish(order)
    await flushPromises()
    expect(wrapper.text()).toContain('同学乙')
    expect(wrapper.text()).not.toContain(order.id)
    expect(wrapper.text()).not.toContain('订单结果待确认')
    session.user = { id: 1001, displayName: '同学甲', status: 'ACTIVE' }
    await flushPromises()
    expect(wrapper.text()).toContain('订单结果待确认')
    expect(api.createOrder).toHaveBeenCalledTimes(1)
    await wrapper.get('.secondary').trigger('click')
    await flushPromises()
    expect(wrapper.find('form').exists()).toBe(true)
    expect(sessionStorage.length).toBe(0)
  })

  it.each([
    [404, 'NOT_FOUND', '已下架'],
    [503, 'FEATURE_UNAVAILABLE', '暂不可用'],
    [409, 'IDEMPOTENCY_CONFLICT', '请求编号'],
    [403, 'FORBIDDEN', '提交被拒绝'],
  ] as const)(
    'refreshes the options on %s %s without automatic submission',
    async (status, code, hint) => {
      vi.mocked(api.createOrder).mockRejectedValueOnce(new ApiError(status, code, '提交被拒绝'))
      await open()
      await submit()
      expect(wrapper.get('[role="alert"]').text()).toContain(hint)
      expect(api.createOrder).toHaveBeenCalledTimes(1)
      expect(api.listPlans).toHaveBeenCalledTimes(2)
      expect(wrapper.text()).not.toContain('订单已创建')
      expect(sessionStorage.length).toBe(0)
    },
  )

  it.each([
    [401, 'UNAUTHENTICATED'],
    [403, 'ACCOUNT_RESTRICTED'],
  ] as const)('clears stale session data on %s %s', async (status, code) => {
    vi.mocked(api.createOrder).mockRejectedValueOnce(new ApiError(status, code, '账号不可用'))
    await open()
    await submit()
    expect(useSessionStore().user).toBeNull()
    expect(sessionStorage.length).toBe(0)
    expect(wrapper.find('form').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('订单已创建')
  })

  it('offers retry for a failed read and blocks orders without plans or a usable channel', async () => {
    vi.mocked(api.listPlans)
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce({ items: [{ ...plans[0], enabled: false }] })
    await open()
    expect(wrapper.get('[role="alert"]').text()).toContain('加载失败')
    await wrapper.get('.notice button').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('暂无在售套餐')
    vi.mocked(api.listPaymentOptions).mockResolvedValueOnce({
      items: options.items.map((method) => ({ ...method, desktopEnabled: false })),
    })
    await wrapper.get('.notice button').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('当前设备暂无可用支付方式')
    expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
    expect(api.createOrder).not.toHaveBeenCalled()
  })

  it('does not trust additional browser data or render a plan name as markup', async () => {
    sessionStorage.setItem(
      'vip:pending:1001',
      '{"planId":1,"channel":"ALIPAY","clientRequestId":"bad"}',
    )
    vi.mocked(api.listPlans).mockResolvedValueOnce({
      items: [{ ...plans[0], name: '<img src=x>' }],
    })
    await open()
    expect(wrapper.text()).toContain('<img src=x>')
    expect(wrapper.find('img').exists()).toBe(false)
    expect(api.createOrder).not.toHaveBeenCalled()
  })
})
