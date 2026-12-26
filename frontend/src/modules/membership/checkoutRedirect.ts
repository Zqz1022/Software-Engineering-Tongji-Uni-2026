import { api, ApiError, type Checkout, type CheckoutInput, type Order } from '../../api/client'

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
): Promise<Checkout | null> {
  const result = await api.checkoutOrder(id, { clientType })
  if (!current()) return null
  if (result.orderId !== id) throw new Error('Invalid checkout response')
  let url: URL
  try {
    url = new URL(result.url)
  } catch {
    throw new Error('Invalid checkout response')
  }
  if (result.mode === 'REDIRECT' && ['https:', 'http:'].includes(url.protocol)) {
    checkoutNavigator.go(url.toString())
    return null
  }
  if (result.mode === 'QR_CODE' && ['weixin:', 'https:', 'http:'].includes(url.protocol))
    return result
  throw new Error('Invalid checkout response')
}

export function checkoutLabel(channel: Order['channel'], mobile: boolean, paying: boolean) {
  if (channel === 'ALIPAY') return paying ? '正在跳转支付宝…' : '前往支付宝支付'
  if (mobile) return paying ? '正在跳转微信支付…' : '前往微信支付'
  return paying ? '正在获取二维码…' : '微信扫码支付'
}

export function checkoutError(cause: unknown) {
  if (cause instanceof ApiError) {
    if (cause.code === 'ORDER_NOT_PAYABLE')
      return '该订单当前不可支付，请在订单详情页刷新支付结果。'
    if (cause.code === 'FEATURE_UNAVAILABLE') return '当前设备的支付入口暂未开放。'
    if (cause.code === 'PROVIDER_UNAVAILABLE') return '支付服务暂时不可用，请稍后重试或刷新订单。'
  }
  return '无法发起支付，已保留原订单，请稍后重试。'
}
