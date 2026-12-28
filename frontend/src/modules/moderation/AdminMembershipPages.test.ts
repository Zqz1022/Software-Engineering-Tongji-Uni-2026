import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'
import Plans from './AdminPlansPage.vue'
import Orders from './AdminOrdersPage.vue'
import type { components } from '../../api/schema'
vi.mock('element-plus', () => ({ ElMessage: { success: vi.fn(), warning: vi.fn() } }))
let wrapper: VueWrapper | undefined
const plan: components['schemas']['Plan'] = {
  id: 1,
  name: '月度会员',
  priceFen: 1000,
  currency: 'CNY',
  durationDays: 30,
  enabled: true,
}
const order: components['schemas']['AdminOrder'] = {
  id: 'a'.repeat(32),
  buyerId: 1001,
  buyerDisplayName: '<img src=x>购买人',
  channel: 'ALIPAY',
  plan: { planId: 1, name: '原价套餐', priceFen: 1234, currency: 'CNY', durationDays: 45 },
  paymentStatus: 'SUCCEEDED',
  grantStatus: 'GRANTED',
  createdAt: '2026-12-28T00:00:00Z',
  expiresAt: '2026-12-28T00:30:00Z',
  paidAt: '2026-12-28T00:10:00Z',
  grantedAt: '2026-12-28T00:10:00Z',
  grantedUntil: '2027-02-11T00:10:00Z',
}
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1005, displayName: '管理员', status: 'ACTIVE' }
  useSessionStore().permissions = { administrator: true, moderatedBoardIds: [] }
  vi.spyOn(api, 'adminPlans').mockResolvedValue({ items: [structuredClone(plan)] })
  vi.spyOn(api, 'adminOrders').mockResolvedValue({
    items: [structuredClone(order)],
    page: 1,
    size: 20,
    total: 21,
  })
})
afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
})
async function open(path: string, component: typeof Plans | typeof Orders = Plans) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/admin/membership/plans', component: Plans },
      { path: '/admin/membership/orders', component: Orders },
      { path: '/admin/users', component: { template: '<p>账号列表</p>' } },
      { path: '/forbidden', component: { template: '<p>无权访问</p>' } },
      { path: '/login', component: { template: '<p>登录</p>' } },
    ],
  })
  await router.push(path)
  await router.isReady()
  wrapper = mount(component, { global: { plugins: [router] } })
  await flushPromises()
  return router
}
function button(text: string) {
  return wrapper!.findAll('button').find((b) => b.text() === text)!
}
function field(label: string) {
  return wrapper!
    .findAll('label')
    .find((l) => l.text().includes(label))!
    .get('input,textarea')
}

test('edits inside the selected card and converts yuan to exact fen', async () => {
  const save = vi.spyOn(api, 'updatePlan').mockResolvedValue(plan)
  await open('/admin/membership/plans')
  await button('编辑套餐').trigger('click')
  expect(wrapper!.find('.admin-card .admin-editor').exists()).toBe(true)
  expect(button('确认保存').attributes('disabled')).toBeDefined()
  await field('价格（元）').setValue('19.99')
  await field('有效时长（天）').setValue('60')
  await field('上架套餐').setValue(false)
  await field('操作理由').setValue('调价并暂时下架')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith(1, {
    name: '月度会员',
    priceFen: 1999,
    currency: 'CNY',
    durationDays: 60,
    enabled: false,
    reason: '调价并暂时下架',
  })
  expect(wrapper!.find('.admin-editor').exists()).toBe(false)
})

test('creates an initially unlisted offer and rejects fractional fen and invalid duration', async () => {
  const save = vi.spyOn(api, 'createPlan').mockResolvedValue(plan)
  await open('/admin/membership/plans')
  await button('创建套餐').trigger('click')
  await field('套餐名称').setValue('新套餐')
  await field('操作理由').setValue('新设套餐')
  await field('价格（元）').setValue('10.001')
  expect(button('确认保存').attributes('disabled')).toBeDefined()
  await field('价格（元）').setValue('0.01')
  await field('有效时长（天）').setValue('1.5')
  expect(button('确认保存').attributes('disabled')).toBeDefined()
  await field('有效时长（天）').setValue('1')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledWith({
    name: '新套餐',
    priceFen: 1,
    currency: 'CNY',
    durationDays: 1,
    enabled: false,
    reason: '新设套餐',
  })
})

test('cancel discards edits and failed save retains a retryable form', async () => {
  vi.spyOn(api, 'updatePlan').mockRejectedValue(new ApiError(500, 'INTERNAL_ERROR', '保存失败'))
  await open('/admin/membership/plans')
  await button('编辑套餐').trigger('click')
  await field('操作理由').setValue('修改时长')
  await field('有效时长（天）').setValue('90')
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(wrapper!.get('[role=alert]').text()).toBe('保存失败')
  expect(wrapper!.find('.admin-editor').exists()).toBe(true)
  await button('取消').trigger('click')
  await button('编辑套餐').trigger('click')
  expect((field('有效时长（天）').element as HTMLInputElement).value).toBe('30')
})

test('queries a buyer and exact order, shows pages and frozen grant facts without payment actions', async () => {
  const router = await open('/admin/membership/orders?buyerId=1001', Orders)
  expect(api.adminOrders).toHaveBeenCalledWith({ page: 1, buyerId: '1001', orderId: '' })
  expect(wrapper!.text()).toContain('原价套餐')
  expect(wrapper!.text()).toContain('12.34')
  expect(wrapper!.text()).toContain('本次发放后的到期时间')
  expect(wrapper!.get('.admin-pagination').text()).toContain('共 2 页')
  expect(wrapper!.find('img').exists()).toBe(false)
  expect(wrapper!.findAll('button').map((b) => b.text())).toEqual(['刷新', '筛选'])
  await field('订单号').setValue(order.id)
  await wrapper!.get('form').trigger('submit')
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({ buyerId: '1001', orderId: order.id })
  expect(api.adminOrders).toHaveBeenLastCalledWith({ page: 1, buyerId: '1001', orderId: order.id })
  await wrapper!
    .findAll('a')
    .find((a) => a.text() === '下一页')!
    .trigger('click')
  await flushPromises()
  expect(api.adminOrders).toHaveBeenLastCalledWith({ page: 2, buyerId: '1001', orderId: order.id })
})

test('empty results show one page and clearing buyer scope restores all orders', async () => {
  vi.mocked(api.adminOrders).mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  const router = await open('/admin/membership/orders?buyerId=1001', Orders)
  expect(wrapper!.text()).toContain('没有匹配的充值订单')
  expect(wrapper!.get('.admin-pagination').text()).toContain('共 1 页')
  await wrapper!
    .findAll('a')
    .find((a) => a.text() === '查看全部订单')!
    .trigger('click')
  await flushPromises()
  expect(router.currentRoute.value.query).toEqual({})
  expect(api.adminOrders).toHaveBeenLastCalledWith({ page: 1, buyerId: '', orderId: '' })
})

test('permission loss clears private order data on refresh', async () => {
  const router = await open('/admin/membership/orders', Orders)
  vi.mocked(api.adminOrders).mockRejectedValue(new ApiError(403, 'FORBIDDEN', '管理员授权已撤销'))
  await button('刷新').trigger('click')
  await flushPromises()
  expect(wrapper!.text()).not.toContain('原价套餐')
  expect(wrapper!.find('details').exists()).toBe(false)
  expect(router.currentRoute.value.path).toBe('/forbidden')
  expect(useSessionStore().permissions).toBeNull()
})

test('late order responses cannot replace a new buyer query', async () => {
  let finish!: (result: components['schemas']['AdminOrderPage']) => void
  vi.mocked(api.adminOrders).mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  const router = await open('/admin/membership/orders?buyerId=1001', Orders)
  vi.mocked(api.adminOrders).mockResolvedValue({ items: [], page: 1, size: 20, total: 0 })
  await router.push('/admin/membership/orders?buyerId=1004')
  await flushPromises()
  finish({ items: [order], page: 1, size: 20, total: 1 })
  await flushPromises()
  expect(wrapper!.text()).not.toContain('原价套餐')
  expect(wrapper!.text()).toContain('没有匹配的充值订单')
})

test('only unlisted plans offer in-place deletion, requiring confirmation and a reason', async () => {
  await open('/admin/membership/plans')
  expect(button('删除套餐')).toBeUndefined()
  wrapper!.unmount()
  vi.mocked(api.adminPlans).mockResolvedValue({ items: [{ ...plan, enabled: false }] })
  const remove = vi.spyOn(api, 'deletePlan').mockResolvedValue(undefined)
  await open('/admin/membership/plans')
  await button('删除套餐').trigger('click')
  expect(wrapper!.find('.admin-card .admin-editor').exists()).toBe(true)
  expect(wrapper!.text()).toContain('历史订单与已开通的会员权益保留')
  expect(button('确认删除').attributes('disabled')).toBeDefined()
  await field('删除理由').setValue('清理下架套餐')
  await button('取消').trigger('click')
  expect(remove).not.toHaveBeenCalled()
  await button('删除套餐').trigger('click')
  expect((field('删除理由').element as HTMLTextAreaElement).value).toBe('')
  await field('删除理由').setValue('清理下架套餐')
  vi.mocked(api.adminPlans).mockResolvedValue({ items: [] })
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(remove).toHaveBeenCalledWith(1, { reason: '清理下架套餐' })
  expect(wrapper!.find('.admin-card').exists()).toBe(false)
})

test('a stale delete form refreshes when another administrator relists the plan', async () => {
  vi.mocked(api.adminPlans).mockResolvedValue({ items: [{ ...plan, enabled: false }] })
  vi.spyOn(api, 'deletePlan').mockRejectedValue(
    new ApiError(409, 'PLAN_NOT_DISABLED', '请先下架套餐，再删除'),
  )
  await open('/admin/membership/plans')
  await button('删除套餐').trigger('click')
  await field('删除理由').setValue('删除旧套餐')
  vi.mocked(api.adminPlans).mockResolvedValue({ items: [plan] })
  await wrapper!.get('.admin-editor').trigger('submit')
  await flushPromises()
  expect(wrapper!.find('.admin-editor').exists()).toBe(false)
  expect(wrapper!.text()).toContain('已上架')
  expect(button('删除套餐')).toBeUndefined()
})
