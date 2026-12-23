import type { OrderInput } from '../../api/client'

// A lost response must survive a reload. Keep only the request, scoped to this tab and buyer.
const storageKey = (buyer: number) => 'vip:pending:' + buyer

export function savePending(buyer: number, input?: OrderInput) {
  try {
    if (input) sessionStorage.setItem(storageKey(buyer), JSON.stringify(input))
    else sessionStorage.removeItem(storageKey(buyer))
  } catch {
    // Storage can be blocked. In-page retries still use the original request.
  }
}

export function readPending(buyer: number): OrderInput | undefined {
  try {
    const value = sessionStorage.getItem(storageKey(buyer))
    if (!value) return
    const { planId, channel, clientRequestId } = JSON.parse(value)
    if (
      Number.isSafeInteger(planId) &&
      planId > 0 &&
      (channel === 'ALIPAY' || channel === 'WECHAT_PAY') &&
      typeof clientRequestId === 'string' &&
      /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i.test(clientRequestId)
    ) {
      return { planId, channel, clientRequestId }
    }
  } catch {
    // Ignore malformed or inaccessible browser state.
  }
}
