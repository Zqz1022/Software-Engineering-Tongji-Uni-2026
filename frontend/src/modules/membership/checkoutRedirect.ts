import { api, ApiError, type CheckoutInput } from '../../api/client'

export const checkoutNavigator = {
  go(url: string) {
    window.location.assign(url)
  },
}

export function detectClientType(): CheckoutInput['clientType'] {
  return window.matchMedia?.('(max-width: 760px)')?.matches ? 'MOBILE' : 'DESKTOP'
}

export async function openCheckout(
  id: string,
  clientType: CheckoutInput['clientType'],
  current: () => boolean,
) {
  const result = await api.checkoutOrder(id, { clientType })
  if (!current()) return
  const url = new URL(result.url)
  if (
    result.orderId !== id ||
    result.mode !== 'REDIRECT' ||
    !['https:', 'http:'].includes(url.protocol)
  ) {
    throw new Error('Invalid checkout redirect')
  }
  checkoutNavigator.go(url.toString())
}

export function checkoutError(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.code === 'ORDER_NOT_PAYABLE')
      return '该订单当前不可支付，请在订单详情页刷新支付结果。'
    if (cause.code === 'FEATURE_UNAVAILABLE') return '当前设备的支付宝支付入口暂未开放。'
    if (cause.code === 'PROVIDER_UNAVAILABLE')
      return '支付宝支付服务暂时不可用，请稍后重试或刷新订单。'
  }
  return '无法前往支付宝，已保留原订单，请稍后重试。'
}
