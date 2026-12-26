import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useSessionStore } from '../auth/session'
import { pendingOrder } from './orderFixtures'
import { api, ApiError, type OrderPage } from '../../api/client'
import VipOrderList from './VipOrderList.vue'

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

const first: OrderPage = { items: [pendingOrder], page: 1, size: 10, total: 11 }
const empty = { items: [], page: 1, size: 10, total: 0 }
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
  vi.spyOn(api, 'listOrders').mockResolvedValue(first)
})
async function open() {
  wrapper = mount(VipOrderList, { global: { stubs: { RouterLink: RouterLinkStub } } })
  await flushPromises()
}

it('shows server snapshots in Beijing time and pages in both directions', async () => {
  await open()
  expect(api.listOrders).toHaveBeenCalledWith(1, 10)
  for (const text of [
    '下单时的套餐',
    '31 天',
    '支付宝',
    '¥12.34',
    '待支付',
    '未发放',
    '2026年12月1日',
    '00:00:00',
    pendingOrder.id,
    '第 1 / 2 页 · 共 11 笔',
  ])
    expect(wrapper.text()).toContain(text)
  expect(wrapper.getComponent(RouterLinkStub).props('to')).toBe('/vip/orders/' + pendingOrder.id)
  vi.mocked(api.listOrders).mockResolvedValueOnce({
    ...first,
    page: 2,
    items: [
      {
        ...pendingOrder,
        channel: 'WECHAT_PAY',
        paymentStatus: 'CLOSED',
        plan: { ...pendingOrder.plan, priceFen: 1 },
      },
    ],
  })
  await wrapper.get('nav button:last-child').trigger('click')
  await flushPromises()
  expect(api.listOrders).toHaveBeenLastCalledWith(2, 10)
  for (const text of ['微信支付', '已关闭', '¥0.01', '第 2 / 2 页'])
    expect(wrapper.text()).toContain(text)
  expect(wrapper.get('nav button:last-child').attributes('disabled')).toBeDefined()
  await wrapper.get('nav button:first-child').trigger('click')
  await flushPromises()
  expect(api.listOrders).toHaveBeenLastCalledWith(1, 10)
})
it('retries a failed read and distinguishes an empty list', async () => {
  vi.mocked(api.listOrders).mockRejectedValueOnce(new Error()).mockResolvedValueOnce(empty)
  await open()
  expect(wrapper.get('[role=alert]').text()).toContain('订单列表加载失败')
  await wrapper.get('[role=alert] button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('暂无充值订单，选择上方套餐即可创建。')
  expect(wrapper.find('nav').exists()).toBe(false)
})
it('clears the prior account and ignores late reads', async () => {
  await open()
  let finish!: (data: OrderPage) => void
  vi.mocked(api.listOrders)
    .mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    .mockResolvedValueOnce(empty)
  await wrapper.get('header button').trigger('click')
  expect(wrapper.get('header button').attributes('disabled')).toBeDefined()
  useSessionStore().user = { ...buyer, id: 1004 }
  await flushPromises()
  expect(wrapper.text()).not.toContain(pendingOrder.id)
  finish(first)
  await flushPromises()
  expect(wrapper.text()).toContain('暂无充值订单')
  expect(wrapper.text()).not.toContain(pendingOrder.id)
})
it.each(deniedErrors)('clears session on $status', async (cause) => {
  vi.mocked(api.listOrders).mockRejectedValueOnce(cause)
  await open()
  expect(useSessionStore()).toMatchObject({ user: null, profile: null, permissions: null })
})
