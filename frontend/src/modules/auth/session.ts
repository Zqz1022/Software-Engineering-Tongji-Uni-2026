import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api, ApiError, type PublicUser, type User } from '../../api/client'

export const useSessionStore = defineStore('session', () => {
  const user = ref<User | null>(null)
  const profile = ref<PublicUser | null>(null)
  const avatarUrl = computed(() =>
    user.value && profile.value?.id === user.value.id ? profile.value.avatarUrl : null,
  )

  function applyProfile(value: PublicUser) {
    if (user.value?.id !== value.id) return
    profile.value = value
    user.value.displayName = value.displayName
  }

  function applyAvatar(userId: number, url: string) {
    if (user.value?.id === userId && profile.value?.id === userId) profile.value.avatarUrl = url
  }

  async function restore() {
    try {
      const [current, details] = await Promise.all([api.me(), api.myProfile()])
      user.value = current
      applyProfile(details)
    } catch (error) {
      user.value = null
      profile.value = null
      if (!(error instanceof ApiError && error.status === 401)) throw error
    }
  }

  async function login(userId: number) {
    profile.value = null
    user.value = await api.devLogin(userId)
  }

  async function logout() {
    await api.logout()
    user.value = null
    profile.value = null
  }

  return { user, profile, avatarUrl, applyProfile, applyAvatar, restore, login, logout }
})
