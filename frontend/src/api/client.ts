import type { components, operations } from './schema'

export type User = components['schemas']['User']
export type Board = components['schemas']['Board']
export type PostPage = components['schemas']['PostPage']
export type CommentPage = components['schemas']['CommentPage']
export type PostInput = components['schemas']['PostInput']
export type Post = components['schemas']['Post']
export type PublicUser = components['schemas']['PublicUser']
export type ProfileUpdate = components['schemas']['ProfileUpdate']
export type CampusItem = components['schemas']['CampusItem']
export type Plan = components['schemas']['Plan']
export type Decoration = components['schemas']['Decoration']
export type DecorationList = components['schemas']['DecorationList']
export type DecorationChoice = components['schemas']['DecorationChoice']
export type MembershipView = components['schemas']['MembershipView']
export type PaymentOptions = components['schemas']['PaymentOptions']
export type OrderInput = components['schemas']['OrderInput']
export type CheckoutInput = components['schemas']['CheckoutInput']
export type Checkout = components['schemas']['Checkout']
export type Order = components['schemas']['Order']
export type OrderPage = components['schemas']['OrderPage']
export type Report = components['schemas']['Report']
export type ReportInput = components['schemas']['ReportInput']
export type ReportPage = components['schemas']['ReportPage']
type Csrf = components['schemas']['Csrf']

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly retryAfter?: number,
  ) {
    super(message)
  }
}

// HTTP Date has second precision. Correct large device-clock differences for display timers only.
let serverOffset = 0
export function serverNow() {
  return Date.now() + serverOffset
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch('/api/v1' + path, { ...init, credentials: 'same-origin' })
  const date = response.headers?.get?.('Date')
  if (date) {
    const offset = Date.parse(date) - Date.now()
    if (Number.isFinite(offset)) serverOffset = Math.abs(offset) > 1000 ? offset : 0
  }
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    const header = response.headers?.get?.('Retry-After')
    const retryAfter = header && /^\d+$/.test(header) ? Number(header) : 0
    throw new ApiError(
      response.status,
      body?.code ?? 'REQUEST_FAILED',
      body?.message ?? '请求失败，请稍后重试',
      Number.isSafeInteger(retryAfter) && retryAfter > 0 ? retryAfter : undefined,
    )
  }
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}

async function write<T>(
  method: 'POST' | 'PATCH' | 'PUT' | 'DELETE',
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

export type PermissionSet = components['schemas']['PermissionSet']
export type ReportQueue = components['schemas']['ReportTargetQueue']
export type ReportEvidence = components['schemas']['ReportTargetEvidence']
export type ReportResolution = components['schemas']['ReportTargetResolution']
export type ContentAction = components['schemas']['ContentAction']
export type ContentActivityPage = components['schemas']['ContentActivityPage']
export type ManagedContentDetail = components['schemas']['ManagedContentDetail']

export type SystemNotification = components['schemas']['SystemNotification']
export type SystemNotificationPage = components['schemas']['SystemNotificationPage']

export type EmailRegistration = components['schemas']['EmailRegistration']
export type EmailLogin = components['schemas']['EmailLogin']

export const api = {
  requestEmailCode: (input: components['schemas']['EmailCodeRequest']) =>
    write<components['schemas']['EmailCodeReceipt']>('POST', '/auth/email/codes', input),
  registerEmail: (input: EmailRegistration) => write<User>('POST', '/auth/email/register', input),
  loginEmail: (input: EmailLogin) => write<User>('POST', '/auth/email/login', input),
  resetEmailPassword: (input: components['schemas']['EmailPasswordReset']) =>
    write<void>('POST', '/auth/email/password-reset', input),
  adminUsers: (page = 1, keyword = '') =>
    request<components['schemas']['AdminUserPage']>(
      '/admin/users?page=' + page + '&keyword=' + encodeURIComponent(keyword),
    ),
  adminMembership: (id: number, input: components['schemas']['MembershipExpiryUpdate']) =>
    write<components['schemas']['MembershipView']>(
      'PUT',
      '/admin/users/' + id + '/membership',
      input,
    ),
  adminRoles: (id: number, input: components['schemas']['RoleUpdate']) =>
    write<components['schemas']['AdminUser']>('PUT', '/admin/users/' + id + '/roles', input),
  adminRestriction: (id: number, input: components['schemas']['RestrictionUpdate']) =>
    write<components['schemas']['AdminUser']>('PUT', '/admin/users/' + id + '/restriction', input),
  adminPlans: () => request<components['schemas']['PlanList']>('/admin/membership/plans'),
  createPlan: (input: components['schemas']['PlanInput']) =>
    write<components['schemas']['Plan']>('POST', '/admin/membership/plans', input),
  updatePlan: (id: number, input: components['schemas']['PlanInput']) =>
    write<components['schemas']['Plan']>('PUT', '/admin/membership/plans/' + id, input),
  deletePlan: (id: number, input: components['schemas']['PlanDelete']) =>
    write<void>('DELETE', '/admin/membership/plans/' + id, input),
  adminOrders: (query: { page?: number; buyerId?: string; orderId?: string } = {}) =>
    request<components['schemas']['AdminOrderPage']>(
      '/admin/membership/orders?' +
        new URLSearchParams(
          Object.entries(query)
            .filter(([, value]) => value !== undefined && value !== '')
            .map(([key, value]) => [key, String(value)]),
        ),
    ),
  adminBoards: () => request<components['schemas']['BoardAdminList']>('/admin/boards'),
  createBoard: (input: components['schemas']['BoardCreate']) =>
    write<components['schemas']['BoardAdmin']>('POST', '/admin/boards', input),
  updateBoard: (id: number, input: components['schemas']['BoardUpdate']) =>
    write<components['schemas']['BoardAdmin']>('PUT', '/admin/boards/' + id, input),
  deleteBoard: (id: number, input: components['schemas']['BoardDelete']) =>
    write<void>('DELETE', '/admin/boards/' + id, input),
  adminAudit: (
    query: {
      page?: number
      actorRole?: string
      actorName?: string
      targetType?: string
      reportRelated?: string
    } = {},
  ) =>
    request<components['schemas']['AuditPage']>(
      '/admin/audit-events?' +
        new URLSearchParams(
          Object.entries(query)
            .filter(([, v]) => v !== undefined && v !== '')
            .map(([k, v]) => [k, String(v)]),
        ),
    ),
  privateReports: (page = 1, status = 'OPEN') =>
    request<components['schemas']['PrivateReportPage']>(
      '/admin/message-reports?' +
        new URLSearchParams({ page: String(page), ...(status ? { status } : {}) }),
    ),
  privateEvidence: (id: number) =>
    request<components['schemas']['PrivateReportEvidence']>(
      '/moderation/reports/' + id + '/evidence',
    ),
  resolvePrivateReport: (id: number, input: components['schemas']['ReportResolution']) =>
    write<components['schemas']['PrivateReportEvidence']>(
      'POST',
      '/moderation/reports/' + id + '/resolution',
      input,
    ),
  contentActions: (page = 1, target?: { targetType: 'POST' | 'COMMENT'; targetId: number }) =>
    request<ContentActivityPage>(
      '/moderation/content-actions?page=' +
        page +
        (target ? '&targetType=' + target.targetType + '&targetId=' + target.targetId : ''),
    ),
  managedContent: (type: 'POST' | 'COMMENT', id: number) =>
    request<ManagedContentDetail>('/moderation/contents/' + type + '/' + id),
  permissions: () => request<PermissionSet>('/auth/permissions'),
  moderationReports: (page = 1, status?: ReportQueue['items'][number]['status']) =>
    request<ReportQueue>('/moderation/reports?page=' + page + (status ? '&status=' + status : '')),
  reportEvidence: (type: 'POST' | 'COMMENT', id: number) =>
    request<ReportEvidence>('/moderation/reports/' + type + '/' + id + '/evidence'),
  resolveReport: (type: 'POST' | 'COMMENT', id: number, input: ReportResolution) =>
    write<ReportEvidence>('POST', '/moderation/reports/' + type + '/' + id + '/resolution', input),
  notifications: (page = 1) => request<SystemNotificationPage>('/notifications?page=' + page),
  notificationUnread: () =>
    request<components['schemas']['SystemNotificationUnread']>('/notifications/unread-count'),
  readNotification: (id: number) =>
    write<SystemNotification>('POST', '/notifications/' + id + '/read'),
  moderateContent: (input: ContentAction) =>
    write<components['schemas']['Audit']>('POST', '/moderation/content-actions', input),
  withdrawMyReport: (id: number) => write<Report>('POST', '/reports/' + id + '/withdrawal'),
  deleteMyReport: (id: number) => write<void>('DELETE', '/reports/' + id),
  createReport: (input: ReportInput) => write<Report>('POST', '/reports', input),
  listMyReports: (page = 1) => request<ReportPage>('/reports?page=' + page),
  getMyReportMessages: (id: number) =>
    request<components['schemas']['ReportedMessages']>('/reports/' + id + '/messages'),
  getMyReport: (id: number) => request<Report>('/reports/' + id),
  options: () => request<components['schemas']['LoginOptions']>('/auth/options'),
  me: () => request<User>('/auth/me'),
  devLogin: (userId: number) => write<User>('POST', '/dev/session', { userId }),
  logout: () => write<void>('POST', '/auth/logout'),
  boards: () => request<components['schemas']['BoardList']>('/boards'),
  createPost: (input: PostInput) => write<Post>('POST', '/posts', input),
  updatePost: (id: number, input: PostInput) => write<Post>('PUT', `/posts/${id}`, input),
  getPost: (id: number) => request<Post>(`/posts/${id}`),
  deletePost: (id: number) => write<void>('DELETE', `/posts/${id}`),
  listComments: (postId: number, page = 1) =>
    request<CommentPage>(`/posts/${postId}/comments?page=${page}`),
  createComment: (postId: number, input: components['schemas']['CommentInput']) =>
    write<components['schemas']['Comment']>('POST', `/posts/${postId}/comments`, input),
  deleteComment: (id: number) => write<void>('DELETE', `/comments/${id}`),
  posts: (query: operations['listPosts']['parameters']['query'] = {}) => {
    const params = new URLSearchParams()
    for (const [name, value] of Object.entries(query)) {
      if (value !== undefined) params.set(name, String(value))
    }
    return request<PostPage>(params.size ? `/posts?${params}` : '/posts')
  },
  myProfile: () => request<PublicUser>('/users/me/profile'),
  updateMyProfile: (input: ProfileUpdate) => write<PublicUser>('PATCH', '/users/me/profile', input),
  updateMyAvatar: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return write<components['schemas']['AvatarResponse']>('PUT', '/users/me/avatar', form)
  },
  campuses: () => request<components['schemas']['CampusList']>('/campuses'),
  listPlans: () => request<components['schemas']['PlanList']>('/membership/plans'),
  getMyMembership: () => request<MembershipView>('/membership/me', { cache: 'no-store' }),
  listDecorations: () => request<DecorationList>('/membership/decorations'),
  setMyDecoration: (input: DecorationChoice) =>
    write<MembershipView>('PUT', '/membership/me/decoration', input),
  listPaymentOptions: () => request<PaymentOptions>('/membership/payment-options'),
  createOrder: (input: OrderInput) => write<Order>('POST', '/membership/orders', input),
  listOrders: (page = 1, size = 20) =>
    request<OrderPage>(`/membership/orders?page=${page}&size=${size}`, { cache: 'no-store' }),
  getOrder: (orderId: string) =>
    request<Order>(`/membership/orders/${encodeURIComponent(orderId)}`, { cache: 'no-store' }),
  refreshOrder: (orderId: string) => write<Order>('POST', `/membership/orders/${orderId}/refresh`),
  checkoutOrder: (orderId: string, input: CheckoutInput) =>
    write<Checkout>('POST', `/membership/orders/${encodeURIComponent(orderId)}/checkout`, input),
  closeOrder: (orderId: string) => write<Order>('POST', `/membership/orders/${orderId}/close`),
  publicProfile: (id: number) => request<PublicUser>(`/users/${id}/profile`),
  conversations: (page = 1) =>
    request<components['schemas']['ConversationPage']>(`/chat/conversations?page=${page}&size=100`),
  conversation: (id: number) =>
    request<components['schemas']['Conversation']>(`/chat/conversations/${id}`),
  openConversation: (targetUserId: number) =>
    write<components['schemas']['Conversation']>('POST', '/chat/conversations', { targetUserId }),
  messages: (
    id: number,
    query: {
      beforeSequence?: number
      afterSequence?: number
      throughSequence?: number
      limit?: number
    } = {},
  ) => {
    const params = new URLSearchParams(
      Object.entries(query).map(([key, value]) => [key, String(value)]),
    )
    return request<components['schemas']['MessageWindow']>(
      `/chat/conversations/${id}/messages?${params}`,
    )
  },
  sendMessage: (id: number, input: components['schemas']['MessageInput']) =>
    write<components['schemas']['Message']>('POST', `/chat/conversations/${id}/messages`, input),
  markRead: (id: number, readUpToSequence: number) =>
    write<components['schemas']['Conversation']>('PUT', `/chat/conversations/${id}/read`, {
      readUpToSequence,
    }),
  block: (id: number) => write<void>('PUT', `/chat/blocks/${id}`),
  unblock: (id: number) => write<void>('DELETE', `/chat/blocks/${id}`),
  blocks: (page = 1) =>
    request<components['schemas']['BlockPage']>(`/chat/blocks?page=${page}&size=100`),
  socketTicket: () => write<components['schemas']['SocketTicket']>('POST', '/chat/socket-tickets'),
}
