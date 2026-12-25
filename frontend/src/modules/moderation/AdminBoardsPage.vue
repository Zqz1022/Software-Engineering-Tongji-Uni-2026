<script setup lang="ts">
import { ref, watch } from 'vue'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { useAdminData } from './useAdminData'
import BoardEditor from './AdminBoardEditor.vue'
import './admin.css'
const { data, error, loading, saving, retry, run } = useAdminData(api.adminBoards)
const editingId = ref<number>(),
  creating = ref(false),
  deletingId = ref<number>(),
  reason = ref('')
function close() {
  editingId.value = undefined
  deletingId.value = undefined
  creating.value = false
  reason.value = ''
}
watch(retry, close)
function edit(id?: number) {
  close()
  editingId.value = id
  creating.value = id === undefined
}
async function save(input: components['schemas']['BoardCreate']) {
  const id = editingId.value
  const { code, ...update } = input
  if (
    await run(
      () => (id ? api.updateBoard(id, update) : api.createBoard({ code, ...update })),
      '板块设置已保存。',
    )
  )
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
    (await run(() => api.deleteBoard(id, { reason: reason.value }), '板块已删除。'))
  )
    close()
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
        <button :disabled="saving" @click="edit()">创建板块</button>
        <button :disabled="saving || loading" @click="retry++">刷新</button>
      </div>
    </header>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="loading" role="status">正在加载…</p>
    <template v-else-if="data">
      <BoardEditor v-if="creating" :saving="saving" @save="save" @cancel="close" />
      <p v-if="!data.items.length" role="status">暂无板块。</p>
      <ul class="admin-cards">
        <li v-for="board in data.items" :key="board.id" class="admin-card">
          <h2>{{ board.name }}</h2>
          <p>{{ board.description || '暂无介绍' }}</p>
          <p class="muted">
            {{ board.enabled ? '已启用' : '已停用' }} · 展示顺序 {{ board.sortOrder }}
          </p>
          <BoardEditor
            v-if="editingId === board.id"
            :board="board"
            :saving="saving"
            @save="save"
            @cancel="close"
          />
          <form v-else-if="deletingId === board.id" class="admin-editor" @submit.prevent="remove">
            <h3>删除板块：{{ board.name }}</h3>
            <p>
              删除后不再出现在板块列表，也无法重新启用；历史帖子、举报和审计记录保留。该板块的版主授权将移除。
            </p>
            <label>删除理由<textarea v-model="reason" required maxlength="1000" /></label>
            <div class="admin-actions">
              <button class="danger" :disabled="saving || !reason.trim()">确认删除</button>
              <button type="button" :disabled="saving" @click="close">取消</button>
            </div>
          </form>
          <div v-else class="admin-actions">
            <button :disabled="saving" @click="edit(board.id)">编辑板块</button>
            <button
              v-if="!board.enabled"
              class="danger"
              :disabled="saving"
              @click="confirmDelete(board.id)"
            >
              删除板块
            </button>
          </div>
        </li>
      </ul>
    </template>
  </section>
</template>
