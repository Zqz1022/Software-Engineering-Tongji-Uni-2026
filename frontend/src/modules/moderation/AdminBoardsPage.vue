<script setup lang="ts">
import { ref } from 'vue'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useAdminData } from './useAdminData'
import './admin.css'
type Board = components['schemas']['BoardAdmin']
const { data, error, loading, saving, retry, run } = useAdminData(api.adminBoards)
const editing = ref(false),
  id = ref<number>(),
  code = ref(''),
  name = ref(''),
  description = ref(''),
  sortOrder = ref(0),
  enabled = ref(true),
  reason = ref('')
function edit(board?: Board) {
  editing.value = true
  id.value = board?.id
  code.value = board?.code ?? ''
  name.value = board?.name ?? ''
  description.value = board?.description ?? ''
  sortOrder.value = board?.sortOrder ?? 0
  enabled.value = board?.enabled ?? true
  reason.value = ''
}
async function save() {
  const input = {
    name: name.value,
    description: description.value,
    sortOrder: sortOrder.value,
    enabled: enabled.value,
    reason: reason.value,
  }
  const target = id.value
  if (
    await run(
      () =>
        target ? api.updateBoard(target, input) : api.createBoard({ code: code.value, ...input }),
      '板块设置已保存。',
    )
  )
    editing.value = false
}
</script>
<template>
  <section class="admin-page" :aria-busy="loading">
    <header>
      <div>
        <h1>板块管理</h1>
        <p class="muted">维护板块信息、展示顺序和启用状态。</p>
      </div>
      <div class="admin-actions">
        <button :disabled="saving" @click="edit()">创建板块</button
        ><button :disabled="saving || loading" @click="retry++">刷新</button>
      </div>
    </header>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data">
      <form v-if="editing" class="admin-editor" @submit.prevent="save">
        <h2>{{ id ? '编辑板块' : '创建板块' }}</h2>
        <label
          >板块代码<input
            v-model="code"
            :disabled="!!id"
            required
            pattern="[a-z][a-z0-9-]{0,39}"
            maxlength="40"
          /><span class="muted">小写字母开头，可含数字和连字符，创建后固定。</span></label
        >
        <label>板块名称<input v-model="name" required maxlength="80" /></label>
        <label>板块介绍<textarea v-model="description" maxlength="255" /></label>
        <label
          >展示顺序<input
            v-model.number="sortOrder"
            type="number"
            required
            min="0"
            max="10000"
            step="1"
          /><span class="muted">数字较小的板块排在前面。</span></label
        >
        <label class="check"><input v-model="enabled" type="checkbox" />启用板块</label>
        <p v-if="!enabled" class="muted">停用后用户无法浏览或发布该板块内容，历史数据保留。</p>
        <label>操作理由<textarea v-model="reason" required maxlength="1000" /></label>
        <div class="admin-actions">
          <button class="primary" :disabled="saving || !name.trim() || !reason.trim()">
            确认保存</button
          ><button type="button" :disabled="saving" @click="editing = false">取消</button>
        </div>
      </form>
      <ul class="admin-cards">
        <li v-for="board in data.items" :key="board.id" class="admin-card">
          <h2>{{ board.name }}</h2>
          <p>{{ board.description || '暂无介绍' }}</p>
          <p class="muted">
            {{ board.enabled ? '已启用' : '已停用' }} · 展示顺序 {{ board.sortOrder }}
          </p>
          <button :disabled="saving" @click="edit(board)">编辑板块</button>
        </li>
      </ul>
    </template>
  </section>
</template>
