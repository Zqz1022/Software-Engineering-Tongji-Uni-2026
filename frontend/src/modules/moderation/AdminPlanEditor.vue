<script setup lang="ts">
import { computed, ref } from 'vue'
import type { components } from '../../api/schema'
const props = defineProps<{ plan?: components['schemas']['Plan']; saving: boolean }>()
const emit = defineEmits<{ save: [components['schemas']['PlanInput']]; cancel: [] }>()
const name = ref(props.plan?.name ?? '')
const price = ref(props.plan ? (props.plan.priceFen / 100).toFixed(2) : '')
const days = ref(String(props.plan?.durationDays ?? 30))
const enabled = ref(props.plan?.enabled ?? false)
const reason = ref('')
// Parse decimal yuan without rounding a fractional fen or silently changing the price.
const priceFen = computed(() => {
  if (!/^\d+(\.\d{1,2})?$/.test(price.value)) return 0
  const [yuan = '0', fen = ''] = price.value.split('.')
  return Number(yuan) * 100 + Number(fen.padEnd(2, '0'))
})
const valid = computed(
  () =>
    name.value.trim().length > 0 &&
    priceFen.value >= 1 &&
    priceFen.value <= 100000000 &&
    /^\d+$/.test(days.value) &&
    Number(days.value) >= 1 &&
    Number(days.value) <= 3650 &&
    reason.value.trim().length > 0,
)
function save() {
  if (!valid.value || props.saving) return
  emit('save', {
    name: name.value.trim(),
    priceFen: priceFen.value,
    currency: 'CNY',
    durationDays: Number(days.value),
    enabled: enabled.value,
    reason: reason.value.trim(),
  })
}
</script>
<template>
  <form class="admin-editor" @submit.prevent="save">
    <h3>{{ plan ? '编辑套餐' : '创建套餐' }}</h3>
    <label>套餐名称<input v-model="name" maxlength="60" required :disabled="saving" /></label>
    <label
      >价格（元）<input
        v-model="price"
        inputmode="decimal"
        placeholder="例如：10.00"
        required
        :disabled="saving"
    /></label>
    <p class="muted">人民币，最多两位小数，范围 0.01—1,000,000.00 元。</p>
    <label
      >有效时长（天）<input v-model="days" inputmode="numeric" required :disabled="saving"
    /></label>
    <label class="check"
      ><input v-model="enabled" type="checkbox" :disabled="saving" />上架套餐</label
    >
    <p class="muted">修改只影响之后的新订单；已有订单按原价格和时长继续支付、发放权益。</p>
    <label
      >操作理由<textarea v-model="reason" required maxlength="1000" :disabled="saving" />
    </label>
    <div class="admin-actions">
      <button class="primary" :disabled="saving || !valid">
        {{ saving ? '正在保存…' : '确认保存' }}
      </button>
      <button type="button" :disabled="saving" @click="emit('cancel')">取消</button>
    </div>
  </form>
</template>
