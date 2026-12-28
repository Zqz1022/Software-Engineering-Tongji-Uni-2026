<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api } from '../../api/client'
import { useAdminData } from './useAdminData'
import { formatExpiry } from './membershipExpiry'
import './admin.css'
const route = useRoute(),
  router = useRouter()
const orderId = ref(String(route.query.orderId ?? ''))
const page = computed(() => Number(route.query.page ?? 1))
const buyerId = computed(() => String(route.query.buyerId ?? ''))
const { data, error, loading, retry } = useAdminData(() =>
  api.adminOrders({
    page: page.value,
    buyerId: buyerId.value,
    orderId: String(route.query.orderId ?? ''),
  }),
)
watch(
  () => route.query.orderId,
  (value) => {
    orderId.value = String(value ?? '')
  },
)
const payment: Record<string, string> = {
  PENDING: '待支付',
  SUCCEEDED: '支付成功',
  CLOSED: '已关闭',
}
const channel: Record<string, string> = { ALIPAY: '支付宝', WECHAT_PAY: '微信支付' }
async function filter() {
  const target = {
    path: route.path,
    query: {
      ...(buyerId.value ? { buyerId: buyerId.value } : {}),
      ...(orderId.value.trim() ? { orderId: orderId.value.trim() } : {}),
    },
  }
  if (router.resolve(target).fullPath === route.fullPath) retry.value++
  else await router.push(target)
}
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>充值订单</h1>
        <p class="muted">查看购买记录和支付结果。订单详情按下单时的套餐显示。</p>
      </div>
      <button :disabled="loading" @click="retry++">刷新</button>
    </header>
    <p v-if="buyerId">
      正在查看{{ data?.items[0]?.buyerDisplayName ?? '所选账号' }}的订单。
      <RouterLink to="/admin/membership/orders">查看全部订单</RouterLink>
    </p>
    <p v-else class="muted">
      按购买人查询：在<RouterLink to="/admin/users">用户与角色</RouterLink
      >中搜索昵称，选择“查看充值订单”。
    </p>
    <form class="admin-tools" @submit.prevent="filter">
      <label
        >订单号<input
          v-model="orderId"
          placeholder="输入完整订单号"
          maxlength="32"
          pattern="[a-f0-9]{32}"
      /></label>
      <button :disabled="loading">筛选</button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data">
      <p v-if="!data.items.length" role="status">没有匹配的充值订单。</p>
      <ul class="admin-cards">
        <li v-for="order in data.items" :key="order.id" class="admin-card">
          <h2>{{ order.buyerDisplayName }} · {{ order.plan.name }}</h2>
          <p>
            ¥{{ (order.plan.priceFen / 100).toFixed(2) }} · {{ order.plan.durationDays }} 天 ·
            {{ channel[order.channel] }}
          </p>
          <p>
            {{ payment[order.paymentStatus] }} ·
            {{ order.grantStatus === 'GRANTED' ? '权益已发放' : '权益未发放' }}
          </p>
          <p>订单号：{{ order.id }}</p>
          <details>
            <summary>查看订单详情</summary>
            <p>下单时间（北京时间）：{{ formatExpiry(order.createdAt) }}</p>
            <p>支付截止时间（北京时间）：{{ formatExpiry(order.expiresAt) }}</p>
            <p>
              支付时间（北京时间）：{{ order.paidAt ? formatExpiry(order.paidAt) : '尚未支付' }}
            </p>
            <p>
              发放时间（北京时间）：{{
                order.grantedAt ? formatExpiry(order.grantedAt) : '尚未发放'
              }}
            </p>
            <p>
              本次发放后的到期时间（北京时间）：{{
                order.grantedUntil ? formatExpiry(order.grantedUntil) : '尚未发放'
              }}
            </p>
            <p class="muted">这是本次订单的发放记录；账号当前期限可能因续费或管理员调整而变化。</p>
            <RouterLink
              :to="{ path: '/admin/membership/orders', query: { buyerId: order.buyerId } }"
              >查看该账号全部订单</RouterLink
            >
          </details>
        </li>
      </ul>
      <nav class="admin-pagination" aria-label="订单分页">
        <RouterLink v-if="page > 1" :to="{ query: { ...route.query, page: page - 1 } }"
          >上一页</RouterLink
        >
        <span
          >第 {{ page }} 页 / 共 {{ Math.max(1, Math.ceil(data.total / data.size)) }} 页 · 共
          {{ data.total }} 条</span
        >
        <RouterLink
          v-if="page * data.size < data.total"
          :to="{ query: { ...route.query, page: page + 1 } }"
          >下一页</RouterLink
        >
      </nav>
    </template>
  </section>
</template>
