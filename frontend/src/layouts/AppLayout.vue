<script setup lang="ts">
import AccountMenu from '../components/AccountMenu.vue'
import { useChatStore } from '../modules/chat/store'
import { useNotificationStore } from '../modules/notifications/store'

const chat = useChatStore()
const notifications = useNotificationStore()
const navigation = [
  { to: '/', label: '广场' },
  { to: '/chat', label: '聊天' },
  { to: '/vip', label: 'VIP' },
  { to: '/notifications', label: '系统消息' },
]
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
        <AccountMenu />
      </div>
    </header>
    <main id="main-content" class="app-content" tabindex="-1">
      <RouterView />
    </main>
    <footer class="app-footer">
      <span>同济校园论坛</span>
      <span>相聚校园，让交流发生。</span>
    </footer>
  </div>
</template>
