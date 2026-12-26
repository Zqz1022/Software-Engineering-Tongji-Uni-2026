<script setup lang="ts">
import { computed } from 'vue'
import type { Checkout, Order } from '../../api/client'
import { amount, beijingTime } from './orderFormat'
import { encodeQrMatrix } from './qrCode'

const props = defineProps<{ checkout: Checkout; order: Order; checking?: boolean }>()
defineEmits<{ check: []; close: [] }>()
const qr = computed(() => {
  if (new TextEncoder().encode(props.checkout.url).length > 213) return null
  const matrix = encodeQrMatrix(props.checkout.url)
  const size = matrix.length + 8
  const path = matrix
    .map((line, row) =>
      line
        .map((dark, col) => (dark ? 'M' + (col + 4) + ' ' + (row + 4) + 'h1v1h-1z' : ''))
        .join(''),
    )
    .join('')
  return { viewBox: '0 0 ' + size + ' ' + size, path }
})
</script>
<template>
  <section class="wechat-qr" aria-label="微信扫码支付">
    <h3>请使用微信扫一扫完成支付</h3>
    <svg
      v-if="qr"
      role="img"
      aria-label="微信支付二维码"
      :viewBox="qr.viewBox"
      shape-rendering="crispEdges"
    >
      <rect width="100%" height="100%" fill="white" />
      <path :d="qr.path" fill="#17354a" />
    </svg>
    <p v-else role="alert">二维码链接过长，无法显示。请在手机上打开订单详情，使用微信支付。</p>
    <strong>{{ amount(order.plan.priceFen) }} CNY</strong>
    <p>支付截止：{{ beijingTime(checkout.expiresAt) }}（北京时间）</p>
    <details>
      <summary>查看原始二维码链接</summary>
      <code>{{ checkout.url }}</code>
    </details>
    <div class="qr-actions">
      <button type="button" :disabled="checking" @click="$emit('check')">
        已完成支付，核对结果
      </button>
      <button type="button" @click="$emit('close')">关闭二维码</button>
    </div>
    <p>
      扫码支付完成后，请点击「已完成支付，核对结果」由服务端确认订单与会员期限；关闭二维码不会取消订单。
    </p>
  </section>
</template>
<style scoped>
.wechat-qr {
  min-width: 0;
  margin-block: 1rem;
  padding: 1rem;
  border: 1px solid #dce5eb;
  border-radius: 12px;
  background: #f5f7f8;
  color: #17354a;
  text-align: center;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
h3 {
  margin: 0;
  font-size: 1rem;
}
h3::before {
  content: '';
  display: inline-block;
  border-radius: 50%;
  width: 8px;
  height: 8px;
  margin-right: 0.5rem;
  background: #07c160;
  vertical-align: middle;
}
svg {
  display: block;
  width: min(100%, 240px);
  margin: 1rem auto;
}
strong {
  font-size: 1.4rem;
}
p,
code {
  font-size: 0.875rem;
  color: #526d7e;
  line-height: 1.65;
  margin: 0.5rem 0 0;
}
summary {
  color: #1d5a7a;
  cursor: pointer;
  line-height: 44px;
}
code {
  display: block;
  overflow-wrap: anywhere;
  user-select: all;
  background: #edf4f7;
  padding: 0.5rem;
}
.qr-actions {
  margin-top: 0.75rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  justify-content: center;
}
button {
  min-height: 44px;
  padding: 0.6rem 1rem;
  font: inherit;
  font-weight: 600;
  border: 1px solid #dce5eb;
  border-radius: 8px;
  background: white;
  color: #1d5a7a;
  cursor: pointer;
}
button:first-child {
  background: #1d5a7a;
  color: white;
  border-color: #1d5a7a;
}
button:disabled {
  opacity: 0.65;
  cursor: wait;
}
:is(summary, button):focus-visible {
  outline: 3px solid #1d5a7a;
  outline-offset: 3px;
}
@media (max-width: 540px) {
  button {
    width: 100%;
  }
}
</style>
