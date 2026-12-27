<script setup lang="ts">
import type { Order } from '../../api/client'
import { paymentStates, grantStates } from './orderFormat'
defineProps<{ order: Order }>()
</script>
<template>
  <div class="badges">
    <span :class="order.paymentStatus">{{ paymentStates[order.paymentStatus] }}</span>
    <span :class="order.grantStatus">{{ grantStates[order.grantStatus] }}</span>
  </div>
</template>
<style scoped>
.badges {
  display: flex;
  gap: 0.45rem;
  flex-wrap: wrap;
}
span {
  background: #f5f7f8;
  color: #526d7e;
  padding: 0.24rem 0.65rem;
  border-radius: 1rem;
  font-size: 0.875rem;
  font-weight: 600;
}
.PENDING {
  color: #1d5a7a;
  background: #edf4f7;
}
.SUCCEEDED,
.GRANTED {
  color: #91620d;
  background: #fdf6e7;
}
</style>
