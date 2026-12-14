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
  vi.stubGlobal(
    'URL',
    Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:preview'), revokeObjectURL: vi.fn() }),
  )
})
afterEach(() => {
  mounted.splice(0).forEach((wrapper) => wrapper.unmount())
  vi.unstubAllGlobals()
})
async function page() {
  const wrapper = mount(AccountPage)
  mounted.push(wrapper)
  await flushPromises()
  return wrapper
}

describe('account profile', () => {
  async function selectFile(wrapper: Awaited<ReturnType<typeof page>>, file: File) {
    const input = wrapper.get<HTMLInputElement>('#avatar-file')
    Object.defineProperty(input.element, 'files', { configurable: true, value: [file] })
    await input.trigger('change')
  }

  it('previews before upload, saves independently of campus and updates the shared avatar', async () => {
    const upload = vi
      .spyOn(api, 'updateMyAvatar')
      .mockResolvedValue({ avatarUrl: '/api/v1/users/1001/avatar?v=new' })
    const wrapper = await page()
    await wrapper.get('#profile-name').setValue('尚未保存的昵称')
    const file = new File(['image'], 'me.png', { type: 'image/png' })
    await selectFile(wrapper, file)
    expect(upload).not.toHaveBeenCalled()
    expect(wrapper.get('img[alt="账号头像"]').attributes('src')).toBe('blob:preview')
    await wrapper.get('form.avatar-form').trigger('submit')
    await flushPromises()
    expect(upload).toHaveBeenCalledWith(file)
    expect(useSessionStore().avatarUrl).toBe('/api/v1/users/1001/avatar?v=new')
    expect(wrapper.get<HTMLInputElement>('#profile-name').element.value).toBe('尚未保存的昵称')
    expect(wrapper.text()).toContain('头像已保存')
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview')
  })

  it('rejects unsupported or oversized files before upload and cancels a valid selection', async () => {
    const upload = vi.spyOn(api, 'updateMyAvatar')
    const wrapper = await page()
    await selectFile(wrapper, new File(['<svg/>'], 'me.svg', { type: 'image/svg+xml' }))
    expect(wrapper.text()).toContain('请选择 JPEG 或 PNG')
    await selectFile(wrapper, new File([new Uint8Array(2097153)], 'me.png', { type: 'image/png' }))
    expect(wrapper.text()).toContain('不超过 2 MiB')
    await selectFile(wrapper, new File(['png'], 'me.png', { type: 'image/png' }))
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '取消选择')!
      .trigger('click')
    expect(wrapper.find('img').exists()).toBe(false)
    expect(upload).not.toHaveBeenCalled()
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview')
  })

  it('keeps the saved avatar on failure and prevents duplicate uploads', async () => {
    let fail!: (cause: Error) => void
    const upload = vi.spyOn(api, 'updateMyAvatar').mockImplementation(
      () =>
        new Promise((_, reject) => {
          fail = reject
        }),
    )
    const wrapper = await page()
    await selectFile(wrapper, new File(['png'], 'me.png', { type: 'image/png' }))
    await wrapper.get('form.avatar-form').trigger('submit')
    await wrapper.get('form.avatar-form').trigger('submit')
    expect(upload).toHaveBeenCalledTimes(1)
    fail(new ApiError(400, 'INVALID_AVATAR', '图片不合法'))
    await flushPromises()
    expect(wrapper.text()).toContain('图片不合法')
    expect(wrapper.text()).not.toContain('头像已保存')
    expect(useSessionStore().avatarUrl).toBeNull()
    expect(wrapper.get('img').attributes('src')).toBe('blob:preview')
  })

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
    await wrapper.get('form.profile-form').trigger('submit')
    expect(wrapper.text()).toContain('昵称需为 2—40 个字符')
    await wrapper.get('#profile-name').setValue('😀'.repeat(41))
    await wrapper.get('form.profile-form').trigger('submit')
    expect(update).not.toHaveBeenCalled()
    await wrapper.get('#profile-name').setValue('😀'.repeat(40))
    await wrapper.get('form.profile-form').trigger('submit')
    expect(wrapper.text()).toContain('请选择校区。')
    await wrapper.get('#profile-campus').setValue('JIADING')
    await wrapper.get('form.profile-form').trigger('submit')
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
    await wrapper.get('form.profile-form').trigger('submit')
    await wrapper.get('form.profile-form').trigger('submit')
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
    await wrapper.get('form.profile-form').trigger('submit')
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
    await wrapper.get('form.profile-form').trigger('submit')
    await flushPromises()
    expect(useSessionStore().user).toBeNull()
    expect(replace).toHaveBeenCalledWith('/login')
    expect(update).toHaveBeenCalledTimes(1)
  })

  it('offers a retry instead of an editable empty form after a load failure', async () => {
    vi.mocked(api.myProfile).mockRejectedValueOnce(new Error('offline'))
    const wrapper = await page()
    expect(wrapper.find('form.profile-form').exists()).toBe(false)
    await wrapper.get('button').trigger('click')
    await flushPromises()
    expect(wrapper.find('form.profile-form').exists()).toBe(true)
  })
})
