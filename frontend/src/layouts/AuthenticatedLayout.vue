<script setup lang="ts">
import { computed, watch, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '../modules/auth/session'
import { useChatStore } from '../modules/chat/store'
import { useNotificationStore } from '../modules/notifications/store'

const session = useSessionStore()
const chat = useChatStore()
const notifications = useNotificationStore()
const route = useRoute()
const router = useRouter()
const allowed = computed(() => session.canAccessManagement(route.meta.management))
watch(
  () => session.user?.id,
  (id) => {
    if (id) {
      chat.start(id)
      notifications.start(id)
    } else {
      chat.stop()
      notifications.stop()
    }
  },
  { immediate: true },
)
watch(
  [() => session.user, allowed],
  ([user, permitted]) => {
    if (!user) void router.replace('/login')
    else if (!permitted) void router.replace('/forbidden')
  },
  { flush: 'post' },
)
onBeforeUnmount(() => {
  chat.stop()
  notifications.stop()
})
</script>

<template>
  <RouterView v-if="session.user && allowed" />
</template>
