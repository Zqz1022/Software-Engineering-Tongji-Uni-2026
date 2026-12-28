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
const deletingId = ref<number>()
const reason = ref('')
function close() {
  editingId.value = undefined
  creating.value = false
  deletingId.value = undefined
  reason.value = ''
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
function confirmDelete(id: number) {
  close()
  deletingId.value = id
}
async function remove() {
  const id = deletingId.value
  if (
    id &&
    reason.value.trim() &&
    (await run(() => api.deletePlan(id, { reason: reason.value.trim() }), '套餐已删除。'))
  )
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
          <form v-else-if="deletingId === plan.id" class="admin-editor" @submit.prevent="remove">
            <h3>删除套餐：{{ plan.name }}</h3>
            <p>删除后不再出现在套餐列表，无法重新上架；历史订单与已开通的会员权益保留。</p>
            <label
              >删除理由<textarea v-model="reason" required maxlength="1000" :disabled="saving" />
            </label>
            <div class="admin-actions">
              <button class="danger" :disabled="saving || !reason.trim()">确认删除</button>
              <button type="button" :disabled="saving" @click="close">取消</button>
            </div>
          </form>
          <div v-else class="admin-actions">
            <button :disabled="saving" @click="edit(plan.id)">编辑套餐</button>
            <button
              v-if="!plan.enabled"
              class="danger"
              :disabled="saving"
              @click="confirmDelete(plan.id)"
            >
              删除套餐
            </button>
          </div>
        </li>
      </ul>
    </template>
  </section>
</template>
