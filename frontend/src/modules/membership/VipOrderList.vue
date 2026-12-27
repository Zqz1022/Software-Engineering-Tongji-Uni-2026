<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { api, type OrderPage } from '../../api/client'
import { useSessionStore } from '../auth/session'
import { useOrderAccess } from './useVipOrder'
import { amount, beijingTime, channelNames } from './orderFormat'
import OrderBadges from './OrderBadges.vue'

const session = useSessionStore()
const denied = useOrderAccess()
const result = ref<OrderPage>()
const loading = ref(false)
const failed = ref(false)
const page = ref(1)
const size = 10
let version = 0

async function reload(target = 1) {
  const current = ++version
  result.value = undefined
  failed.value = false
  page.value = target
  const buyer = session.user?.id
  loading.value = buyer !== undefined
  if (buyer === undefined) return
  const isCurrent = () => current === version && buyer === session.user?.id
  try {
    const data = await api.listOrders(target, size)
    if (isCurrent()) result.value = data
  } catch (cause) {
    if (isCurrent() && !denied(cause)) failed.value = true
  } finally {
    if (isCurrent()) loading.value = false
  }
}

watch(
  () => session.user?.id,
  () => reload(),
  { immediate: true },
)
onBeforeUnmount(() => {
  version++
})
defineExpose({ reload })
</script>
<template>
  <section class="orders panel" aria-labelledby="orders-title" :aria-busy="loading">
    <header class="row">
      <h2 id="orders-title">我的充值订单</h2>
      <button type="button" :disabled="loading" @click="reload(page)">刷新列表</button>
    </header>
    <p v-if="loading" class="feedback note" role="status">正在加载订单…</p>
    <div v-else-if="failed" class="feedback row" role="alert">
      订单列表加载失败，请重试。<button type="button" @click="reload(page)">重试</button>
    </div>
    <template v-else-if="result">
      <p v-if="!result.items.length" class="feedback note" role="status">
        暂无充值订单，选择上方套餐即可创建。
      </p>
      <ul v-else>
        <li v-for="item in result.items" :key="item.id">
          <div>
            <strong>{{ item.plan.name }} · {{ item.plan.durationDays }} 天</strong>
            <small
              >{{ channelNames[item.channel] }} ·
              {{ beijingTime(item.createdAt) }}（北京时间）</small
            >
            <small>订单号 {{ item.id }}</small>
          </div>
          <b>{{ amount(item.plan.priceFen) }}</b>
          <OrderBadges :order="item" />
          <RouterLink :to="'/vip/orders/' + item.id">查看详情</RouterLink>
        </li>
      </ul>
      <nav v-if="result.total > size" aria-label="订单分页" class="row">
        <button type="button" :disabled="page === 1" @click="reload(page - 1)">上一页</button>
        <span
          >第 {{ page }} / {{ Math.ceil(result.total / size) }} 页 · 共 {{ result.total }} 笔</span
        >
        <button type="button" :disabled="page * size >= result.total" @click="reload(page + 1)">
          下一页
        </button>
      </nav>
    </template>
  </section>
</template>
<style scoped src="./orderView.css"></style>
<style scoped>
ul {
  list-style: none;
  margin: 1rem 0 0;
  padding: 0;
}
li {
  display: grid;
  align-items: center;
  grid-template-columns: minmax(0, 1fr) auto auto auto;
  gap: 1.5rem;
  padding: 1rem 0;
  border-top: 1px solid #dce5eb;
}
li:last-child {
  padding-bottom: 0;
}
small {
  display: block;
  margin-top: 0.25rem;
}
nav {
  margin-top: 1rem;
  border-top: 1px solid #dce5eb;
  padding-top: 1rem;
}
@media (max-width: 800px) {
  li {
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 0.5rem;
  }
  li > div:first-child {
    grid-column: 1/-1;
  }
  li > b {
    grid-column: 1/-1;
  }
  nav span {
    order: -1;
    width: 100%;
    text-align: center;
  }
}
</style>
