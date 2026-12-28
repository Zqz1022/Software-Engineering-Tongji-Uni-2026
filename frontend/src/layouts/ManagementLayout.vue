<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AccountMenu from '../components/AccountMenu.vue'
import AppIcon from '../components/AppIcon.vue'
import { api, type Board } from '../api/client'
import { useSessionStore } from '../modules/auth/session'

const session = useSessionStore()
const route = useRoute()
const boards = ref<Board[]>([])
const title = computed(() => (session.isAdministrator ? '管理后台' : '版主工作台'))
const scope = computed(() =>
  (session.permissions?.moderatedBoardIds ?? []).map((id) => ({
    id,
    name: boards.value.find((board) => board.id === id)?.name ?? '板块 ' + id,
  })),
)
watch(
  () => [session.user?.id, session.isAdministrator],
  async (_, __, onCleanup) => {
    let stale = false
    onCleanup(() => {
      stale = true
    })
    boards.value = []
    if (session.isAdministrator) return
    try {
      const result = await api.boards()
      if (!stale) boards.value = result.items
    } catch {
      // Scope still comes from permissions; a missing label never grants or removes access.
    }
  },
  { immediate: true },
)
</script>

<template>
  <div class="management-layout">
    <a class="skip-link" href="#management-content">跳转到主要内容</a>
    <header class="management-header">
      <RouterLink class="brand" :to="session.isAdministrator ? '/admin' : '/moderation'">
        <span class="brand-mark" aria-hidden="true">同</span>
        <span>{{ title }}</span>
      </RouterLink>
      <div class="management-header-actions">
        <RouterLink class="return-link" to="/"><AppIcon name="plaza" />返回论坛</RouterLink>
        <AccountMenu :management-entry="false" />
      </div>
    </header>
    <div class="management-body">
      <aside class="management-sidebar" aria-label="工作台导航与权限范围">
        <p class="sidebar-caption">社区治理</p>
        <nav class="management-nav" aria-label="管理导航">
          <RouterLink v-if="session.isAdministrator" to="/admin" exact-active-class="is-active">
            <AppIcon name="plaza" />管理概览
          </RouterLink>
          <RouterLink
            to="/moderation"
            active-class=""
            :class="{
              'is-active': route.name === 'moderation' || route.name === 'moderation-report',
            }"
          >
            <AppIcon name="shield" />公开举报
          </RouterLink>
          <RouterLink
            to="/moderation/actions"
            active-class=""
            :class="{
              'is-active': route.name === 'content-actions' || route.name === 'managed-content',
            }"
          >
            <AppIcon name="book" />处理记录
          </RouterLink>
          <template v-if="session.isAdministrator">
            <RouterLink to="/admin/users" active-class="is-active"
              ><AppIcon name="account" />用户与角色</RouterLink
            >
            <RouterLink to="/admin/message-reports" active-class="is-active"
              ><AppIcon name="shield" />私信举报</RouterLink
            >
            <RouterLink to="/admin/boards" active-class="is-active"
              ><AppIcon name="plaza" />板块管理</RouterLink
            >
            <RouterLink to="/admin/membership/plans" active-class="is-active"
              ><AppIcon name="vip" />VIP 套餐</RouterLink
            >
            <RouterLink to="/admin/membership/orders" active-class="is-active"
              ><AppIcon name="book" />充值订单</RouterLink
            >
            <RouterLink to="/admin/audit" active-class="is-active"
              ><AppIcon name="book" />平台操作审计</RouterLink
            >
          </template>
        </nav>
        <section class="management-scope" aria-label="管理范围">
          <h2>管理范围</h2>
          <p v-if="session.isAdministrator">全站公开内容</p>
          <ul v-else>
            <li v-for="board in scope" :key="board.id">{{ board.name }}</li>
          </ul>
          <p class="scope-note">
            {{
              session.isAdministrator
                ? '可核查举报中选定的私信证据。'
                : '仅可处理授权板块内的帖子和评论。'
            }}
          </p>
        </section>
      </aside>
      <main id="management-content" class="management-content" tabindex="-1"><RouterView /></main>
    </div>
  </div>
</template>

<style scoped>
.management-layout {
  min-height: 100vh;
  min-height: 100dvh;
  background: #f5f7f8;
}
.management-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  min-height: 76px;
  padding: 1rem 2rem;
  border-bottom: 1px solid #e0e8ec;
  background: white;
}
.management-header-actions,
.return-link {
  display: flex;
  align-items: center;
  gap: 1rem;
}
.return-link {
  gap: 0.4rem;
  text-decoration: none;
  font-size: 0.9rem;
  white-space: nowrap;
}
.management-body {
  display: grid;
  grid-template-columns: 230px minmax(0, 1fr);
  max-width: 1440px;
  margin: auto;
  min-height: calc(100dvh - 76px);
}
.management-sidebar {
  padding: 2rem 1.25rem;
  border-right: 1px solid #e0e8ec;
  background: #fbfcfd;
}
.sidebar-caption {
  color: #607583;
  font-size: 0.8rem;
  padding-left: 0.8rem;
}
.management-nav {
  display: grid;
  gap: 0.5rem;
}
.management-nav a {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.85rem;
  border-radius: 8px;
  text-decoration: none;
}
.management-nav a:hover {
  background: #f0f5f7;
}
.management-nav a.is-active {
  color: #1d5a7a;
  background: #e5eff4;
  font-weight: 650;
}
.management-scope {
  margin: 2rem 0.8rem 0;
  padding-top: 1.5rem;
  border-top: 1px solid #e0e8ec;
  overflow-wrap: anywhere;
}
.management-scope h2 {
  font-size: 0.85rem;
  color: #607583;
}
.management-scope p,
.management-scope li {
  font-size: 0.85rem;
}
.management-scope ul {
  list-style: none;
  padding: 0;
  line-height: 1.9;
}
.management-scope .scope-note {
  font-size: 0.78rem;
  color: #607583;
  margin-bottom: 0;
}
.management-content {
  width: 100%;
  min-width: 0;
  padding: 2.5rem;
}
.management-nav a:focus-visible,
.return-link:focus-visible {
  outline: 2px solid #1d5a7a;
  outline-offset: 3px;
}
@media (max-width: 760px) {
  .management-header {
    padding: 0.9rem 1rem;
  }
  .management-header .brand {
    font-size: 1rem;
    gap: 0.5rem;
  }
  .management-header-actions {
    gap: 0.5rem;
  }
  .return-link {
    font-size: 0.8rem;
  }
  .return-link .app-icon {
    display: none;
  }
  .management-body {
    grid-template-columns: minmax(0, 1fr);
  }
  .management-sidebar {
    padding: 1rem;
    border-right: 0;
    border-bottom: 1px solid #e0e8ec;
  }
  .sidebar-caption {
    display: none;
  }
  .management-nav {
    display: flex;
    flex-wrap: wrap;
  }
  .management-scope {
    margin: 0.8rem 0 0;
    padding-top: 0.8rem;
  }
  .management-scope h2 {
    margin-bottom: 0.4rem;
  }
  .management-scope ul {
    display: flex;
    flex-wrap: wrap;
    gap: 0.3rem 1rem;
    margin: 0;
  }
  .management-scope p {
    margin-bottom: 0.3rem;
  }
  .management-content {
    padding: 1.5rem 1rem;
  }
}
</style>
