import type { Order } from '../../api/client'

export const pendingOrder: Order = {
  id: '1234567890abcdef1234567890abcdef',
  channel: 'ALIPAY',
  plan: { planId: 1, name: '下单时的套餐', priceFen: 1234, currency: 'CNY', durationDays: 31 },
  paymentStatus: 'PENDING',
  grantStatus: 'NOT_GRANTED',
  createdAt: '2026-11-30T16:00:00.000Z',
  expiresAt: '2026-11-30T16:30:00.000Z',
  paidAt: null,
  grantedAt: null,
  grantedUntil: null,
}
