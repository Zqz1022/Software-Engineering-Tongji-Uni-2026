<script setup lang="ts">
import { ref, watch } from 'vue'
import AppIcon from './AppIcon.vue'

const props = withDefaults(defineProps<{ src?: string | null; alt?: string }>(), {
  alt: '账号头像',
})
const emit = defineEmits<{ error: [] }>()
const failed = ref(false)
watch(
  () => props.src,
  () => {
    failed.value = false
  },
)
function onError() {
  failed.value = true
  emit('error')
}
</script>

<template>
  <span class="avatar user-avatar">
    <img
      v-if="src && !failed"
      :src="src"
      :alt="alt"
      referrerpolicy="no-referrer"
      @error="onError"
    />
    <span v-else class="avatar-fallback" role="img" :aria-label="alt + '（默认）'"
      ><AppIcon name="account"
    /></span>
  </span>
</template>

<style scoped>
.user-avatar {
  overflow: hidden;
}
.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.avatar-fallback {
  display: grid;
  place-items: center;
}
</style>
