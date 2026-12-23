<script setup lang="ts">
import { ref } from 'vue'
import type { components } from '../../api/schema'
const props = defineProps<{ board?: components['schemas']['BoardAdmin']; saving: boolean }>()
const emit = defineEmits<{
  save: [input: components['schemas']['BoardCreate']]
  cancel: []
}>()
const id = props.board?.id
const code = ref(props.board?.code ?? '')
const name = ref(props.board?.name ?? '')
const description = ref(props.board?.description ?? '')
const sortOrder = ref(props.board?.sortOrder ?? 0)
const enabled = ref(props.board?.enabled ?? true)
const reason = ref('')
function save() {
  emit('save', {
    code: code.value,
    name: name.value,
    description: description.value,
    sortOrder: sortOrder.value,
    enabled: enabled.value,
    reason: reason.value,
  })
}
</script>
<template>
  <form class="admin-editor" @submit.prevent="save">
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
      <button class="primary" :disabled="saving || !name.trim() || !reason.trim()">确认保存</button
      ><button type="button" :disabled="saving" @click="emit('cancel')">取消</button>
    </div>
  </form>
</template>
