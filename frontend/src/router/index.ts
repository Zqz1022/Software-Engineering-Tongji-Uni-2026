import { createRouter, createWebHistory } from 'vue-router'
import { useSessionStore } from '../modules/auth/session'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('../modules/auth/LoginPage.vue') },
    {
      path: '/',
      component: () => import('../layouts/AppLayout.vue'),
      meta: { requiresAuth: true },
      children: [
        {
          path: 'notifications',
          name: 'notifications',
          component: () => import('../modules/notifications/SystemMessagesPage.vue'),
        },
        {
          path: 'moderation',
          name: 'moderation',
          component: () => import('../modules/moderation/ModerationPage.vue'),
        },
        {
          path: 'moderation/reports/:targetType/:targetId',
          name: 'moderation-report',
          component: () => import('../modules/moderation/ModerationPage.vue'),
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
        { path: 'chat', name: 'chat', component: () => import('../modules/chat/ChatPage.vue') },
        {
          path: 'chat/:conversationId',
          name: 'conversation',
          component: () => import('../modules/chat/ChatPage.vue'),
        },
        { path: 'vip', name: 'vip', component: () => import('../modules/membership/VipPage.vue') },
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
})
