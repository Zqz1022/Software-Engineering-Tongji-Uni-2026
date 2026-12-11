import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, type PublicUser } from '../../api/client'
import { useSessionStore } from '../auth/session'
import AccountPage from './AccountPage.vue'

const { replace } = vi.hoisted(() => ({ replace: vi.fn() }))
vi.mock('vue-router', () => ({ useRouter: () => ({ replace }) }))
const initial: PublicUser = {
  id: 1001,
  displayName: '同济同学',
  avatarUrl: null,
  campus: null,
  membership: { active: false, expiresAt: null, goldName: false, decorationCode: null },
}
const mounted: ReturnType<typeof mount>[] = []

beforeEach(() => {
  setActivePinia(createPinia())
  useSessionStore().user = { id: 1001, displayName: initial.displayName, status: 'ACTIVE' }
  vi.spyOn(api, 'myProfile').mockResolvedValue({ ...initial })
  vi.spyOn(api, 'campuses').mockResolvedValue({ items: [{ code: 'JIADING', name: '嘉定' }] })
})
afterEach(() => {
  mounted.splice(0).forEach((wrapper) => wrapper.unmount())
})
async function page() {
  const wrapper = mount(AccountPage)
  mounted.push(wrapper)
  await flushPromises()
  return wrapper
}

describe('account profile', () => {
  it('loads persisted values and uses campus options from the API', async () => {
    const wrapper = await page()
    expect(wrapper.get<HTMLInputElement>('#profile-name').element.value).toBe(initial.displayName)
    expect(wrapper.get<HTMLSelectElement>('#profile-campus').element.value).toBe('')
    expect(wrapper.get('option[value="JIADING"]').text()).toBe('嘉定')
  })

  it('validates nickname by Unicode code points and requires campus before writing', async () => {
    const update = vi
      .spyOn(api, 'updateMyProfile')
      .mockResolvedValue({ ...initial, campus: 'JIADING', displayName: '😀'.repeat(40) })
    const wrapper = await page()
    await wrapper.get('#profile-name').setValue('😀')
    await wrapper.get('form').trigger('submit')
    expect(wrapper.text()).toContain('昵称需为 2—40 个字符')
    await wrapper.get('#profile-name').setValue('😀'.repeat(41))
    await wrapper.get('form').trigger('submit')
    expect(update).not.toHaveBeenCalled()
    await wrapper.get('#profile-name').setValue('😀'.repeat(40))
    await wrapper.get('form').trigger('submit')
    expect(wrapper.text()).toContain('请选择校区。')
    await wrapper.get('#profile-campus').setValue('JIADING')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(update).toHaveBeenCalledWith({ displayName: '😀'.repeat(40), campus: 'JIADING' })
  })

  it('updates the header name only after save succeeds and prevents parallel submissions', async () => {
    let finish!: (user: PublicUser) => void
    const update = vi.spyOn(api, 'updateMyProfile').mockImplementation(
      () =>
        new Promise((resolve) => {
          finish = resolve
        }),
    )
    const wrapper = await page()
    await wrapper.get('#profile-name').setValue('  新昵称  ')
    await wrapper.get('#profile-campus').setValue('JIADING')
    await wrapper.get('form').trigger('submit')
    await wrapper.get('form').trigger('submit')
    expect(update).toHaveBeenCalledTimes(1)
    expect(wrapper.get<HTMLInputElement>('#profile-name').element.disabled).toBe(true)
    expect(useSessionStore().user?.displayName).toBe(initial.displayName)
    finish({ ...initial, displayName: '新昵称', campus: 'JIADING' })
    await flushPromises()
    expect(useSessionStore().user?.displayName).toBe('新昵称')
    expect(wrapper.text()).toContain('资料已保存')
    await wrapper.get('#profile-name').setValue('尚未保存')
    expect(wrapper.text()).not.toContain('资料已保存')
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '撤销修改')!
      .trigger('click')
    expect(wrapper.get<HTMLInputElement>('#profile-name').element.value).toBe('新昵称')
  })

  it('keeps unsaved input and does not claim success after a failed request', async () => {
    vi.spyOn(api, 'updateMyProfile').mockRejectedValue(new ApiError(403, 'FORBIDDEN', '请求被拒绝'))
    const wrapper = await page()
    await wrapper.get('#profile-name').setValue('尚未保存')
    await wrapper.get('#profile-campus').setValue('JIADING')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('请求被拒绝')
    expect(wrapper.text()).not.toContain('资料已保存')
    expect(wrapper.get<HTMLInputElement>('#profile-name').element.value).toBe('尚未保存')
    expect(useSessionStore().user?.displayName).toBe(initial.displayName)
  })

  it('returns expired sessions to login without replaying the write', async () => {
    const update = vi
      .spyOn(api, 'updateMyProfile')
      .mockRejectedValue(new ApiError(401, 'UNAUTHENTICATED', '请先登录'))
    const wrapper = await page()
    await wrapper.get('#profile-campus').setValue('JIADING')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(replace).toHaveBeenCalledWith('/login')
    expect(update).toHaveBeenCalledTimes(1)
  })

  it('offers a retry instead of an editable empty form after a load failure', async () => {
    vi.mocked(api.myProfile).mockRejectedValueOnce(new Error('offline'))
    const wrapper = await page()
    expect(wrapper.find('form').exists()).toBe(false)
    await wrapper.get('button').trigger('click')
    await flushPromises()
    expect(wrapper.find('form').exists()).toBe(true)
  })
})
