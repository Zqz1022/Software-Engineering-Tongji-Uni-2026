import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useSessionStore } from '../auth/session'
import { pendingOrder } from './orderFixtures'
import { reactive } from 'vue'
import { api, ApiError, type Order } from '../../api/client'
import { checkoutNavigator } from './checkoutRedirect'
import VipOrderDetailPage from './VipOrderDetailPage.vue'

vi.mock('vue-router', () => ({ useRoute: () => route }))
const route = reactive({
  params: { orderId: pendingOrder.id },
  query: {} as Record<string, string>,
})
const paid: Order = {
  ...pendingOrder,
  paymentStatus: 'SUCCEEDED',
  grantStatus: 'GRANTED',
  paidAt: pendingOrder.createdAt,
  grantedAt: pendingOrder.createdAt,
  grantedUntil: '2090-01-01T16:00:00.000Z',
}
const ordinary = { active: false, expiresAt: null, goldName: false, decorationCode: null }
const renewed = { ...ordinary, active: true, goldName: true, expiresAt: '2090-04-01T16:00:00.000Z' }
let wrapper: ReturnType<typeof mount>
const buyer = { id: 1001, displayName: '甲', status: 'ACTIVE' as const }
const deniedErrors = [
  new ApiError(401, 'UNAUTHENTICATED', ''),
  new ApiError(403, 'ACCOUNT_RESTRICTED', ''),
]
afterEach(() => {
  wrapper.unmount()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  vi.useRealTimers()
})

beforeEach(() => {
  setActivePinia(createPinia())
  const session = useSessionStore()
  session.user = buyer
  session.permissions = { administrator: false, moderatedBoardIds: [] }
  session.profile = {
    id: buyer.id,
    displayName: buyer.displayName,
    avatarUrl: null,
    campus: 'SIPING',
    membership: { active: false, goldName: false, expiresAt: null, decorationCode: null },
  }
  route.params.orderId = pendingOrder.id
  route.query = { paid: 'true', status: 'SUCCEEDED' }
  vi.spyOn(api, 'getOrder').mockResolvedValue(pendingOrder)
  vi.spyOn(api, 'getMyMembership').mockResolvedValue(ordinary)
  vi.spyOn(api, 'refreshOrder').mockResolvedValue(paid)
})
async function open() {
  wrapper = mount(VipOrderDetailPage, { global: { stubs: { RouterLink: RouterLinkStub } } })
  await flushPromises()
}
async function refresh() {
  await wrapper.get('header .refresh').trigger('click')
  await flushPromises()
}

const payable = { ...pendingOrder, expiresAt: '2090-01-01T00:00:00.000Z' }
it('US-23 redirects only to HTTP(S) for the pending Alipay order', async () => {
  vi.mocked(api.getOrder).mockResolvedValueOnce(payable)
  const go = vi.spyOn(checkoutNavigator, 'go').mockImplementation(() => {})
  const checkout = {
    orderId: payable.id,
    mode: 'REDIRECT' as const,
    expiresAt: payable.expiresAt,
    url: 'https://openapi.alipay.com/gateway.do',
  }
  const launch = vi.spyOn(api, 'checkoutOrder').mockResolvedValue(checkout)
  await open()
  const pay = wrapper.get('header .primary')
  expect(pay.text()).toBe('前往支付宝支付')
  expect(wrapper.get('.cancel').text()).toBe('取消并关闭订单')
  for (const url of ['javascript:alert(1)', 'data:text/html,bad', 'not a URL']) {
    launch.mockResolvedValueOnce({ ...checkout, url })
    await pay.trigger('click')
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('已保留原订单')
    expect(go).not.toHaveBeenCalled()
  }
  await pay.trigger('click')
  await flushPromises()
  expect(launch).toHaveBeenCalledWith(payable.id, { clientType: 'DESKTOP' })
  expect(go).toHaveBeenCalledWith(checkout.url)
})

it.each(['alipay', 'alipay.trade.page.pay', 'alipay.trade.wap.pay'])(
  'US-23 refreshes exactly once on %s return',
  async (marker) => {
    route.query[marker === 'alipay' ? 'from' : 'method'] = marker
    vi.mocked(api.getMyMembership).mockResolvedValueOnce(ordinary).mockResolvedValueOnce(renewed)
    await open()
    expect(api.refreshOrder).toHaveBeenCalledTimes(1)
    expect(wrapper.get('.summary').text()).toContain('2090年4月2日')
    expect(wrapper.get('dl').text()).toContain('已发放')
  },
)
it.each([true, false])(
  'US-23 never grants from URL claims during return, outage=%s',
  async (outage) => {
    route.query.from = 'alipay'
    if (outage)
      vi.mocked(api.refreshOrder).mockRejectedValueOnce(
        new ApiError(503, 'PROVIDER_UNAVAILABLE', ''),
      )
    else vi.mocked(api.refreshOrder).mockResolvedValueOnce(pendingOrder)
    await open()
    expect(api.refreshOrder).toHaveBeenCalledTimes(1)
    expect(wrapper.get('dl').text()).toContain('待支付')
    expect(wrapper.get('.summary').text()).toContain('普通账号')
  },
)
it.each(['CLOSED', 'SUCCEEDED'] as const)(
  'US-23 displays trusted cancellation outcome %s',
  async (outcome) => {
    vi.spyOn(api, 'closeOrder').mockResolvedValue(
      outcome === 'CLOSED' ? { ...pendingOrder, paymentStatus: outcome } : paid,
    )
    await open()
    await wrapper.get('.cancel').trigger('click')
    await flushPromises()
    expect(api.closeOrder).toHaveBeenCalledWith(pendingOrder.id)
    expect(api.getMyMembership).toHaveBeenCalledTimes(2)
    expect(wrapper.get('.feedback').text()).toContain(
      outcome === 'CLOSED' ? '原有会员权益保持不变' : '检测到该订单已支付成功',
    )
    expect(wrapper.find('.cancel').exists()).toBe(false)
    expect(wrapper.find('.refresh').exists()).toBe(outcome === 'CLOSED')
  },
)
const wechat: Order = { ...payable, channel: 'WECHAT_PAY' }
const qr = {
  orderId: wechat.id,
  expiresAt: wechat.expiresAt,
  mode: 'QR_CODE' as const,
  url: 'weixin://wxpay/bizpayurl?pr=test',
}
async function launchWechat() {
  const pay = wrapper.get('header .primary')
  expect(pay.text()).toBe('微信扫码支付')
  await pay.trigger('click')
  await flushPromises()
}
it('US-24 rejects unsafe QR links and clears the QR after verified success', async () => {
  vi.mocked(api.getOrder).mockResolvedValueOnce(wechat)
  vi.mocked(api.refreshOrder).mockResolvedValueOnce({ ...paid, channel: 'WECHAT_PAY' })
  const go = vi.spyOn(checkoutNavigator, 'go').mockImplementation(() => {})
  vi.spyOn(api, 'checkoutOrder')
    .mockResolvedValueOnce({ ...qr, url: 'javascript:alert(1)' })
    .mockResolvedValue(qr)
  await open()
  expect(api.refreshOrder).not.toHaveBeenCalled()
  await launchWechat()
  expect(wrapper.get('[role=alert]').text()).toContain('已保留原订单')
  expect(wrapper.find('.wechat-qr').exists()).toBe(false)
  await launchWechat()
  expect(api.checkoutOrder).toHaveBeenCalledWith(wechat.id, { clientType: 'DESKTOP' })
  expect(go).not.toHaveBeenCalled()
  expect(wrapper.find('svg[aria-label="微信支付二维码"]').exists()).toBe(true)
  await wrapper.get('.qr-actions button').trigger('click')
  await flushPromises()
  expect(api.refreshOrder).toHaveBeenCalledWith(wechat.id)
  expect(wrapper.get('dl').text()).toContain('已发放')
  expect(wrapper.find('.wechat-qr').exists()).toBe(false)
})
it('US-24 switches from Native to H5 without keeping an obsolete QR', async () => {
  const screen = Object.assign(new EventTarget(), { matches: false })
  vi.stubGlobal('matchMedia', () => screen)
  const go = vi.spyOn(checkoutNavigator, 'go').mockImplementation(() => {})
  vi.mocked(api.getOrder).mockResolvedValueOnce(wechat)
  const url = 'https://pay.example.org/h5'
  vi.spyOn(api, 'checkoutOrder')
    .mockResolvedValueOnce(qr)
    .mockResolvedValueOnce({ ...qr, mode: 'REDIRECT', url })
  await open()
  await launchWechat()
  screen.dispatchEvent(Object.assign(new Event('change'), { matches: true }))
  await flushPromises()
  expect(wrapper.find('.wechat-qr').exists()).toBe(false)
  const pay = wrapper.get('header .primary')
  expect(pay.text()).toBe('前往微信支付')
  await pay.trigger('click')
  await flushPromises()
  expect(api.checkoutOrder).toHaveBeenLastCalledWith(wechat.id, { clientType: 'MOBILE' })
  expect(go).toHaveBeenCalledWith(url)
})
it('US-24 checks a WeChat return once and ignores forged success claims', async () => {
  route.query.from = 'wechat'
  route.query.total_amount = '0.01'
  vi.mocked(api.getOrder).mockResolvedValueOnce(wechat)
  vi.mocked(api.refreshOrder).mockResolvedValueOnce(wechat)
  await open()
  expect(api.refreshOrder).toHaveBeenCalledTimes(1)
  expect(wrapper.get('dl').text()).toContain('待支付')
  expect(wrapper.get('dl').text()).toContain('未发放')
})
it('US-24 removes the QR after closing and retains membership', async () => {
  vi.mocked(api.getOrder).mockResolvedValueOnce(wechat)
  vi.mocked(api.getMyMembership).mockResolvedValue(renewed)
  vi.spyOn(api, 'checkoutOrder').mockResolvedValue(qr)
  vi.spyOn(api, 'closeOrder').mockResolvedValue({ ...wechat, paymentStatus: 'CLOSED' })
  await open()
  await launchWechat()
  expect(wrapper.find('.wechat-qr').exists()).toBe(true)
  await wrapper.get('.cancel').trigger('click')
  await flushPromises()
  expect(wrapper.find('.wechat-qr').exists()).toBe(false)
  expect(wrapper.get('.feedback').text()).toContain('原有会员权益保持不变')
  expect(wrapper.get('.summary').text()).toContain('2090年4月2日')
})
it('US-24 keeps pending WeChat snapshot on close outage without offering Alipay', async () => {
  vi.mocked(api.getOrder).mockResolvedValueOnce({ ...payable, channel: 'WECHAT_PAY' })
  vi.spyOn(api, 'closeOrder').mockRejectedValue(new ApiError(503, 'PROVIDER_UNAVAILABLE', ''))
  await open()
  expect(wrapper.text()).not.toContain('前往支付宝支付')
  const saved = wrapper.get('dl').text()
  await wrapper.get('.cancel').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role=alert]').text()).toContain('暂未关闭订单')
  expect(wrapper.get('dl').text()).toBe(saved)
})

it('ignores URL payment claims and re-reads total expiry after verified refresh', async () => {
  await open()
  expect(api.refreshOrder).not.toHaveBeenCalled()
  expect(api.getOrder).toHaveBeenCalledWith(pendingOrder.id)
  expect(wrapper.text()).toContain('待支付')
  expect(wrapper.text()).not.toContain('已支付')
  expect(wrapper.text()).toContain('普通账号')
  expect(wrapper.text()).toContain('¥12.34 CNY')
  vi.mocked(api.getMyMembership).mockResolvedValueOnce(renewed)
  await refresh()
  expect(api.refreshOrder).toHaveBeenCalledWith(pendingOrder.id)
  expect(api.getMyMembership).toHaveBeenCalledTimes(2)
  expect(wrapper.text()).toContain('支付结果已核对：已支付，权益已发放。')
  expect(wrapper.get('.summary').text()).toContain('2090年4月2日')
  expect(wrapper.get('dl').text()).toContain('2090年1月2日')
  expect(wrapper.get('dl').text()).toContain('仅记录本笔订单')
})
it('shows historical and current expiry on initial read', async () => {
  vi.mocked(api.getOrder).mockResolvedValueOnce(paid)
  vi.mocked(api.getMyMembership).mockResolvedValueOnce(renewed)
  await open()
  expect(wrapper.get('time').attributes('datetime')).toBe(renewed.expiresAt)
  expect(wrapper.get('dl').text()).toContain('2090年1月2日')
})
it.each([5, 2, undefined])('preserves the snapshot through Retry-After %s', async (seconds) => {
  vi.useFakeTimers()
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(new ApiError(429, 'RATE_LIMITED', '', seconds))
  await open()
  const saved = wrapper.get('dl').text()
  await refresh()
  const wait = seconds ?? 5
  expect(wrapper.get('[role=alert]').text()).toContain('请 ' + wait + ' 秒后再试')
  expect(wrapper.get('header .refresh').attributes('disabled')).toBeDefined()
  await vi.advanceTimersByTimeAsync((wait - 1) * 1000)
  expect(wrapper.get('header .refresh').text()).toBe('1 秒后可刷新')
  await vi.advanceTimersByTimeAsync(1000)
  expect(wrapper.get('header .refresh').attributes('disabled')).toBeUndefined()
  expect(wrapper.find('[role=alert]').exists()).toBe(false)
  expect(wrapper.get('dl').text()).toBe(saved)
})
it.each([
  [new ApiError(503, 'PROVIDER_UNAVAILABLE', ''), '支付渠道暂时不可用'],
  [new Error(), '刷新支付结果失败'],
] as const)('keeps saved data on failure %s', async (cause, message) => {
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(cause)
  await open()
  const saved = wrapper.get('dl').text()
  await refresh()
  expect(wrapper.get('[role=alert]').text()).toContain(message)
  expect(wrapper.get('dl').text()).toBe(saved)
  expect(wrapper.text()).not.toContain('已支付')
  expect(api.getMyMembership).toHaveBeenCalledTimes(1)
})
it('handles invalid, inaccessible and disappeared orders identically', async () => {
  route.params.orderId = 'bad'
  await open()
  expect(api.getOrder).not.toHaveBeenCalled()
  const safe = '订单不存在或无权查看'
  expect(wrapper.text()).toContain(safe)
  vi.mocked(api.getOrder).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', ''))
  route.params.orderId = 'a'.repeat(32)
  await flushPromises()
  expect(wrapper.text()).toContain(safe)
  route.params.orderId = pendingOrder.id
  await flushPromises()
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(new ApiError(404, 'NOT_FOUND', ''))
  await refresh()
  expect(wrapper.text()).toContain(safe)
  expect(wrapper.find('dl').exists()).toBe(false)
})
it('retries an unavailable detail read', async () => {
  vi.mocked(api.getOrder).mockRejectedValueOnce(new Error())
  await open()
  await wrapper.get('button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain(pendingOrder.id)
})
it('ignores duplicate clicks and stale refreshes after navigation', async () => {
  let finish!: (value: Order) => void
  vi.mocked(api.refreshOrder).mockReturnValueOnce(
    new Promise((resolve) => {
      finish = resolve
    }),
  )
  await open()
  await refresh()
  await refresh()
  expect(api.refreshOrder).toHaveBeenCalledTimes(1)
  const id = 'b'.repeat(32)
  vi.mocked(api.getOrder).mockResolvedValueOnce({ ...pendingOrder, id })
  route.params.orderId = id
  await flushPromises()
  finish(paid)
  await flushPromises()
  expect(wrapper.text()).toContain(id)
  expect(wrapper.text()).not.toContain('已支付')
})
it('cancels cooldown on account change', async () => {
  vi.useFakeTimers()
  vi.setSystemTime(new Date('2027-01-01'))
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(new ApiError(429, 'RATE_LIMITED', '', 5))
  await open()
  await refresh()
  useSessionStore().user = { ...buyer, id: 1004 }
  await flushPromises()
  expect(vi.getTimerCount()).toBe(0)
  expect(wrapper.get('header .refresh').text()).toBe('刷新支付结果')
})
it.each(deniedErrors)('clears session when loading returns $status', async (cause) => {
  vi.mocked(api.getOrder).mockRejectedValueOnce(cause)
  await open()
  expect(useSessionStore()).toMatchObject({ user: null, profile: null, permissions: null })
})
it.each(deniedErrors)('clears session when refreshing returns $status', async (cause) => {
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(cause)
  await open()
  await refresh()
  expect(useSessionStore()).toMatchObject({ user: null, profile: null, permissions: null })
})
