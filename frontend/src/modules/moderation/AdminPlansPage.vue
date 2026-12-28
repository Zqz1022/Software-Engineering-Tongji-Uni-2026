<script setup lang="ts">
import { ref, watch } from 'vue'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useAdminData } from './useAdminData'
import PlanEditor from './AdminPlanEditor.vue'
import './admin.css'
const { data, error, loading, saving, retry, run } = useAdminData(api.adminPlans)
const editingId = ref<number>()
const creating = ref(false)
function close() {
  editingId.value = undefined
  creating.value = false
}
watch(retry, close)
function edit(id?: number) {
  close()
  editingId.value = id
  creating.value = id === undefined
}
async function save(input: components['schemas']['PlanInput']) {
  const id = editingId.value
  if (await run(() => (id ? api.updatePlan(id, input) : api.createPlan(input)), '套餐设置已保存。'))
    close()
}
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>VIP 套餐</h1>
        <p class="muted">维护购买套餐的价格、时长和上下架状态。</p>
      </div>
      <div class="admin-actions">
        <button :disabled="saving || loading || !data" @click="edit()">创建套餐</button>
        <button :disabled="saving || loading" @click="retry++">刷新</button>
      </div>
    </header>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data">
      <PlanEditor v-if="creating" :saving="saving" @save="save" @cancel="close" />
      <p v-if="!data.items.length" role="status">暂无套餐，可以先创建并检查配置后上架。</p>
      <ul class="admin-cards">
        <li v-for="plan in data.items" :key="plan.id" class="admin-card">
          <h2>{{ plan.name }}</h2>
          <p>
            ¥{{ (plan.priceFen / 100).toFixed(2) }} · {{ plan.durationDays }} 天 ·
            {{ plan.enabled ? '已上架' : '已下架' }}
          </p>
          <PlanEditor
            v-if="editingId === plan.id"
            :plan="plan"
            :saving="saving"
            @save="save"
            @cancel="close"
          />
          <button v-else :disabled="saving" @click="edit(plan.id)">编辑套餐</button>
        </li>
      </ul>
    </template>
  </section>
</template>
