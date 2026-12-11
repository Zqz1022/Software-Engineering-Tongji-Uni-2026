<script setup lang="ts">
import { ref } from 'vue'
import { ElButton } from 'element-plus'
import { useRouter } from 'vue-router'
import { useChatStore } from './store'
const props = defineProps<{ targetUserId: number; disabled?: boolean }>()
const busy = ref(false)
const error = ref('')
const chat = useChatStore()
const router = useRouter()
async function open() {
  if (busy.value || props.disabled) return
  busy.value = true
  error.value = ''
  try {
    const c = await chat.open(props.targetUserId)
    await router.push(`/chat/${c.id}`)
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '打开私聊失败'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <span
    ><el-button :loading="busy" :disabled="disabled" @click="open">私聊</el-button
    ><span v-if="error" role="alert">{{ error }}</span></span
  >
</template>
