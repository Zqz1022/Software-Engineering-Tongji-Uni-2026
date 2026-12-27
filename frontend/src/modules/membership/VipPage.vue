<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import type { MembershipView, OrderInput } from '../../api/client'
import { useRouter } from 'vue-router'
import WechatQrPanel from './WechatQrPanel.vue'
import { checkoutLabel } from './checkoutRedirect'
import AppIcon from '../../components/AppIcon.vue'
import { useSessionStore } from '../auth/session'
import { useVipOrder } from './useVipOrder'
import MembershipStatus from './MembershipStatus.vue'
import DecorationPicker from './DecorationPicker.vue'
import { amount, beijingTime, channelNames, paymentStates, grantStates } from './orderFormat'
import VipOrderList from './VipOrderList.vue'

const router = useRouter()
const orderList = ref<InstanceType<typeof VipOrderList>>()
const session = useSessionStore()
const membershipStatus = ref<InstanceType<typeof MembershipStatus>>()
const currentMembership = ref<MembershipView | null>(null)
function onMembershipUpdated(value: MembershipView | undefined) {
  currentMembership.value = value ?? null
  if (value && session.user) session.applyMembership(session.user.id, value)
}
watch(
  () => session.user?.id,
  () => {
    currentMembership.value = null
  },
)
const {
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
} = useVipOrder()
const canPay = computed(() => receipt.value?.paymentStatus === 'PENDING')
const planId = ref<number>()
const channel = ref<OrderInput['channel']>()
const selected = computed(() => plans.value.find((plan) => plan.id === planId.value))
const resultHeading = ref<HTMLElement>()

const smallScreen = window.matchMedia?.('(max-width: 760px)')
const mobile = ref(smallScreen?.matches ?? false)
function updateScreen(event: MediaQueryListEvent) {
  mobile.value = event.matches
  if (mobile.value) clearQr()
}
smallScreen?.addEventListener('change', updateScreen)
onBeforeUnmount(() => smallScreen?.removeEventListener('change', updateScreen))
const methods = computed(() =>
  options.value.map((item) => ({
    channel: item.channel,
    enabled: mobile.value ? item.mobileEnabled : item.desktopEnabled,
  })),
)
const available = computed(() => methods.value.filter((method) => method.enabled))
watch(plans, (items) => {
  planId.value = items[0]?.id
  channel.value = undefined
})
watch(available, (items) => {
  if (!items.some((method) => method.channel === channel.value)) channel.value = undefined
})
watch(receipt, (created) => {
  if (created) void orderList.value?.reload()
})
watch([receipt, retry], () => resultHeading.value?.focus(), { flush: 'post' })

function placeOrder() {
  if (
    !selected.value ||
    !channel.value ||
    !available.value.some((item) => item.channel === channel.value)
  )
    return
  void submit({ planId: selected.value.id, channel: channel.value })
}
</script>

<template>
  <section class="vip" aria-labelledby="vip-heading">
    <header class="page-heading">
      <h1 id="vip-heading"><AppIcon name="vip" />VIP 会员</h1>
      <MembershipStatus
        v-if="session.user"
        ref="membershipStatus"
        :key="session.user.id"
        @updated="onMembershipUpdated"
      />
    </header>

    <section v-if="receipt" class="sheet result" aria-labelledby="order-heading">
      <h2 id="order-heading" ref="resultHeading" tabindex="-1">订单已创建</h2>
      <p role="status">
        {{ paymentStates[receipt.paymentStatus] }} · 权益{{ grantStates[receipt.grantStatus] }}
      </p>
      <dl>
        <dt>订单号</dt>
        <dd class="order-id">{{ receipt.id }}</dd>
        <dt>会员套餐</dt>
        <dd>{{ receipt.plan.name }} · {{ receipt.plan.durationDays }} 天</dd>
        <dt>支付方式</dt>
        <dd>{{ channelNames[receipt.channel] }}</dd>
        <dt>订单金额</dt>
        <dd>
          <strong>{{ amount(receipt.plan.priceFen) }}</strong>
        </dd>
        <dt>创建时间</dt>
        <dd>{{ beijingTime(receipt.createdAt) }}</dd>
        <dt>支付截止</dt>
        <dd>{{ beijingTime(receipt.expiresAt) }}</dd>
      </dl>
      <p v-if="canPay && receipt.channel === 'ALIPAY'" class="hint">
        时间按北京时间显示。点击「前往支付宝支付」将按当前设备跳转支付宝页面；完成后返回订单详情页由服务端核对支付结果。
      </p>
      <p v-else-if="receipt.paymentStatus === 'PENDING'" class="hint">
        时间按北京时间显示。{{
          mobile
            ? '点击「前往微信支付」通过 H5 跳转支付，返回后由服务端核对结果。'
            : '点击「微信扫码支付」获取二维码，用手机微信扫码后核对支付结果。'
        }}
      </p>
      <p v-else class="hint">时间按北京时间显示。</p>
      <p v-if="error" role="alert">{{ error }}</p>
      <WechatQrPanel
        v-if="qrCheckout"
        :checkout="qrCheckout"
        :order="receipt"
        @check="router.push('/vip/orders/' + receipt.id + '?from=wechat')"
        @close="clearQr"
      />
      <div class="receipt-actions">
        <button
          v-if="canPay && !qrCheckout"
          type="button"
          class="primary"
          :disabled="paying"
          @click="pay(mobile)"
        >
          {{ checkoutLabel(receipt.channel, mobile, paying) }}
        </button>
        <RouterLink class="detail-link" :to="'/vip/orders/' + receipt.id">查看订单详情</RouterLink>
        <button type="button" class="secondary" @click="startOver">返回套餐</button>
      </div>
    </section>

    <section v-else-if="retry" class="sheet result" aria-labelledby="retry-heading">
      <h2 id="retry-heading" ref="resultHeading" tabindex="-1">订单结果待确认</h2>
      <p role="alert">
        上次提交的{{
          channelNames[retry.channel]
        }}订单未收到确认。按原请求重试，已创建的订单不会重复生成。
      </p>
      <button type="button" class="primary" :disabled="sending" @click="submit()">
        {{ sending ? '正在确认…' : '重试原请求' }}
      </button>
      <button type="button" class="secondary" :disabled="sending" @click="startOver">
        放弃重试，重新选择
      </button>
    </section>

    <p v-else-if="loading" role="status" class="sheet notice">正在加载套餐和支付方式…</p>
    <div v-else-if="!plans.length" class="sheet notice">
      <p :role="error ? 'alert' : 'status'">{{ error || '暂无在售套餐，请稍后再来。' }}</p>
      <button type="button" class="secondary" @click="startOver">
        {{ error ? '重试' : '刷新套餐' }}
      </button>
    </div>

    <form v-else class="sheet checkout" :aria-busy="sending" @submit.prevent="placeOrder">
      <div class="choices">
        <p v-if="error" role="alert">{{ error }}</p>
        <fieldset :disabled="sending">
          <legend>选择套餐</legend>
          <label v-for="plan in plans" :key="plan.id" class="choice plan">
            <input v-model="planId" type="radio" name="plan" :value="plan.id" />
            <strong>{{ plan.name }}</strong>
            <span>{{ plan.durationDays }} 天</span>
            <b>{{ amount(plan.priceFen) }}</b>
          </label>
        </fieldset>
        <fieldset :disabled="sending">
          <legend>支付方式</legend>
          <div class="methods">
            <label v-for="method in methods" :key="method.channel" class="choice">
              <input
                v-model="channel"
                type="radio"
                name="channel"
                :value="method.channel"
                :disabled="!method.enabled"
              />
              {{ channelNames[method.channel] }}
              <small v-if="!method.enabled">暂不可用</small>
            </label>
          </div>
          <p v-if="!available.length" class="hint" role="status">
            当前设备暂无可用支付方式。
            <button type="button" class="secondary" @click="startOver">刷新</button>
          </p>
        </fieldset>
      </div>
      <aside v-if="selected" aria-label="订单确认">
        <h2 v-if="!mobile">确认订单</h2>
        <dl>
          <dt>购买账号</dt>
          <dd>{{ session.user?.displayName }}</dd>
          <template v-if="!mobile">
            <dt>会员套餐</dt>
            <dd>{{ selected.name }}</dd>
            <dt>会员时长</dt>
            <dd>{{ selected.durationDays }} 天</dd>
            <dt>支付方式</dt>
            <dd>{{ channel ? channelNames[channel] : '请选择' }}</dd>
          </template>
        </dl>
        <div class="total" aria-live="polite">
          订单金额 <strong>{{ amount(selected.priceFen) }}</strong>
        </div>
        <button class="primary" type="submit" :disabled="sending || !channel">
          {{ sending ? '正在创建…' : '创建订单' }}
        </button>
        <p class="hint">订单保留 30 分钟。创建订单不会扣款，支付核验成功后开通会员。</p>
      </aside>
    </form>
    <VipOrderList v-if="session.user" ref="orderList" :key="'orders-' + session.user.id" />
    <DecorationPicker
      v-if="session.user"
      :key="'decor-' + session.user.id"
      :membership="currentMembership"
      @updated="membershipStatus?.apply($event)"
    />
    <details class="hint">
      <summary>续费和到期规则</summary>
      <p>
        支付核验成功后，有效会员从原到期时间续期，已到期或首次开通从发放时间起算。每一天按 24
        小时计算。
      </p>
      <p>到期时金色昵称和专属装扮停用，发帖、评论、私聊和已有管理权限不受影响。</p>
    </details>
  </section>
</template>

<style scoped>
.vip {
  --line: #dce5eb;
  --muted: #526d7e;
  --action: var(--el-color-primary);
  font-variant-numeric: tabular-nums;
}
h1,
.choice,
.total {
  display: flex;
  align-items: center;
  gap: 0.8rem;
}
h1 .app-icon {
  width: 1.85rem;
  height: 1.85rem;
  color: #916721;
}
.sheet {
  border: 1px solid var(--line);
  border-radius: 16px;
  background: white;
}
.checkout {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(19rem, 1fr);
}
.choices,
aside,
.result,
.notice {
  padding: 2rem;
}
aside {
  border-radius: 0 16px 16px 0;
  background: #edf4f7;
}
fieldset,
legend,
dl,
dd {
  margin: 0;
  padding: 0;
  border: 0;
  min-width: 0;
}
fieldset + fieldset {
  margin-top: 1.8rem;
}
legend,
h2 {
  font-size: 1.15rem;
  font-weight: 700;
  margin-bottom: 1rem;
}
.choice {
  border-radius: 10px;
  border: 1px solid #b9ccd7;
  padding: 0.9rem 1rem;
  min-height: 3.5rem;
  cursor: pointer;
}
.choice:has(:checked) {
  border-color: var(--action);
  background: #edf6fa;
}
.choice:has(:disabled) {
  cursor: not-allowed;
  color: var(--muted);
  background: #f4f6f7;
}
.choice:hover:has(:enabled) {
  border-color: var(--action);
}
.choice:has(:focus-visible),
.detail-link:focus-visible,
button:focus-visible {
  outline: 2px solid var(--action);
  outline-offset: 3px;
}
input {
  width: 1.1rem;
  height: 1.1rem;
  margin: 0;
  flex: none;
  cursor: inherit;
  accent-color: var(--action);
}
.plan {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) 5rem 8rem;
}
.plan + .plan {
  margin-top: 0.65rem;
}
.plan strong,
dd {
  overflow-wrap: anywhere;
}
.plan span,
dt,
small,
.hint,
.notice {
  color: var(--muted);
}
.plan b,
dd {
  text-align: right;
}
.plan b {
  font-size: 1.12rem;
}
.methods {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}
.methods label {
  flex-wrap: wrap;
  row-gap: 0.3rem;
}
dl {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 1rem;
  font-size: 0.94rem;
  line-height: 1.5;
}
.total {
  justify-content: space-between;
  flex-wrap: wrap;
  margin: 1.4rem 0 1.2rem;
  padding-top: 1.2rem;
  border-top: 1px solid #cbdbe3;
}
.total strong {
  font-size: 1.6rem;
}
button {
  border: 0;
  cursor: pointer;
  font-weight: 600;
  border-radius: 9px;
  padding: 0.7rem 1rem;
  min-height: 44px;
}
.primary {
  color: white;
  background: var(--action);
}
aside .primary {
  width: 100%;
}
.primary:hover:enabled {
  background: #164867;
}
.primary:disabled {
  background: #d3e1e8;
  color: #425e70;
  cursor: not-allowed;
}
.secondary {
  background: transparent;
  color: var(--action);
}
.secondary:hover:enabled {
  background: #e8f1f6;
}
.hint {
  font-size: 0.85rem;
  line-height: 1.65;
  margin: 0.9rem 0 0;
}
.result {
  max-width: 42rem;
  margin: auto;
}
.detail-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  padding: 0 1rem;
  color: var(--action);
  font-weight: 600;
}
.receipt-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-top: 1rem;
}
@media (max-width: 540px) {
  .receipt-actions > * {
    width: 100%;
    justify-content: center;
    box-sizing: border-box;
  }
}
.result > .secondary {
  margin-top: 0.9rem;
}
.result dl {
  border-block: 1px solid var(--line);
  padding-block: 1.3rem;
}
.order-id {
  user-select: all;
}
.result [role='status'] {
  color: #815a13;
  font-weight: 600;
}
[role='alert'] {
  color: #983831;
}
@media (max-width: 760px) {
  .page-heading {
    margin-bottom: 1rem;
  }
  .checkout {
    grid-template-columns: minmax(0, 1fr);
  }
  .choices,
  aside,
  .result,
  .notice {
    padding: 1.25rem;
  }
  aside {
    border-radius: 0 0 16px 16px;
  }
  .choice {
    gap: 0.55rem;
    padding: 0.75rem;
    min-height: 3rem;
    font-size: 0.92rem;
  }
  .plan {
    grid-template-columns: auto minmax(0, 1fr) auto auto;
  }
  .plan b {
    font-size: 1rem;
  }
  fieldset + fieldset {
    margin-top: 1.25rem;
  }
  dl {
    gap: 0.6rem;
  }
  .total {
    margin-block: 0.75rem;
    padding-top: 0.75rem;
  }
}
@media (max-width: 440px) {
  .order-id {
    grid-column: 1 / -1;
    font-size: 0.875rem;
    text-align: left;
  }
}
@media (max-width: 360px) {
  .plan {
    grid-template-columns: auto minmax(0, 1fr) auto;
  }
  .plan span {
    grid-row: 2;
    grid-column: 2;
  }
}
</style>
