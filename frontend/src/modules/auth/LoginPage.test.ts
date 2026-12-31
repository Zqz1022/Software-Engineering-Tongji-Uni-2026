import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { api, ApiError } from '../../api/client'
import LoginPage from './LoginPage.vue'

const push = vi.hoisted(() => vi.fn())
vi.mock('vue-router', () => ({ useRouter: () => ({ push }) }))
let wrapper: VueWrapper
beforeEach(() => {
  setActivePinia(createPinia())
  vi.spyOn(api, 'options').mockResolvedValue({
    devLoginEnabled: false,
    emailVerificationEnabled: true,
  })
  push.mockReset()
})
afterEach(() => {
  wrapper?.unmount()
  vi.restoreAllMocks()
})
async function open() {
  wrapper = mount(LoginPage, { global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } } })
  await flushPromises()
}
async function select(name: string) {
  await wrapper
    .findAll('.auth-modes button')
    .find((button) => button.text() === name)!
    .trigger('click')
}
async function fillRegistration() {
  await select('注册')
  await wrapper.get('#email-address').setValue('student@example.com')
  await wrapper.get('#display-name').setValue('校园同学')
  await wrapper.get('#email-code').setValue('012345')
  await wrapper.get('#account-password').setValue('course-password')
  await wrapper.get('#confirm-password').setValue('course-password')
  await wrapper.get('input[type=checkbox]').setValue(true)
}
it('logs in using email and password, with no public fixture selector', async () => {
  const login = vi
    .spyOn(api, 'loginEmail')
    .mockResolvedValue({ id: 2000, displayName: '校园同学', status: 'ACTIVE' })
  await open()
  expect(wrapper.find('#dev-user').exists()).toBe(false)
  await wrapper.get('#email-address').setValue('student@example.com')
  await wrapper.get('#account-password').setValue('course-password')
  await wrapper.get('.email-form').trigger('submit')
  await flushPromises()
  expect(login).toHaveBeenCalledWith({ email: 'student@example.com', password: 'course-password' })
  expect(push).toHaveBeenCalledWith('/')
})
it('registers after verification and agreement and navigates to the forum', async () => {
  const register = vi
    .spyOn(api, 'registerEmail')
    .mockResolvedValue({ id: 2000, displayName: '校园同学', status: 'ACTIVE' })
  await open()
  await fillRegistration()
  await wrapper.get('.email-form').trigger('submit')
  await flushPromises()
  expect(register).toHaveBeenCalledWith({
    email: 'student@example.com',
    password: 'course-password',
    displayName: '校园同学',
    code: '012345',
  })
  expect(push).toHaveBeenCalledWith('/')
})
it('rejects mismatched passwords before sending registration', async () => {
  const register = vi.spyOn(api, 'registerEmail')
  await open()
  await fillRegistration()
  await wrapper.get('#confirm-password').setValue('different-password')
  await wrapper.get('.email-form').trigger('submit')
  expect(wrapper.text()).toContain('两次输入的密码不一致')
  expect(register).not.toHaveBeenCalled()
})
it('shows code cooldown and uses the reset purpose for password recovery', async () => {
  const send = vi.spyOn(api, 'requestEmailCode').mockResolvedValue({ retryAfterSeconds: 60 })
  const reset = vi.spyOn(api, 'resetEmailPassword').mockResolvedValue(undefined)
  await open()
  await select('忘记密码')
  await wrapper.get('#email-address').setValue('student@example.com')
  await wrapper.get('.code-row button').trigger('click')
  await flushPromises()
  expect(send).toHaveBeenCalledWith({ email: 'student@example.com', purpose: 'RESET_PASSWORD' })
  expect(wrapper.get('.code-row button').attributes('disabled')).toBeDefined()
  expect(wrapper.text()).toContain('60 秒后重发')
  await wrapper.get('#email-code').setValue('012345')
  await wrapper.get('#account-password').setValue('new-password')
  await wrapper.get('#confirm-password').setValue('new-password')
  await wrapper.get('.email-form').trigger('submit')
  await flushPromises()
  expect(reset).toHaveBeenCalledWith({
    email: 'student@example.com',
    code: '012345',
    password: 'new-password',
  })
  expect(wrapper.text()).toContain('密码已重置')
  expect(wrapper.find('#email-code').exists()).toBe(false)
  expect(push).not.toHaveBeenCalled()
})
it('honors server throttling and displays the returned error', async () => {
  vi.spyOn(api, 'requestEmailCode').mockRejectedValue(
    new ApiError(429, 'RATE_LIMITED', '请求过于频繁', 120),
  )
  await open()
  await select('注册')
  await wrapper.get('#email-address').setValue('student@example.com')
  await wrapper.get('.code-row button').trigger('click')
  await flushPromises()
  expect(wrapper.text()).toContain('请求过于频繁')
  expect(wrapper.get('.code-row button').text()).toContain('120 秒后重发')
})
it('keeps password login available when email verification is disabled', async () => {
  vi.mocked(api.options).mockResolvedValue({
    devLoginEnabled: false,
    emailVerificationEnabled: false,
  })
  await open()
  expect(wrapper.find('#account-password').exists()).toBe(true)
  expect(wrapper.findAll('.auth-modes button')[1]!.attributes('disabled')).toBeDefined()
  expect(wrapper.findAll('.auth-modes button')[2]!.attributes('disabled')).toBeDefined()
  expect(wrapper.text()).toContain('邮箱验证暂未开放')
})
