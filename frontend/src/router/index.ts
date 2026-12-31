import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import { useSessionStore } from '../modules/auth/session'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth?: boolean
    management?: 'moderator' | 'administrator'
    publicPage?: boolean
  }
}

export function createAppRouter(history: RouterHistory = createWebHistory()) {
  const router = createRouter({
    history,
    scrollBehavior(to) {
      if (to.name === 'about' && to.hash === '#features') return { el: '#features', top: 24 }
      if (to.meta.publicPage) return { top: 0 }
    },
    routes: [
      {
        path: '/about',
        component: () => import('../modules/public/PublicLayout.vue'),
        meta: { publicPage: true },
        children: [
          { path: '', name: 'about', component: () => import('../modules/public/AboutPage.vue') },
          {
            path: '/terms',
            name: 'terms',
            component: () => import('../modules/public/LegalPage.vue'),
            props: { kind: 'terms' },
          },
          {
            path: '/privacy',
            name: 'privacy',
            component: () => import('../modules/public/LegalPage.vue'),
            props: { kind: 'privacy' },
          },
        ],
      },
      { path: '/login', name: 'login', component: () => import('../modules/auth/LoginPage.vue') },
      {
        path: '/forgot-password',
        name: 'forgot-password',
        component: () => import('../modules/auth/LoginPage.vue'),
        props: { recovery: true },
        meta: { publicPage: true },
      },
      {
        path: '/',
        component: () => import('../layouts/AuthenticatedLayout.vue'),
        meta: { requiresAuth: true },
        children: [
          {
            path: 'moderation',
            component: () => import('../layouts/ManagementLayout.vue'),
            meta: { management: 'moderator' },
            children: [
              {
                path: 'actions',
                name: 'content-actions',
                component: () => import('../modules/moderation/ContentActionsPage.vue'),
              },
              {
                path: 'content/:targetType/:targetId',
                name: 'managed-content',
                component: () => import('../modules/moderation/ContentActionsPage.vue'),
              },
              {
                path: '',
                name: 'moderation',
                component: () => import('../modules/moderation/ModerationPage.vue'),
              },
              {
                path: 'reports/:targetType/:targetId',
                name: 'moderation-report',
                component: () => import('../modules/moderation/ModerationPage.vue'),
              },
            ],
          },
          {
            path: 'admin',
            component: () => import('../layouts/ManagementLayout.vue'),
            meta: { management: 'administrator' },
            children: [
              {
                path: '',
                name: 'admin',
                component: () => import('../modules/moderation/AdminOverviewPage.vue'),
              },
              {
                path: 'users',
                name: 'admin-users',
                component: () => import('../modules/moderation/AdminUsersPage.vue'),
              },
              {
                path: 'boards',
                name: 'admin-boards',
                component: () => import('../modules/moderation/AdminBoardsPage.vue'),
              },
              {
                path: 'membership/plans',
                name: 'admin-plans',
                component: () => import('../modules/moderation/AdminPlansPage.vue'),
              },
              {
                path: 'membership/orders',
                name: 'admin-orders',
                component: () => import('../modules/moderation/AdminOrdersPage.vue'),
              },
              {
                path: 'audit',
                name: 'admin-audit',
                component: () => import('../modules/moderation/AdminAuditPage.vue'),
              },
              {
                path: 'message-reports',
                name: 'admin-private-reports',
                component: () => import('../modules/moderation/AdminPrivateReportsPage.vue'),
              },
              {
                path: 'message-reports/:reportId',
                name: 'admin-private-report',
                component: () => import('../modules/moderation/AdminPrivateReportsPage.vue'),
              },
            ],
          },
          {
            path: '',
            component: () => import('../layouts/AppLayout.vue'),
            children: [
              {
                path: 'forbidden',
                name: 'forbidden',
                component: () => import('../modules/auth/ForbiddenPage.vue'),
              },
              {
                path: 'notifications',
                name: 'notifications',
                component: () => import('../modules/notifications/SystemMessagesPage.vue'),
              },
              {
                path: 'reports',
                name: 'my-reports',
                component: () => import('../modules/moderation/MyReportsPage.vue'),
              },
              {
                path: 'reports/:reportId',
                name: 'my-report',
                component: () => import('../modules/moderation/MyReportsPage.vue'),
              },
              { path: '', name: 'home', component: () => import('../modules/forum/PlazaPage.vue') },
              {
                path: 'posts/new',
                name: 'post-new',
                component: () => import('../modules/forum/PostEntryPage.vue'),
              },
              {
                path: 'posts/:postId(\\d+)/edit',
                name: 'post-edit',
                component: () => import('../modules/forum/PostEntryPage.vue'),
              },
              {
                path: 'posts/:postId(\\d+)',
                name: 'post-detail',
                component: () => import('../modules/forum/PostEntryPage.vue'),
              },
              {
                path: 'chat',
                name: 'chat',
                component: () => import('../modules/chat/ChatPage.vue'),
              },
              {
                path: 'chat/blocks',
                name: 'chat-blocks',
                component: () => import('../modules/chat/ChatBlocksPage.vue'),
              },
              {
                path: 'chat/:conversationId',
                name: 'conversation',
                component: () => import('../modules/chat/ChatPage.vue'),
              },
              {
                path: 'vip',
                name: 'vip',
                component: () => import('../modules/membership/VipPage.vue'),
              },
              {
                path: 'vip/orders/:orderId',
                name: 'vip-order',
                component: () => import('../modules/membership/VipOrderDetailPage.vue'),
              },
              {
                path: 'users/:userId',
                name: 'user-profile',
                component: () => import('../modules/user/PublicProfilePage.vue'),
              },
              {
                path: 'account',
                name: 'account',
                component: () => import('../modules/user/AccountPage.vue'),
              },
            ],
          },
        ],
      },
      { path: '/:pathMatch(.*)*', redirect: '/' },
    ],
  })

  router.beforeEach(async (to) => {
    if (!to.meta.requiresAuth) return
    const session = useSessionStore()
    try {
      await session.restore()
    } catch {
      return { name: 'login' }
    }
    if (!session.user) return { name: 'login' }
    if (!session.canAccessManagement(to.meta.management)) return { name: 'forbidden' }
  })

  return router
}

export const router = createAppRouter()
