import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { api, ApiError, type Report } from '../../api/client'
import { useSessionStore } from '../auth/session'
import ReportButton from './ReportButton.vue'

const saved: Report = {
  targetAuthorName: '小张<img src=x>',
  withdrawnAt: null,
  targetLabel: '相关内容',
  targetUrl: '/posts/1?commentPage=1#comment-1',
  id: 12,
  targetType: 'POST',
  targetId: 1,
  reason: '违规',
  status: 'OPEN',
  createdAt: '2026-12-21T00:00:00Z',
  resolvedAt: null,
  outcome: null,
  resolutionReason: null,
}
let wrapper: ReturnType<typeof mount>
beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1004, displayName: '举报人', status: 'ACTIVE' }
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open(messageIds?: number[]) {
  wrapper = mount(ReportButton, {
    props: { targetType: messageIds ? 'MESSAGE' : 'POST', targetId: 1, messageIds },
    global: {
      plugins: [
        createRouter({
          history: createMemoryHistory(),
          routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div />' } }],
        }),
      ],
      stubs: {
        ElDialog: { props: ['modelValue'], template: '<div v-if="modelValue"><slot /></div>' },
        RouterLink: { template: '<a><slot /></a>' },
      },
    },
  })
  await wrapper.get('.report-trigger').trigger('click')
}

it('sends only the selected message IDs, freezes the selection and prevents duplicate clicks', async () => {
  let finish!: (report: Report) => void
  const create = vi.spyOn(api, 'createReport').mockImplementation(
    () =>
      new Promise((resolve) => {
        finish = resolve
      }),
  )
  await open([1, 4])
  await wrapper.setProps({ messageIds: [1, 4, 9] })
  await wrapper.get('textarea').setValue('  违规原文 <b>  ')
  await wrapper.get('form').trigger('submit')
  await wrapper.get('form').trigger('submit')
  expect(create).toHaveBeenCalledExactlyOnceWith({
    targetType: 'MESSAGE',
    targetId: 1,
    messageIds: [1, 4],
    reason: '  违规原文 <b>  ',
  })
  finish(saved)
  await flushPromises()
  expect(wrapper.text()).toContain('举报已提交，我们会尽快核实处理')
  expect(wrapper.find('form').exists()).toBe(false)
})

it('validates whitespace and Unicode length without truncating emoji', async () => {
  const create = vi.spyOn(api, 'createReport').mockResolvedValue(saved)
  await open()
  for (const reason of ['　 \n', '😀'.repeat(1001)]) {
    await wrapper.get('textarea').setValue(reason)
    await wrapper.get('form').trigger('submit')
    expect(create).not.toHaveBeenCalled()
  }
  await wrapper.get('textarea').setValue('😀'.repeat(1000))
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(create).toHaveBeenCalledExactlyOnceWith({
    targetType: 'POST',
    targetId: 1,
    reason: '😀'.repeat(1000),
  })
})

it('does not claim success or automatically retry when the response is lost', async () => {
  const create = vi.spyOn(api, 'createReport').mockRejectedValue(new TypeError('network'))
  await open()
  await wrapper.get('textarea').setValue('违规')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('请先查看「我的举报」')
  expect(wrapper.text()).not.toContain('举报已提交')
  await wrapper.get('form').trigger('submit')
  expect(create).toHaveBeenCalledTimes(1)
})

it('blocks stale content and restricted sessions after a server rejection', async () => {
  const create = vi
    .spyOn(api, 'createReport')
    .mockRejectedValue(new ApiError(404, 'NOT_FOUND', '举报对象不存在或不可见'))
  await open()
  await wrapper.get('textarea').setValue('违规')
  await wrapper.get('form').trigger('submit')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('不存在或不可见')
  await wrapper.get('form').trigger('submit')
  expect(create).toHaveBeenCalledTimes(1)
  useSessionStore().user!.status = 'RESTRICTED'
  await flushPromises()
  expect(wrapper.get('.report-trigger').attributes('disabled')).toBeDefined()
})

it.each([
  { ids: undefined, message: '你对这篇帖子的举报仍待处理，请勿重复提交。' },
  { ids: [1, 4], message: '所选私信中有消息已在你的待处理举报中，请调整选择后再提交。' },
])(
  'explains pending duplicates and lets the user reopen after resolving them: $message',
  async ({ ids, message }) => {
    const create = vi
      .spyOn(api, 'createReport')
      .mockRejectedValueOnce(new ApiError(409, 'REPORT_ALREADY_PENDING', message))
      .mockResolvedValueOnce(saved)
    await open(ids)
    await wrapper.get('textarea').setValue('违规')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.get('[role="alert"]').text()).toBe(message)
    expect(wrapper.text()).toContain('查看我的举报')
    expect(wrapper.text()).not.toContain('未能确认提交结果')
    expect(wrapper.find('[role="status"]').exists()).toBe(false)
    await wrapper.get('form').trigger('submit')
    expect(create).toHaveBeenCalledTimes(1)
    expect(useSessionStore().user?.status).toBe('ACTIVE')
    await wrapper.get('.report-trigger').trigger('click')
    await wrapper.get('textarea').setValue('重新选择或结案后举报')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(create).toHaveBeenCalledTimes(2)
    expect(wrapper.text()).toContain('举报已提交')
  },
)
