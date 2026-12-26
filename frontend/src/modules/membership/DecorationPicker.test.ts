import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, type Decoration, type MembershipView } from '../../api/client'
import { useSessionStore } from '../auth/session'
import DecorationPicker from './DecorationPicker.vue'

const { replace } = vi.hoisted(() => ({ replace: vi.fn() }))
vi.mock('vue-router', () => ({ useRouter: () => ({ replace }) }))

const catalog: Decoration[] = [
  {
    code: 'jiading-lake',
    name: '嘉定星湖',
    previewPath: '/decorations/jiading-lake.svg',
    vipOnly: true,
  },
  {
    code: 'tongji-gold',
    name: '同济金辉',
    previewPath: '/decorations/tongji-gold.svg',
    vipOnly: true,
  },
]

const future = '2028-05-31T12:00:00.000Z'
const activeVip: MembershipView = {
  active: true,
  expiresAt: future,
  goldName: true,
  decorationCode: null,
}
const ordinary: MembershipView = {
  active: false,
  expiresAt: null,
  goldName: false,
  decorationCode: null,
}
const expiredVip: MembershipView = {
  active: false,
  expiresAt: '2026-01-01T00:00:00.000Z',
  goldName: false,
  decorationCode: null,
}

let wrapper: ReturnType<typeof mount> | undefined

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] })
  vi.setSystemTime(Date.parse('2028-05-01T12:00:00.000Z'))
  setActivePinia(createPinia())
  const session = useSessionStore()
  session.user = { id: 1001, displayName: '同济同学', status: 'ACTIVE' }
  session.profile = {
    id: 1001,
    displayName: '同济同学',
    avatarUrl: null,
    campus: 'SIPING',
    membership: ordinary,
  }
  vi.spyOn(api, 'listDecorations').mockResolvedValue({ items: catalog })
  vi.spyOn(api, 'getMyMembership').mockResolvedValue(activeVip)
  vi.spyOn(api, 'setMyDecoration').mockResolvedValue({
    ...activeVip,
    decorationCode: 'tongji-gold',
  })
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  vi.restoreAllMocks()
  vi.useRealTimers()
})

async function open(membership?: MembershipView | null) {
  wrapper = mount(DecorationPicker, {
    props: membership === undefined ? {} : { membership },
    global: {
      stubs: {
        RouterLink: { props: ['to'], template: '<a :data-to="JSON.stringify(to)"><slot /></a>' },
        UserAvatar: true,
      },
    },
  })
  await flushPromises()
  return wrapper
}

describe('US-25 主页装扮选择与展示', () => {
  it('allows active VIP to preview, save, prevent duplicate submits, and clear decoration', async () => {
    let resolveSave!: (value: MembershipView) => void
    vi.mocked(api.setMyDecoration).mockReturnValueOnce(
      new Promise((resolve) => {
        resolveSave = resolve
      }),
    )
    const view = await open()
    expect(view.get('.preview-identity .gold').text()).toBe('同济同学')
    await view.get('input[value="tongji-gold"]').setValue()
    const saveBtn = view.get('button.primary')
    await saveBtn.trigger('click')
    await saveBtn.trigger('click')
    expect(api.setMyDecoration).toHaveBeenCalledTimes(1)
    expect(api.setMyDecoration).toHaveBeenCalledWith({ decorationCode: 'tongji-gold' })
    expect(saveBtn.attributes('disabled')).toBeDefined()

    resolveSave({ ...activeVip, decorationCode: 'tongji-gold' })
    await flushPromises()
    expect(view.text()).toContain('已保存主页装扮「同济金辉」')
    expect(useSessionStore().profile?.membership.decorationCode).toBe('tongji-gold')
    expect(view.get('button.primary').attributes('disabled')).toBeDefined()

    vi.mocked(api.setMyDecoration).mockResolvedValueOnce({ ...activeVip, decorationCode: null })
    await view.get('button.secondary').trigger('click')
    await flushPromises()
    expect(api.setMyDecoration).toHaveBeenLastCalledWith({ decorationCode: null })
    expect(view.text()).toContain('已清除主页装扮')
    expect(useSessionStore().profile?.membership.decorationCode).toBeNull()
  })

  it('lets ordinary users view the catalog without saving, and lets expired users clear saved selection', async () => {
    vi.mocked(api.getMyMembership).mockResolvedValueOnce(ordinary)
    const view = await open()
    expect(view.findAll('.decor-card')).toHaveLength(2)
    expect(view.find('.preview-identity .gold').exists()).toBe(false)
    expect(view.get('button.primary').attributes('disabled')).toBeDefined()
    expect(view.find('button.secondary').exists()).toBe(false)
    expect(api.setMyDecoration).not.toHaveBeenCalled()

    view.unmount()
    vi.mocked(api.getMyMembership).mockResolvedValueOnce(expiredVip)
    vi.mocked(api.setMyDecoration).mockResolvedValueOnce(expiredVip)
    const expiredView = await open()
    expect(expiredView.get('button.primary').attributes('disabled')).toBeDefined()
    await expiredView.get('button.secondary').trigger('click')
    await flushPromises()
    expect(api.setMyDecoration).toHaveBeenCalledWith({ decorationCode: null })
  })

  it('keeps a valid preview across membership refreshes but disables saving on expiry', async () => {
    const membership = { ...activeVip, decorationCode: 'jiading-lake' }
    const view = await open(membership)
    await view.get('input[value="tongji-gold"]').setValue()
    await view.setProps({ membership: { ...membership } })
    expect(view.get('input:checked').attributes('value')).toBe('tongji-gold')
    expect(view.get('button.primary').attributes('disabled')).toBeUndefined()
    await view.setProps({ membership: expiredVip })
    expect(view.get('button.primary').attributes('disabled')).toBeDefined()
  })

  it('keeps the 404 alert and allows another save after the removed choice disappears', async () => {
    vi.mocked(api.listDecorations).mockResolvedValueOnce({
      items: [
        ...catalog,
        {
          code: 'siping-sakura',
          name: '四平樱韵',
          previewPath: '/decorations/siping-sakura.svg',
          vipOnly: true,
        },
      ],
    })
    vi.mocked(api.setMyDecoration).mockRejectedValueOnce(
      new ApiError(404, 'NOT_FOUND', '装扮已下架'),
    )
    const view = await open()
    await view.get('input[value="siping-sakura"]').setValue()
    await view.get('button.primary').trigger('click')
    await flushPromises()
    expect(api.listDecorations).toHaveBeenCalledTimes(2)
    expect(view.find('input[value="siping-sakura"]').exists()).toBe(false)
    expect(view.get('[role="alert"]').text()).toBe('装扮已下架')
    expect(view.findAll('input:disabled')).toHaveLength(0)
    expect(view.get('button.primary').attributes('disabled')).toBeUndefined()
    await view.get('input[value="tongji-gold"]').setValue()
    await view.get('button.primary').trigger('click')
    await flushPromises()
    expect(api.setMyDecoration).toHaveBeenLastCalledWith({ decorationCode: 'tongji-gold' })
    expect(view.text()).toContain('已保存主页装扮「同济金辉」')
    expect(view.find('[role="alert"]').exists()).toBe(false)
  })

  it('refreshes membership status when the server rejects with VIP_REQUIRED', async () => {
    vi.mocked(api.setMyDecoration).mockRejectedValueOnce(
      new ApiError(403, 'VIP_REQUIRED', '仅有效 VIP 可设置主页装扮'),
    )
    vi.mocked(api.getMyMembership)
      .mockResolvedValueOnce(activeVip)
      .mockResolvedValueOnce(expiredVip)
    const view = await open()
    await view.get('input[value="tongji-gold"]').setValue()
    await view.get('button.primary').trigger('click')
    await flushPromises()
    expect(view.get('[role="alert"]').text()).toContain('仅有效 VIP')
    expect(api.getMyMembership).toHaveBeenCalledTimes(2)
    expect(view.get('button.primary').attributes('disabled')).toBeDefined()
  })

  it('routes expired sessions to login and ignores unsafe preview paths or markup names', async () => {
    vi.mocked(api.listDecorations).mockResolvedValueOnce({
      items: [
        {
          code: 'unsafe-item',
          name: '<img src=x onerror=alert(1)>',
          previewPath: 'https://evil.example/a.svg',
          vipOnly: true,
        },
      ],
    })
    const view = await open(activeVip)
    expect(view.text()).toContain('<img src=x onerror=alert(1)>')
    expect(view.find('img').exists()).toBe(false)

    vi.mocked(api.setMyDecoration).mockRejectedValueOnce(
      new ApiError(401, 'UNAUTHENTICATED', '请先登录'),
    )
    await view.get('button.primary').trigger('click')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(replace).toHaveBeenCalledWith('/login')
  })

  it('offers retry on catalog load failure and ignores stale responses after account switch', async () => {
    vi.mocked(api.listDecorations).mockRejectedValueOnce(new Error('offline'))
    const view = await open(activeVip)
    expect(view.get('[role="alert"]').text()).toContain('加载失败')

    let finish!: (value: { items: Decoration[] }) => void
    vi.mocked(api.listDecorations).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    await view.get('button.secondary').trigger('click')
    useSessionStore().user = { id: 1002, displayName: '同学乙', status: 'ACTIVE' }
    await flushPromises()
    finish({
      items: [
        {
          code: 'tongji-gold',
          name: '旧账号目录',
          previewPath: '/decorations/tongji-gold.svg',
          vipOnly: true,
        },
      ],
    })
    await flushPromises()
    expect(view.text()).not.toContain('旧账号目录')
  })
})
