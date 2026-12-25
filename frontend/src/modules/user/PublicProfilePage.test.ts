import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { reactive } from 'vue'
import { api, type PublicUser } from '../../api/client'
import { useSessionStore } from '../auth/session'
import PublicProfilePage from './PublicProfilePage.vue'

const route = reactive({ params: { userId: '1001' } })
vi.mock('vue-router', () => ({ useRoute: () => route }))

const expiresAt = '2028-05-01T12:00:00.000Z'
const vipProfile: PublicUser = {
  id: 1001,
  displayName: '开发用户一',
  avatarUrl: null,
  campus: 'SIPING',
  membership: {
    active: true,
    expiresAt,
    goldName: true,
    decorationCode: 'tongji-gold',
  },
}

let wrapper: ReturnType<typeof mount> | undefined

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] })
  vi.setSystemTime(Date.parse(expiresAt) - 1)
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: '开发用户一', status: 'ACTIVE' }
  route.params.userId = '1001'
  vi.spyOn(api, 'publicProfile').mockResolvedValue(vipProfile)
  vi.spyOn(api, 'campuses').mockResolvedValue({ items: [{ code: 'SIPING', name: '四平路' }] })
  vi.spyOn(api, 'listDecorations').mockResolvedValue({
    items: [
      {
        code: 'tongji-gold',
        name: '同济金辉',
        previewPath: '/decorations/tongji-gold.svg',
        vipOnly: true,
      },
    ],
  })
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = undefined
  vi.restoreAllMocks()
  vi.useRealTimers()
})

async function open() {
  wrapper = mount(PublicProfilePage, {
    global: {
      stubs: {
        RouterLink: { props: ['to'], template: '<a :href="String(to)"><slot /></a>' },
        UserAvatar: true,
        StartChatButton: true,
      },
    },
  })
  await flushPromises()
  return wrapper
}

describe('US-25 个人主页金色昵称与装扮展示', () => {
  it('renders gold nickname and built-in decoration banner for active VIP and removes both on expiry', async () => {
    const view = await open()
    expect(view.get('section.public-profile').attributes('data-decoration')).toBe('tongji-gold')
    expect(view.get('.profile-banner img').attributes('src')).toBe('/decorations/tongji-gold.svg')
    expect(view.get('h1.gold').text()).toBe('开发用户一')
    expect(view.text()).toContain('VIP 主页装扮 · 同济金辉')
    expect(view.text()).toContain('设置主页装扮')

    await vi.advanceTimersByTimeAsync(1)
    await flushPromises()
    expect(view.get('section.public-profile').attributes('data-decoration')).toBeUndefined()
    expect(view.find('.profile-banner').exists()).toBe(false)
    expect(view.find('h1.gold').exists()).toBe(false)
    expect(view.get('h1').text()).toBe('开发用户一')
  })

  it('renders ordinary profile without decoration or gold nickname', async () => {
    vi.mocked(api.publicProfile).mockResolvedValueOnce({
      ...vipProfile,
      id: 1004,
      displayName: '普通同学',
      membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
    })
    route.params.userId = '1004'
    const view = await open()
    expect(view.find('.profile-banner').exists()).toBe(false)
    expect(view.find('.gold').exists()).toBe(false)
    expect(view.text()).toContain('普通同学')
    expect(view.text()).not.toContain('设置主页装扮')
  })
})
