import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { api, type MembershipView } from '../../api/client'
import MembershipStatus from './MembershipStatus.vue'
import ForumByline from '../forum/ForumByline.vue'

const expiresAt = '2028-02-29T16:00:00.000Z'
const active: MembershipView = { active: true, expiresAt, goldName: true, decorationCode: 'campus' }
const expired: MembershipView = { active: false, expiresAt, goldName: false, decorationCode: null }

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] })
  vi.setSystemTime(Date.parse(expiresAt) - 1)
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
})

it('rechecks the server at the exact deadline and displays Beijing time', async () => {
  const read = vi
    .spyOn(api, 'getMyMembership')
    .mockResolvedValueOnce(active)
    .mockResolvedValueOnce(expired)
  const page = mount(MembershipStatus)
  try {
    await flushPromises()
    expect(page.text()).toContain('VIP 有效至')
    expect(page.text()).toContain('00:00:00')
    await vi.advanceTimersByTimeAsync(1)
    await flushPromises()
    expect(read).toHaveBeenCalledTimes(2)
    expect(page.text()).toContain('已到期')
  } finally {
    page.unmount()
  }
})

it('does not treat a failed read as a nonmember or expire a long plan at the browser timer limit', async () => {
  const read = vi
    .spyOn(api, 'getMyMembership')
    .mockRejectedValueOnce(new Error('offline'))
    .mockResolvedValue({ ...active, expiresAt: '2029-01-01T00:00:00Z' })
  const page = mount(MembershipStatus)
  try {
    await flushPromises()
    expect(page.text()).toContain('暂时无法读取')
    expect(page.text()).not.toContain('普通账号')
    await page.get('button').trigger('click')
    await flushPromises()
    await vi.advanceTimersByTimeAsync(1000)
    expect(read).toHaveBeenCalledTimes(2)
    expect(page.text()).toContain('VIP 有效至')
  } finally {
    page.unmount()
  }
})

it('removes a cached gold nickname at expiry and leaves the author visible', async () => {
  const page = mount(ForumByline, {
    props: {
      author: {
        id: 1001,
        displayName: '同学甲',
        avatarUrl: null,
        campus: null,
        membership: active,
      },
      createdAt: '2028-02-26T08:00:00Z',
    },
    global: { stubs: { RouterLink: { template: '<a><slot /></a>' }, UserAvatar: true } },
  })
  try {
    expect(page.get('.gold').text()).toBe('同学甲')
    await vi.advanceTimersByTimeAsync(1)
    expect(page.find('.gold').exists()).toBe(false)
    expect(page.text()).toContain('同学甲')
  } finally {
    page.unmount()
  }
})
