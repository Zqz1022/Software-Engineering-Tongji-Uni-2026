import { onBeforeUnmount, ref, watch } from 'vue'
import {
  api,
  ApiError,
  type Checkout,
  type Order,
  type OrderInput,
  type PaymentOptions,
  type Plan,
} from '../../api/client'
import { useSessionStore } from '../auth/session'
import { checkoutError, openCheckout } from './checkoutRedirect'
import { readPending, savePending } from './pendingOrder'

const rejectionMessages: Record<string, string> = {
  IDEMPOTENCY_CONFLICT: '该请求编号已用于其他订单，请重新选择。',
  NOT_FOUND: '所选套餐已下架，请重新选择。',
  FEATURE_UNAVAILABLE: '该支付方式暂不可用，请重新选择。',
}

export function useOrderAccess() {
  const session = useSessionStore()
  function denied(cause: unknown) {
    if (
      cause instanceof ApiError &&
      (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')
    ) {
      // AuthenticatedLayout stops subscriptions and returns to the login page.
      session.user = null
      session.profile = null
      session.permissions = null
      return true
    }
    return false
  }

  return denied
}

export function useVipOrder() {
  const session = useSessionStore()
  const denied = useOrderAccess()
  const plans = ref<Plan[]>([])
  const options = ref<PaymentOptions['items']>([])
  const loading = ref(false)
  const sending = ref(false)
  const error = ref('')
  const receipt = ref<Order>()
  const qrCheckout = ref<Checkout>()
  let qrVersion = 0
  function clearQr() {
    qrVersion++
    qrCheckout.value = undefined
  }
  const paying = ref(false)
  const retry = ref<OrderInput>()
  let version = 0

  async function load(message = '') {
    const current = ++version
    error.value = message
    loading.value = true
    plans.value = []
    options.value = []
    try {
      const [catalog, methods] = await Promise.all([api.listPlans(), api.listPaymentOptions()])
      if (version !== current) return
      plans.value = catalog.items.filter((item) => item.enabled)
      options.value = methods.items
    } catch (cause) {
      if (version === current && !denied(cause)) error.value = '套餐或支付方式加载失败，请重试。'
    } finally {
      if (version === current) loading.value = false
    }
  }

  async function pay(mobile: boolean) {
    if (!receipt.value || paying.value) return
    const current = version
    paying.value = true
    error.value = ''
    try {
      const request = qrVersion
      const result = await openCheckout(
        receipt.value.id,
        mobile ? 'MOBILE' : 'DESKTOP',
        () => version === current && request === qrVersion,
      )
      if (result) qrCheckout.value = result
    } catch (cause) {
      if (version === current && !denied(cause)) error.value = checkoutError(cause)
    } finally {
      if (version === current) paying.value = false
    }
  }

  function startOver() {
    if (sending.value || !session.user) return
    paying.value = false
    savePending(session.user.id)
    retry.value = undefined
    clearQr()
    receipt.value = undefined
    void load()
  }

  async function submit(selection?: Pick<OrderInput, 'planId' | 'channel'>) {
    const buyer = session.user?.id
    if (!buyer || loading.value || sending.value || receipt.value) return
    const input =
      retry.value ?? (selection && { ...selection, clientRequestId: crypto.randomUUID() })
    if (!input) return
    const current = version
    sending.value = true
    error.value = ''
    savePending(buyer, input)
    try {
      const result = await api.createOrder(input)
      if (version !== current) return
      receipt.value = result
      retry.value = undefined
      savePending(buyer)
    } catch (cause) {
      if (version !== current) return
      const wasRetry = !!retry.value
      if (denied(cause)) {
        if (!wasRetry) savePending(buyer)
        return
      }
      if (
        !(cause instanceof ApiError) ||
        (cause.status >= 500 && cause.code !== 'FEATURE_UNAVAILABLE')
      ) {
        retry.value = input
        return
      }
      // A definite rejection allows a new choice. Never resubmit it automatically.
      savePending(buyer)
      retry.value = undefined
      sending.value = false
      await load(rejectionMessages[cause.code] ?? cause.message)
    } finally {
      if (version === current) sending.value = false
    }
  }

  watch(
    () => session.user?.id,
    (buyer) => {
      version++
      paying.value = sending.value = loading.value = false
      clearQr()
      receipt.value = undefined
      plans.value = []
      options.value = []
      error.value = ''
      retry.value = buyer ? readPending(buyer) : undefined
      if (buyer && !retry.value) void load()
    },
    { immediate: true, flush: 'sync' },
  )
  onBeforeUnmount(() => version++)

  return {
    plans,
    options,
    loading,
    sending,
    error,
    receipt,
    retry,
    startOver,
    submit,
    paying,
    pay,
    qrCheckout,
    clearQr,
  }
}
