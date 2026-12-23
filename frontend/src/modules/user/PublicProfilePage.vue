<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { api, type PublicUser, type CampusItem } from '../../api/client'
import UserAvatar from '../../components/UserAvatar.vue'
import StartChatButton from '../chat/StartChatButton.vue'
import { useSessionStore } from '../auth/session'
import { useGoldName } from '../membership/membershipTime'
const route = useRoute()
const session = useSessionStore()
const profile = ref<PublicUser>()
const showGold = useGoldName(() => [profile.value?.membership])
const campuses = ref<CampusItem[]>([])
const error = ref('')
const campus = computed(() => campuses.value.find((c) => c.code === profile.value?.campus)?.name)
let request = 0
onBeforeUnmount(() => {
  request++
})
watch(
  () => route.params.userId,
  async (value) => {
    const version = ++request
    profile.value = undefined
    error.value = ''
    const id = Number(value)
    if (!Number.isSafeInteger(id) || id < 1) {
      error.value = '账号编号不正确'
      return
    }
    try {
      const [user, choices] = await Promise.all([api.publicProfile(id), api.campuses()])
      if (version !== request) return
      profile.value = user
      campuses.value = choices.items
    } catch (failure) {
      if (version === request)
        error.value = failure instanceof Error ? failure.message : '资料读取失败'
    }
  },
  { immediate: true },
)
</script>
<template>
  <section class="public-profile">
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-else-if="profile"
      ><UserAvatar :src="profile.avatarUrl" :alt="profile.displayName + '头像'" />
      <h1 :class="{ gold: showGold(profile.membership) }">{{ profile.displayName }}</h1>
      <p class="muted">{{ campus ?? '未设置校区' }} · 账号 {{ profile.id }}</p>
      <StartChatButton :target-user-id="profile.id" :disabled="profile.id === session.user?.id" />
      <p v-if="profile.id === session.user?.id" class="small muted">这是你自己的主页。</p></template
    >
    <p v-else role="status">正在读取资料…</p>
  </section>
</template>
<style scoped>
.public-profile {
  max-width: 680px;
  margin: 2rem auto;
  padding: 2rem;
  background: white;
  border: 1px solid #d9e3e8;
  border-radius: 10px;
}
.public-profile h1 {
  font-size: 2rem;
  margin: 1rem 0;
}
.gold {
  color: #9b6a10;
}
</style>
