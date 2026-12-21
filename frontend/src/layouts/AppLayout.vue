<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue'
import {
  ElAlert,
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  type DropdownInstance,
} from 'element-plus'
import { useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import UserAvatar from '../components/UserAvatar.vue'
import { useSessionStore } from '../modules/auth/session'
import { useChatStore } from '../modules/chat/store'
import { useNotificationStore } from '../modules/notifications/store'

const router = useRouter()
const session = useSessionStore()
const chat = useChatStore()
const notifications = useNotificationStore()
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
onBeforeUnmount(() => {
  chat.stop()
  notifications.stop()
})
const error = ref('')
const loggingOut = ref(false)
const accountDropdown = ref<DropdownInstance>()
const accountTrigger = ref<HTMLButtonElement>()
const navigation = [
  { to: '/', label: '广场' },
  { to: '/chat', label: '聊天' },
  { to: '/vip', label: 'VIP' },
  { to: '/notifications', label: '系统消息' },
]

function closeAccountMenu() {
  accountDropdown.value?.handleClose()
  accountTrigger.value?.focus()
}

async function handleAccountCommand(command: string) {
  if (command === 'account' || command === 'reports' || command === 'moderation') {
    await router.push('/' + command)
    return
  }
  if (command !== 'logout' || loggingOut.value) return
  loggingOut.value = true
  error.value = ''
  try {
    await session.logout()
    await router.replace('/login')
  } catch {
    error.value = '退出失败，请重试。'
  } finally {
    loggingOut.value = false
  }
}
</script>

<template>
  <div class="app-layout">
    <a class="skip-link" href="#main-content">跳转到主要内容</a>
    <header class="app-header">
      <div class="topbar">
        <RouterLink class="brand" to="/" aria-label="同济校园论坛首页">
          <span class="brand-mark" aria-hidden="true">同</span>
          <span>同济校园论坛</span>
        </RouterLink>
        <nav class="primary-nav" aria-label="主要导航">
          <RouterLink
            v-for="item in navigation"
            :key="item.to"
            :to="item.to"
            class="nav-link"
            exact-active-class="nav-link--active"
          >
            {{ item.label }}
            <span
              v-if="item.to === '/chat' && chat.totalUnread"
              class="nav-unread"
              :aria-label="`${chat.totalUnread} 条未读私信`"
              >{{ chat.totalUnread }}</span
            >
            <span
              v-if="item.to === '/notifications' && notifications.unreadCount"
              class="nav-unread"
              :aria-label="notifications.unreadCount + ' 条未读系统消息'"
              >{{ notifications.unreadCount > 99 ? '99+' : notifications.unreadCount }}</span
            >
          </RouterLink>
        </nav>
        <el-dropdown
          ref="accountDropdown"
          class="account-dropdown"
          trigger="click"
          placement="bottom-end"
          @command="handleAccountCommand"
        >
          <button
            ref="accountTrigger"
            class="account-trigger"
            type="button"
            aria-label="账号菜单"
            :disabled="loggingOut"
            @keydown.esc.stop.prevent="closeAccountMenu"
          >
            <UserAvatar :src="session.avatarUrl" alt="当前账号头像" />
            <span class="account-name">{{ session.user?.displayName }}</span>
            <AppIcon name="chevron" />
          </button>
          <template #dropdown>
            <el-dropdown-menu
              class="account-menu"
              @keydown.esc.capture.stop.prevent="closeAccountMenu"
            >
              <el-dropdown-item command="account">
                <AppIcon name="account" />编辑账号
              </el-dropdown-item>
              <el-dropdown-item command="reports"
                ><AppIcon name="report" />我的举报</el-dropdown-item
              >
              <el-dropdown-item v-if="session.canModerate" command="moderation">
                <AppIcon name="shield" />举报管理
              </el-dropdown-item>
              <el-dropdown-item command="logout" divided :disabled="loggingOut">
                <AppIcon name="logout" />退出登录
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>
    <main id="main-content" class="app-content" tabindex="-1">
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon role="alert" />
      <RouterView />
    </main>
    <footer class="app-footer">
      <span>同济校园论坛</span>
      <span>相聚校园，让交流发生。</span>
    </footer>
  </div>
</template>
