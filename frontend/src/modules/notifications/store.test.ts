import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { api, ApiError } from '../../api/client'
import { useNotificationStore } from './store'

beforeEach(() => {
  setActivePinia(createPinia())
  vi.useFakeTimers()
})
afterEach(() => {
  useNotificationStore().stop()
  vi.useRealTimers()
  vi.restoreAllMocks()
})
it('refreshes the unread badge and clears it when the session ends', async () => {
  const load = vi.spyOn(api, 'notificationUnread').mockResolvedValue({ unreadCount: 2 })
  const store = useNotificationStore()
  store.start(1001)
  await flushPromises()
  expect(store.unreadCount).toBe(2)
  load.mockResolvedValue({ unreadCount: 0 })
  await store.refresh()
  expect(store.unreadCount).toBe(0)
  store.stop()
  await vi.advanceTimersByTimeAsync(30_000)
  expect(load).toHaveBeenCalledTimes(2)
})
it('ignores another account’s late response', async () => {
  let finish!: (value: { unreadCount: number }) => void
  vi.spyOn(api, 'notificationUnread')
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve
        }),
    )
    .mockResolvedValueOnce({ unreadCount: 1 })
  const store = useNotificationStore()
  store.start(1001)
  store.start(1002)
  await flushPromises()
  finish({ unreadCount: 99 })
  await flushPromises()
  expect(store.unreadCount).toBe(1)
})
it('stops polling and clears the badge when the account becomes unavailable', async () => {
  const load = vi
    .spyOn(api, 'notificationUnread')
    .mockRejectedValue(new ApiError(403, 'ACCOUNT_RESTRICTED', '账号不可用'))
  const store = useNotificationStore()
  store.start(1001)
  await flushPromises()
  await vi.advanceTimersByTimeAsync(60_000)
  expect(store.unreadCount).toBe(0)
  expect(load).toHaveBeenCalledTimes(1)
})
