<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { api, type PublicUser, type CampusItem, type Decoration } from '../../api/client'
import UserAvatar from '../../components/UserAvatar.vue'
import StartChatButton from '../chat/StartChatButton.vue'
import { useSessionStore } from '../auth/session'
import { resolveDecorationTheme } from '../membership/decorations'
import { useMembershipClock } from '../membership/membershipTime'
import VipNickname from '../membership/VipNickname.vue'

const route = useRoute()
const session = useSessionStore()
const profile = ref<PublicUser>()
const campuses = ref<CampusItem[]>([])
const decorations = ref<Decoration[]>([])
const error = ref('')
const clock = useMembershipClock(() => [profile.value?.membership])
const isVip = computed(() => clock.isActive(profile.value?.membership))
const activeDecorationCode = computed(() => clock.decorationCode(profile.value?.membership))
const theme = computed(() => resolveDecorationTheme(activeDecorationCode.value, decorations.value))
const campus = computed(() => campuses.value.find((c) => c.code === profile.value?.campus)?.name)
const isOwner = computed(() => !!profile.value && profile.value.id === session.user?.id)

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
      const [user, choices, catalog] = await Promise.all([
        api.publicProfile(id),
        api.campuses(),
        api.listDecorations().catch(() => ({ items: [] as Decoration[] })),
      ])
      if (version !== request) return
      profile.value = user
      campuses.value = choices.items
      decorations.value = catalog.items
    } catch (failure) {
      if (version === request)
        error.value = failure instanceof Error ? failure.message : '资料读取失败'
    }
  },
  { immediate: true },
)
</script>

<template>
  <section
    class="public-profile"
    :class="theme ? `decorated decoration-theme--${theme.code}` : ''"
    :data-decoration="theme?.code ?? undefined"
    :style="theme ? { background: theme.surface, borderColor: theme.border } : undefined"
  >
    <p v-if="error" class="profile-state" role="alert">{{ error }}</p>
    <template v-else-if="profile">
      <div v-if="theme" class="profile-banner">
        <img :src="theme.previewPath" :alt="theme.name + '主页装扮'" />
        <span class="decoration-badge" :style="{ color: theme.bannerText }">
          VIP 主页装扮 · {{ theme.name }}
        </span>
      </div>
      <div class="profile-content">
        <div class="profile-header">
          <UserAvatar
            class="profile-avatar"
            :src="profile.avatarUrl"
            :alt="profile.displayName + '头像'"
          />
          <div class="profile-meta">
            <div class="name-line">
              <VipNickname tag="h1" :name="profile.displayName" :membership="profile.membership" />
              <span v-if="isVip" class="vip-tag">VIP</span>
            </div>
            <p class="muted">{{ campus ?? '未设置校区' }} · 账号 {{ profile.id }}</p>
          </div>
        </div>
        <div class="profile-actions">
          <StartChatButton :target-user-id="profile.id" :disabled="isOwner" />
          <template v-if="isOwner">
            <RouterLink class="owner-link" to="/vip">设置主页装扮</RouterLink>
            <RouterLink class="owner-link" to="/account">编辑账号</RouterLink>
          </template>
        </div>
        <p v-if="isOwner" class="small muted owner-note">这是你自己的主页。</p>
      </div>
    </template>
    <p v-else class="profile-state" role="status">正在读取资料…</p>
  </section>
</template>

<style scoped>
.public-profile {
  max-width: 720px;
  margin: 2rem auto;
  background: white;
  border: 1px solid #d9e3e8;
  border-radius: 16px;
  overflow: hidden;
}
.profile-state {
  padding: 2rem;
  margin: 0;
}
.profile-banner {
  position: relative;
  height: 168px;
  overflow: hidden;
  border-bottom: 1px solid #e4ebf0;
}
.profile-banner img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.decoration-badge {
  position: absolute;
  left: 1.5rem;
  bottom: 1rem;
  padding: 0.3rem 0.75rem;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.86);
  font-size: 0.78rem;
  font-weight: 600;
}
.profile-content {
  padding: 2rem;
}
.profile-header {
  display: flex;
  align-items: center;
  gap: 1.25rem;
  margin-bottom: 1.5rem;
}
.profile-avatar {
  width: 68px;
  height: 68px;
  flex-shrink: 0;
}
.profile-meta {
  min-width: 0;
}
.name-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.65rem;
}
.public-profile h1 {
  font-size: 1.85rem;
  margin: 0;
  overflow-wrap: anywhere;
}
.vip-tag {
  font-size: 0.74rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: #84590c;
  background: #fbf2db;
  border: 1px solid #ead4a1;
  border-radius: 999px;
  padding: 0.16rem 0.55rem;
}
.profile-meta p {
  margin: 0.45rem 0 0;
}
.profile-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
}
.owner-link {
  display: inline-flex;
  align-items: center;
  min-height: 40px;
  padding: 0.45rem 0.9rem;
  border: 1px solid #c5d6e0;
  border-radius: 8px;
  color: var(--el-color-primary);
  font-size: 0.88rem;
  font-weight: 600;
  text-decoration: none;
}
.owner-link:hover {
  background: #edf6fa;
  border-color: var(--el-color-primary);
}
.owner-note {
  margin: 0.9rem 0 0;
}
@media (max-width: 650px) {
  .public-profile {
    margin: 1rem auto;
  }
  .profile-banner {
    height: 124px;
  }
  .profile-content {
    padding: 1.25rem;
  }
  .profile-header {
    align-items: flex-start;
  }
  .public-profile h1 {
    font-size: 1.45rem;
  }
}
</style>
