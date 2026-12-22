import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { ElMessage } from 'element-plus'
import {
  api,
  ApiError,
  type ManagedContentDetail,
  type ContentActivityPage,
} from '../../api/client'
import { useSessionStore } from '../auth/session'
import ContentActionsPage from './ContentActionsPage.vue'

const hidden: ManagedContentDetail = {
  content: {
    targetType: 'POST',
    targetId: 1,
    boardId: 1,
    boardName: '课程组队',
    authorName: '小张',
    label: '待复核内容',
    body: '<img src=x> 正文',
    visibility: 'HIDDEN',
    boardEnabled: true,
    parentVisibility: 'VISIBLE',
    commentsEnabled: true,
    createdAt: '2026-12-22T00:00:00Z',
  },
  restoreAuditId: 9,
  canRestore: true,
  restoreBlockedReason: null,
  targetUrl: null,
}
const history: ContentActivityPage = {
  page: 1,
  size: 20,
  total: 1,
  items: [
    {
      id: 9,
      actorId: 1003,
      actorName: '版主',
      action: 'HIDE',
      targetType: 'POST',
      targetId: 1,
      targetAuthorName: '小张',
      targetLabel: '待复核内容',
      boardId: 1,
      boardName: '课程组队',
      reason: '<script>核查理由</script>',
      createdAt: '2026-12-22T01:00:00Z',
    },
  ],
}
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1003, displayName: '版主', status: 'ACTIVE' }
  useSessionStore().permissions = { administrator: false, moderatedBoardIds: [1] }
  vi.spyOn(api, 'contentActions').mockResolvedValue(structuredClone(history))
  vi.spyOn(api, 'managedContent').mockResolvedValue(structuredClone(hidden))
  vi.spyOn(ElMessage, 'success').mockImplementation(() => ({ close: vi.fn() }))
  vi.spyOn(ElMessage, 'warning').mockImplementation(() => ({ close: vi.fn() }))
})
afterEach(() => {
  wrapper?.unmount()
})
async function open(path = '/moderation/content/POST/1') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/moderation/actions', component: ContentActionsPage },
      { path: '/moderation/content/:targetType/:targetId', component: ContentActionsPage },
      { path: '/login', component: { template: '<div />' } },
    ],
  })
  await router.push(path)
  wrapper = mount(ContentActionsPage, { global: { plugins: [router] } })
  await flushPromises()
  return router
}

it('shows a direct-action history and links to a managed object even when it has no report', async () => {
  await open('/moderation/actions')
  expect(wrapper.get('.target-link').attributes('href')).toBe('/moderation/content/POST/1')
  expect(wrapper.text()).toContain('直接隐藏')
  expect(wrapper.text()).toContain('操作人：版主')
  expect(wrapper.text()).toContain('<script>核查理由</script>')
  expect(wrapper.find('script').exists()).toBe(false)
  expect(api.managedContent).not.toHaveBeenCalled()
})

it('requires a reason, restores against the inspected hide record, and refreshes state and history', async () => {
  const save = vi.spyOn(api, 'moderateContent').mockResolvedValue({
    id: 10,
    actorId: 1003,
    action: 'RESTORE',
    targetType: 'POST',
    targetId: '1',
    reason: '复核通过',
    createdAt: '2026-12-22T02:00:00Z',
    result: 'SUCCEEDED',
  })
  await open()
  expect(wrapper.find('img').exists()).toBe(false)
  expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
  await wrapper.get('textarea').setValue('a'.repeat(1001))
  expect(wrapper.get('button[type="submit"]').attributes('disabled')).toBeDefined()
  await wrapper.get('textarea').setValue('复核通过')
  vi.mocked(api.managedContent).mockResolvedValue({
    ...hidden,
    content: { ...hidden.content, visibility: 'VISIBLE' },
    canRestore: false,
    restoreAuditId: null,
    targetUrl: '/posts/1',
  })
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledExactlyOnceWith({
    targetType: 'POST',
    targetId: 1,
    action: 'RESTORE',
    reason: '复核通过',
    expectedHideAuditId: 9,
  })
  expect(wrapper.find('form').exists()).toBe(false)
  expect(wrapper.get('a[href="/posts/1"]').text()).toBe('查看原位置')
  expect(api.contentActions).toHaveBeenCalledTimes(2)
  expect(ElMessage.success).toHaveBeenCalledWith({
    message: '内容已恢复展示，处理记录已保存。',
    duration: 3000,
  })
})

it('does not offer restoration for deleted or otherwise blocked content', async () => {
  vi.mocked(api.managedContent).mockResolvedValue({
    ...hidden,
    content: { ...hidden.content, visibility: 'DELETED' },
    canRestore: false,
    restoreBlockedReason: '内容已删除，不能恢复展示。',
  })
  await open()
  expect(wrapper.find('form').exists()).toBe(false)
  expect(wrapper.get('.restore-blocked').text()).toContain('不能恢复')
})

it('labels legacy no-action records without turning them into a new decision option', async () => {
  vi.mocked(api.contentActions).mockResolvedValue({
    ...history,
    items: [{ ...history.items[0]!, action: 'RESOLVE_REPORT_NO_ACTION' }],
  })
  await open('/moderation/actions')
  expect(wrapper.text()).toContain('核查完成，未处置（历史记录）')
  expect(wrapper.find('form, select').exists()).toBe(false)
})

it('refreshes a stale hide instead of silently retrying a restoration', async () => {
  const save = vi
    .spyOn(api, 'moderateContent')
    .mockRejectedValue(new ApiError(409, 'CONTENT_STATE_CHANGED', '隐藏已更新'))
  await open()
  vi.mocked(api.managedContent).mockResolvedValue({ ...hidden, restoreAuditId: 20 })
  await wrapper.get('textarea').setValue('核查说明')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(save).toHaveBeenCalledTimes(1)
  expect(api.managedContent).toHaveBeenCalledTimes(2)
  expect(wrapper.get('textarea').element.value).toBe('')
  expect(ElMessage.warning).toHaveBeenCalled()
})

it('clears hidden content and cached permissions when access is revoked', async () => {
  await open()
  vi.mocked(api.managedContent).mockRejectedValue(new ApiError(403, 'FORBIDDEN', '无权访问'))
  await wrapper.get('header button').trigger('click')
  await flushPromises()
  expect(wrapper.find('.content-detail').exists()).toBe(false)
  expect(wrapper.find('.activity-list').exists()).toBe(false)
  expect(useSessionStore().canModerate).toBe(false)
})

it('rejects invalid targets and pagination without fetching hidden content', async () => {
  const router = await open('/moderation/content/MESSAGE/1')
  expect(api.managedContent).not.toHaveBeenCalled()
  expect(api.contentActions).not.toHaveBeenCalled()
  await router.push('/moderation/actions?page=0')
  await flushPromises()
  expect(api.contentActions).not.toHaveBeenCalled()
  expect(wrapper.get('[role="alert"]').text()).toContain('页码')
})
