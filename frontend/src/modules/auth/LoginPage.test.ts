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
async function open(recovery = false) {
  wrapper = mount(LoginPage, {
    props: { recovery },
    global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } },
  })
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
  await open(true)
  push.mockImplementation(() => wrapper.setProps({ recovery: false }))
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
  expect(push).toHaveBeenCalledWith('/login')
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
  expect(wrapper.find('.forgot-password-link').exists()).toBe(false)
  expect(wrapper.text()).toContain('邮箱验证暂未开放')
})

it('shows an explicit registered-email error without a sent notice or cooldown', async () => {
  vi.spyOn(api, 'requestEmailCode').mockRejectedValue(
    new ApiError(409, 'EMAIL_REGISTERED', '此邮箱已注册，请登录或找回密码'),
  )
  await open()
  await select('注册')
  await wrapper.get('#email-address').setValue('student@example.com')
  await wrapper.get('.code-row button').trigger('click')
  await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toContain('此邮箱已注册')
  expect(wrapper.find('[role="status"]').exists()).toBe(false)
  expect(wrapper.get('.code-row button').text()).toBe('发送验证码')
})
it('places password recovery below the login password input instead of in the tabs', async () => {
  await open()
  expect(wrapper.get('#account-password + .forgot-password-link').text()).toBe('忘记密码？')
  expect(wrapper.get('.auth-modes').text()).not.toContain('忘记密码')
  await select('注册')
  expect(wrapper.find('.forgot-password-link').exists()).toBe(false)
})
it('renders a standalone recovery page without login tabs or development accounts', async () => {
  vi.mocked(api.options).mockResolvedValue({
    devLoginEnabled: true,
    emailVerificationEnabled: true,
  })
  await open(true)
  expect(wrapper.get('#login-title').text()).toBe('找回密码')
  expect(wrapper.find('.auth-modes').exists()).toBe(false)
  expect(wrapper.find('#dev-user').exists()).toBe(false)
  expect(wrapper.get('.back-to-login').text()).toContain('返回登录')
})
