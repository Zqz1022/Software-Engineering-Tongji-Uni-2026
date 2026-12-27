<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { checkoutError, checkoutLabel, openCheckout } from './checkoutRedirect'
import { membershipNow, nextCheck } from './membershipTime'
import { useRoute } from 'vue-router'
import { api, ApiError, type Checkout, type Order } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useOrderAccess } from './useVipOrder'
import { amount, beijingTime, channelNames, paymentStates, grantStates } from './orderFormat'
import MembershipStatus from './MembershipStatus.vue'
import WechatQrPanel from './WechatQrPanel.vue'
import OrderBadges from './OrderBadges.vue'

const route = useRoute()
const session = useSessionStore()
const denied = useOrderAccess()
const membershipStatus = ref<InstanceType<typeof MembershipStatus>>()
const order = ref<Order>()
const qrCheckout = ref<Checkout>()
const screen = window.matchMedia?.('(max-width: 760px)')
const mobile = ref(screen?.matches ?? false)
function updateScreen(event: MediaQueryListEvent) {
  mobile.value = event.matches
  if (mobile.value) qrCheckout.value = undefined
}
screen?.addEventListener('change', updateScreen)
onBeforeUnmount(() => screen?.removeEventListener('change', updateScreen))
const loading = ref(false)
const missing = ref(false)
const refreshing = ref(false)
const paying = ref(false)
const closing = ref(false)
const busy = computed(() => refreshing.value || paying.value || closing.value)
const canPay = ref(false)
watch(order, (saved, _, cleanup) => {
  let expiryTimer: ReturnType<typeof setTimeout> | undefined
  function checkExpiry() {
    const remaining = saved ? Date.parse(saved.expiresAt) - membershipNow() : 0
    canPay.value = saved?.paymentStatus === 'PENDING' && remaining > 0
    if (!canPay.value) qrCheckout.value = undefined
    if (canPay.value) expiryTimer = setTimeout(checkExpiry, nextCheck(remaining))
  }
  checkExpiry()
  cleanup(() => clearTimeout(expiryTimer))
})
const notice = ref('')
const error = ref('')
const countdown = ref(0)
let timer: ReturnType<typeof setInterval> | undefined
let version = 0

function reset() {
  version++
  qrCheckout.value = undefined
  clearInterval(timer)
  countdown.value = 0
  order.value = undefined
  missing.value = false
  loading.value = false
  paying.value = closing.value = false
  refreshing.value = false
  notice.value = ''
  error.value = ''
}

async function load() {
  reset()
  const current = version
  const id = route.params.orderId
  if (!session.user) return
  if (typeof id !== 'string' || !/^[0-9a-f]{32}$/.test(id)) {
    missing.value = true
    return
  }
  loading.value = true
  try {
    const saved = await api.getOrder(id)
    if (current !== version) return
    order.value = saved
    const { from, method } = route.query
    if (
      saved.paymentStatus === 'PENDING' &&
      ((saved.channel === 'WECHAT_PAY' && from === 'wechat') ||
        (saved.channel === 'ALIPAY' &&
          (from === 'alipay' ||
            method === 'alipay.trade.page.pay' ||
            method === 'alipay.trade.wap.pay')))
    ) {
      void refresh()
    }
  } catch (cause) {
    if (current !== version || denied(cause)) return
    if (cause instanceof ApiError && [400, 404].includes(cause.status)) missing.value = true
    else error.value = '订单详情加载失败，请重试。'
  } finally {
    if (current === version) loading.value = false
  }
}

function waitForRetry(seconds: number) {
  countdown.value = seconds
  timer = setInterval(() => {
    if (--countdown.value === 0) clearInterval(timer)
  }, 1000)
}

async function act(action: 'pay' | 'close') {
  if (!order.value || busy.value || order.value.paymentStatus !== 'PENDING') return
  const current = version
  const id = order.value.id
  const pending = action === 'pay' ? paying : closing
  pending.value = true
  notice.value = error.value = ''
  try {
    if (action === 'pay') {
      if (Date.parse(order.value.expiresAt) > membershipNow()) {
        const small = mobile.value
        const result = await openCheckout(
          id,
          small ? 'MOBILE' : 'DESKTOP',
          () => current === version && small === mobile.value && canPay.value,
        )
        if (result) qrCheckout.value = result
      } else error.value = '支付时间已过，请刷新支付结果。'
      return
    }
    const updated = await api.closeOrder(id)
    if (current !== version) return
    order.value = updated
    void membershipStatus.value?.refresh()
    notice.value = {
      CLOSED: '订单已关闭，原有会员权益保持不变。',
      SUCCEEDED: '检测到该订单已支付成功，已保留并同步发放会员权益。',
      PENDING: '订单仍待核对，请稍后刷新支付结果。',
    }[updated.paymentStatus]
  } catch (cause) {
    if (current !== version || denied(cause)) return
    if (cause instanceof ApiError && cause.status === 404) {
      order.value = undefined
      missing.value = true
    } else if (action === 'pay') error.value = checkoutError(cause)
    else
      error.value =
        cause instanceof ApiError && cause.code === 'PROVIDER_UNAVAILABLE'
          ? '支付渠道暂时不可用，暂未关闭订单，请稍后重试或刷新支付结果。'
          : '未能确认关单结果，请刷新支付结果。'
  } finally {
    if (current === version) pending.value = false
  }
}

async function refresh() {
  if (!order.value || busy.value || countdown.value) return
  const current = version
  refreshing.value = true
  notice.value = ''
  error.value = ''
  try {
    const updated = await api.refreshOrder(order.value.id)
    if (current !== version) return
    order.value = updated
    void membershipStatus.value?.refresh()
    notice.value = {
      SUCCEEDED: '支付结果已核对：已支付，权益' + grantStates[updated.grantStatus] + '。',
      PENDING: '已核对：当前仍为待支付状态。',
      CLOSED: '已核对：该订单已关闭，未发放权益。',
    }[updated.paymentStatus]
  } catch (cause) {
    if (current !== version || denied(cause)) return
    if (cause instanceof ApiError) {
      if (cause.status === 404) {
        order.value = undefined
        missing.value = true
        return
      }
      if (cause.status === 429) {
        waitForRetry(cause.retryAfter ?? 5)
        return
      }
      if (cause.status === 503 && cause.code === 'PROVIDER_UNAVAILABLE') {
        error.value = '支付渠道暂时不可用，已保留当前已保存的订单状态，请稍后重试。'
        return
      }
    }
    error.value = '刷新支付结果失败，已保留当前已保存的订单状态，请稍后重试。'
  } finally {
    if (current === version) refreshing.value = false
  }
}

watch([() => route.params.orderId, () => session.user?.id], load, {
  immediate: true,
  flush: 'sync',
})
onBeforeUnmount(reset)
</script>
<template>
  <section v-if="session.user" class="orders" aria-labelledby="detail-title">
    <RouterLink to="/vip">← 返回 VIP 会员</RouterLink>
    <h1 id="detail-title">订单详情</h1>
    <section class="panel summary" aria-labelledby="expiry-title">
      <h2 id="expiry-title">当前会员总期限</h2>
      <MembershipStatus ref="membershipStatus" :key="session.user.id" />
    </section>
    <section class="panel" aria-label="订单记录" :aria-busy="loading || busy">
      <p v-if="loading" role="status">正在加载订单…</p>
      <h2 v-else-if="missing" role="alert">订单不存在或无权查看</h2>
      <template v-else-if="order">
        <header class="row">
          <OrderBadges :order="order" />
          <div v-if="order.paymentStatus !== 'SUCCEEDED'" class="row actions">
            <button
              v-if="canPay && !qrCheckout"
              class="primary"
              type="button"
              :disabled="busy"
              @click="act('pay')"
            >
              {{ checkoutLabel(order.channel, mobile, paying) }}
            </button>
            <button
              class="refresh"
              :class="{ primary: !canPay }"
              type="button"
              :disabled="busy || countdown > 0"
              @click="refresh"
            >
              {{
                countdown ? countdown + ' 秒后可刷新' : refreshing ? '正在核对…' : '刷新支付结果'
              }}
            </button>
            <button
              v-if="order.paymentStatus === 'PENDING'"
              class="cancel"
              type="button"
              :disabled="busy"
              @click="act('close')"
            >
              {{ closing ? '正在关闭…' : '取消并关闭订单' }}
            </button>
          </div>
        </header>
        <p v-if="countdown && !error && !notice" class="feedback" role="alert">
          查询过于频繁，请 {{ countdown }} 秒后再试。
        </p>
        <p v-else-if="error" class="feedback" role="alert">{{ error }}</p>
        <p v-else-if="notice" class="feedback" role="status">{{ notice }}</p>
        <WechatQrPanel
          v-if="qrCheckout"
          :checkout="qrCheckout"
          :order="order"
          :checking="refreshing || closing || countdown > 0"
          @check="refresh"
          @close="qrCheckout = undefined"
        />
        <dl>
          <dt>订单号</dt>
          <dd class="order-id">{{ order.id }}</dd>
          <dt>会员套餐</dt>
          <dd>{{ order.plan.name }} · {{ order.plan.durationDays }} 天（按每日 24 小时计）</dd>
          <dt>支付方式</dt>
          <dd>{{ channelNames[order.channel] }}</dd>
          <dt>订单金额</dt>
          <dd>
            <strong>{{ amount(order.plan.priceFen) }} {{ order.plan.currency }}</strong>
          </dd>
          <dt>支付状态</dt>
          <dd>{{ paymentStates[order.paymentStatus] }}</dd>
          <dt>权益状态</dt>
          <dd>{{ grantStates[order.grantStatus] }}</dd>
          <dt>创建时间</dt>
          <dd>{{ beijingTime(order.createdAt) }}（北京时间）</dd>
          <dt>支付截止时间</dt>
          <dd>{{ beijingTime(order.expiresAt) }}（北京时间）</dd>
          <dt>支付时间</dt>
          <dd>{{ order.paidAt ? beijingTime(order.paidAt) + '（北京时间）' : '未支付' }}</dd>
          <dt>权益发放时间</dt>
          <dd>{{ order.grantedAt ? beijingTime(order.grantedAt) + '（北京时间）' : '未发放' }}</dd>
          <dt>本单发放后有效期</dt>
          <dd>
            <template v-if="order.grantedUntil">
              <strong>{{ beijingTime(order.grantedUntil) }}（北京时间）</strong>
              <p class="note">
                仅记录本笔订单发放当时的截止时间；后续续费或人工调整后的最新有效期以上方『当前会员总期限』为准。
              </p>
            </template>
            <template v-else>未发放</template>
          </dd>
        </dl>
      </template>
      <div v-else class="row">
        <p role="alert">{{ error }}</p>
        <button type="button" @click="load">重试加载</button>
      </div>
    </section>
  </section>
</template>
<style scoped src="./orderView.css"></style>
<style scoped>
.orders {
  max-width: 48rem;
  margin: auto;
}
h1 {
  margin: 1rem 0;
}
.summary {
  background: #edf4f7;
}
.summary :deep(p) {
  margin: 0.35rem 0 0;
}
.actions {
  gap: 0.5rem;
  min-width: 0;
}
.cancel:enabled {
  color: #983831;
  background: transparent;
}
.cancel:hover:enabled {
  background: #fdf2f1;
}
.primary:enabled {
  background: #1d5a7a;
  color: white;
}
.primary:hover:enabled {
  background: #164867;
}
dl {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 1rem 2rem;
  margin: 1.25rem 0 0;
  padding-top: 1.25rem;
  border-top: 1px solid #dce5eb;
}
dd {
  margin: 0;
}
.order-id {
  user-select: all;
}
.note {
  font-size: 0.9rem;
  margin-top: 0.5rem;
}
@media (max-width: 540px) {
  dl {
    grid-template-columns: minmax(0, 1fr);
    gap: 0.15rem;
  }
  dt:not(:first-child) {
    margin-top: 0.75rem;
  }
  .actions,
  header button {
    width: 100%;
  }
}
</style>
