import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from './session'

beforeEach(() => {
  setActivePinia(createPinia())
  vi.spyOn(api, 'permissions').mockResolvedValue({ administrator: false, moderatedBoardIds: [] })
})

describe('session state', () => {
  it('restores the saved avatar and clears it when logging out', async () => {
    vi.spyOn(api, 'me').mockResolvedValue({ id: 1001, displayName: '校园用户', status: 'ACTIVE' })
    vi.spyOn(api, 'myProfile').mockResolvedValue({
      id: 1001,
      displayName: '校园用户',
      avatarUrl: '/api/v1/users/1001/avatar?v=current',
      campus: null,
      membership: { active: false, goldName: false, expiresAt: null, decorationCode: null },
    })
    const session = useSessionStore()
    await session.restore()
    expect(session.avatarUrl).toContain('v=current')
    session.applyAvatar(1002, '/wrong-user')
    expect(session.avatarUrl).toContain('v=current')
    vi.spyOn(api, 'logout').mockResolvedValue(undefined)
    await session.logout()
    expect(session.profile).toBeNull()
    expect(session.avatarUrl).toBeNull()
  })

  it('drops stale user data when the server reports an expired session', async () => {
    const session = useSessionStore()
    session.user = { id: 1001, displayName: '开发用户一', status: 'ACTIVE' }
    vi.spyOn(api, 'me').mockRejectedValue(new ApiError(401, 'UNAUTHENTICATED', '请先登录'))
    vi.spyOn(api, 'myProfile').mockRejectedValue(new ApiError(401, 'UNAUTHENTICATED', '请先登录'))
    await session.restore()
    expect(session.user).toBeNull()
    expect(session.avatarUrl).toBeNull()
  })

  it('does not claim logout succeeded when the server could not invalidate the session', async () => {
    const session = useSessionStore()
    session.user = { id: 1001, displayName: '开发用户一', status: 'ACTIVE' }
    vi.spyOn(api, 'logout').mockRejectedValue(new ApiError(503, 'UNAVAILABLE', '稍后重试'))
    await expect(session.logout()).rejects.toThrow('稍后重试')
    expect(session.user?.id).toBe(1001)
  })
})

it('uses real board permissions and clears them after logout or failed restore', async () => {
  const session = useSessionStore()
  session.user = { id: 1003, displayName: '版主', status: 'ACTIVE' }
  session.permissions = { administrator: false, moderatedBoardIds: [1] }
  expect(session.canModerateBoard(1)).toBe(true)
  expect(session.canModerateBoard(2)).toBe(false)
  session.user.status = 'RESTRICTED'
  expect(session.canModerate).toBe(false)
  session.user.status = 'ACTIVE'
  vi.spyOn(api, 'logout').mockResolvedValue(undefined)
  await session.logout()
  expect(session.permissions).toBeNull()
  expect(session.canModerateBoard(1)).toBe(false)
})
