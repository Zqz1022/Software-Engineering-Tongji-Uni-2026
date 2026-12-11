import type { components } from './schema'

export type User = components['schemas']['User']
export type Board = components['schemas']['Board']
export type PublicUser = components['schemas']['PublicUser']
export type ProfileUpdate = components['schemas']['ProfileUpdate']
export type CampusItem = components['schemas']['CampusItem']
type Csrf = components['schemas']['Csrf']

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
  ) {
    super(message)
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch('/api/v1' + path, { ...init, credentials: 'same-origin' })
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    throw new ApiError(
      response.status,
      body?.code ?? 'REQUEST_FAILED',
      body?.message ?? '请求失败，请稍后重试',
    )
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

async function write<T>(
  method: 'POST' | 'PATCH' | 'PUT',
  path: string,
  data?: unknown,
): Promise<T> {
  // Obtain the token for the current session; login/logout rotate or invalidate it.
  const csrf = await request<Csrf>('/auth/csrf')
  const multipart = data instanceof FormData
  return request<T>(path, {
    method,
    headers: {
      ...(multipart ? {} : { 'Content-Type': 'application/json' }),
      [csrf.headerName]: csrf.token,
    },
    body: multipart ? data : data === undefined ? undefined : JSON.stringify(data),
  })
}

export const api = {
  options: () => request<components['schemas']['LoginOptions']>('/auth/options'),
  me: () => request<User>('/auth/me'),
  devLogin: (userId: number) => write<User>('POST', '/dev/session', { userId }),
  logout: () => write<void>('POST', '/auth/logout'),
  boards: () => request<components['schemas']['BoardList']>('/boards'),
  myProfile: () => request<PublicUser>('/users/me/profile'),
  updateMyProfile: (input: ProfileUpdate) => write<PublicUser>('PATCH', '/users/me/profile', input),
  updateMyAvatar: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return write<components['schemas']['AvatarResponse']>('PUT', '/users/me/avatar', form)
  },
  campuses: () => request<components['schemas']['CampusList']>('/campuses'),
}
