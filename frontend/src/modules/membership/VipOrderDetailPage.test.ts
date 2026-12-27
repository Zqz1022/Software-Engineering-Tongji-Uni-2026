import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useSessionStore } from '../auth/session'
import { pendingOrder } from './orderFixtures'
import { reactive } from 'vue'
import { api, ApiError, type Order } from '../../api/client'
import VipOrderDetailPage from './VipOrderDetailPage.vue'

vi.mock('vue-router', () => ({ useRoute: () => route }))
const route = reactive({
  params: { orderId: pendingOrder.id },
  query: { paid: 'true', status: 'SUCCEEDED' },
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
  vi.spyOn(api, 'getOrder').mockResolvedValue(pendingOrder)
  vi.spyOn(api, 'getMyMembership').mockResolvedValue(ordinary)
  vi.spyOn(api, 'refreshOrder').mockResolvedValue(paid)
})
async function open() {
  wrapper = mount(VipOrderDetailPage, { global: { stubs: { RouterLink: RouterLinkStub } } })
  await flushPromises()
}
async function refresh() {
  await wrapper.get('header button').trigger('click')
  await flushPromises()
}

it('ignores URL payment claims and re-reads total expiry after verified refresh', async () => {
  await open()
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
  expect(wrapper.get('header button').attributes('disabled')).toBeDefined()
  await vi.advanceTimersByTimeAsync((wait - 1) * 1000)
  expect(wrapper.get('header button').text()).toBe('1 秒后可刷新')
  await vi.advanceTimersByTimeAsync(1000)
  expect(wrapper.get('header button').attributes('disabled')).toBeUndefined()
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
  vi.mocked(api.refreshOrder).mockRejectedValueOnce(new ApiError(429, 'RATE_LIMITED', '', 5))
  await open()
  await refresh()
  useSessionStore().user = { ...buyer, id: 1004 }
  await flushPromises()
  expect(vi.getTimerCount()).toBe(0)
  expect(wrapper.get('header button').text()).toBe('刷新支付结果')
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
