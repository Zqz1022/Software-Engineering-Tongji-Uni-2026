import { ref } from 'vue'
import { defineStore } from 'pinia'
import { api, ApiError } from '../../api/client'

export const useNotificationStore = defineStore('notifications', () => {
  const unreadCount = ref(0)
  let owner = 0
  let sequence = 0
  let timer: ReturnType<typeof setInterval> | undefined
  async function refresh() {
    if (!owner) return
    const current = ++sequence
    try {
      const result = await api.notificationUnread()
      if (current === sequence) unreadCount.value = result.unreadCount
    } catch (error) {
      if (current === sequence && error instanceof ApiError && [401, 403].includes(error.status))
        stop()
    }
  }
  function onVisible() {
    if (!document.hidden) void refresh()
  }
  function stop() {
    owner = 0
    sequence++
    unreadCount.value = 0
    if (timer) clearInterval(timer)
    timer = undefined
    document.removeEventListener('visibilitychange', onVisible)
  }
  function start(userId: number) {
    if (owner === userId) return
    stop()
    owner = userId
    void refresh()
    timer = setInterval(onVisible, 30_000)
    document.addEventListener('visibilitychange', onVisible)
  }
  return { unreadCount, start, stop, refresh }
})
