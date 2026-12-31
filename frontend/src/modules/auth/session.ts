import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  api,
  ApiError,
  type EmailLogin,
  type EmailRegistration,
  type MembershipView,
  type PermissionSet,
  type PublicUser,
  type User,
} from '../../api/client'

export const useSessionStore = defineStore('session', () => {
  const user = ref<User | null>(null)
  const profile = ref<PublicUser | null>(null)
  const permissions = ref<PermissionSet | null>(null)
  const isAdministrator = computed(
    () => user.value?.status === 'ACTIVE' && permissions.value?.administrator === true,
  )
  const canModerate = computed(
    () =>
      user.value?.status === 'ACTIVE' &&
      !!(permissions.value?.administrator || permissions.value?.moderatedBoardIds.length),
  )
  function canModerateBoard(boardId: number) {
    return (
      user.value?.status === 'ACTIVE' &&
      !!(permissions.value?.administrator || permissions.value?.moderatedBoardIds.includes(boardId))
    )
  }
  function canAccessManagement(area?: 'moderator' | 'administrator') {
    return !area || (area === 'administrator' ? isAdministrator.value : canModerate.value)
  }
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

  function applyMembership(userId: number, membership: MembershipView) {
    if (user.value?.id === userId && profile.value?.id === userId) {
      profile.value = { ...profile.value, membership }
    }
  }

  async function restore() {
    try {
      const [current, details, roles] = await Promise.all([
        api.me(),
        api.myProfile(),
        api.permissions(),
      ])
      user.value = current
      applyProfile(details)
      permissions.value = roles
    } catch (error) {
      user.value = null
      profile.value = null
      permissions.value = null
      if (!(error instanceof ApiError && error.status === 401)) throw error
    }
  }

  async function login(userId: number) {
    profile.value = null
    permissions.value = null
    user.value = await api.devLogin(userId)
  }

  async function loginEmail(input: EmailLogin) {
    const account = await api.loginEmail(input)
    profile.value = null
    permissions.value = null
    user.value = account
  }

  async function registerEmail(input: EmailRegistration) {
    const account = await api.registerEmail(input)
    profile.value = null
    permissions.value = null
    user.value = account
  }

  async function logout() {
    await api.logout()
    user.value = null
    profile.value = null
    permissions.value = null
  }

  return {
    user,
    profile,
    permissions,
    isAdministrator,
    canAccessManagement,
    canModerate,
    canModerateBoard,
    avatarUrl,
    applyProfile,
    applyAvatar,
    applyMembership,
    restore,
    login,
    logout,
    loginEmail,
    registerEmail,
  }
})
