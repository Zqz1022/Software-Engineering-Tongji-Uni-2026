import { expect, test } from '@playwright/test'

// Browser form tests use explicit HTTP fixtures; real validation/session behavior is covered by EmailAuthIT.
test.beforeEach(async ({ page }) => {
  await page.route('**/api/v1/auth/**', (route) => {
    const path = new URL(route.request().url()).pathname
    const body = path.endsWith('/options')
      ? { devLoginEnabled: false, emailVerificationEnabled: true }
      : path.endsWith('/csrf')
        ? { headerName: 'X-CSRF-TOKEN', token: 'browser-test-csrf' }
        : { code: 'UNAUTHENTICATED', message: '请先登录', status: 401 }
    return route.fulfill({
      status: path.endsWith('/me') ? 401 : 200,
      contentType: 'application/json',
      body: JSON.stringify(body),
    })
  })
})

test('注册表单适配手机，发送验证码后倒计时，错误验证码显示服务端提示', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.route('**/api/v1/auth/email/codes', (route) => {
    expect(route.request().postDataJSON()).toEqual({
      email: 'student@example.com',
      purpose: 'REGISTER',
    })
    expect(route.request().headers()['x-csrf-token']).toBe('browser-test-csrf')
    return route.fulfill({
      status: 202,
      contentType: 'application/json',
      body: JSON.stringify({ retryAfterSeconds: 60 }),
    })
  })
  await page.route('**/api/v1/auth/email/register', (route) => {
    expect(route.request().postDataJSON()).toEqual({
      email: 'student@example.com',
      code: '012345',
      password: 'course-password',
      displayName: '校园同学',
    })
    return route.fulfill({
      status: 400,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'INVALID_VERIFICATION_CODE',
        message: '验证码不正确、已过期或已失效，请重新获取',
        status: 400,
      }),
    })
  })
  await page.goto('/login')
  await page.getByRole('button', { name: '注册', exact: true }).click()
  await page.getByLabel('邮箱', { exact: true }).fill('student@example.com')
  await page.getByLabel('昵称').fill('校园同学')
  await page.getByRole('button', { name: '发送验证码' }).click()
  await expect(page.getByRole('button', { name: /秒后重发/ })).toBeDisabled()
  await page.getByLabel('邮箱验证码').fill('012345')
  await page.getByLabel('密码', { exact: true }).fill('course-password')
  await page.getByLabel('确认密码').fill('course-password')
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: '创建账号', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('验证码不正确')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await expect(page.getByLabel('选择联调账号')).toHaveCount(0)
  await page.screenshot({ path: info.outputPath('email-register-mobile.png'), fullPage: true })
})

test('重置密码成功后回到密码登录，不自动建立会话', async ({ page }, info) => {
  await page.route('**/api/v1/auth/email/password-reset', (route) => {
    expect(route.request().postDataJSON()).toEqual({
      email: 'student@example.com',
      code: '654321',
      password: 'new-course-password',
    })
    return route.fulfill({ status: 204 })
  })
  await page.goto('/login')
  await page.getByRole('link', { name: '忘记密码？' }).click()
  await expect(page).toHaveURL(/\/forgot-password$/)
  await expect(page.getByRole('heading', { name: '找回密码' })).toBeVisible()
  await expect(page.getByRole('navigation', { name: '账号操作' })).toHaveCount(0)
  await page.reload()
  await expect(page.getByRole('heading', { name: '找回密码' })).toBeVisible()
  await page.getByLabel('邮箱', { exact: true }).fill('student@example.com')
  await page.getByLabel('邮箱验证码').fill('654321')
  await page.getByLabel('新密码', { exact: true }).fill('new-course-password')
  await page.getByLabel('确认密码').fill('new-course-password')
  await page.getByRole('button', { name: '重置密码', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('密码已重置')
  await expect(page.getByLabel('邮箱验证码')).toHaveCount(0)
  await expect(page.getByLabel('密码', { exact: true })).toHaveValue('')
  await expect(page).toHaveURL(/\/login$/)
  await page.screenshot({ path: info.outputPath('email-login-desktop.png'), fullPage: true })
})

test('已注册邮箱在申请注册码时明确提示，提供密码找回入口', async ({ page }) => {
  await page.route('**/api/v1/auth/email/codes', (route) =>
    route.fulfill({
      status: 409,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 'EMAIL_REGISTERED',
        message: '此邮箱已注册，请登录或找回密码',
        status: 409,
      }),
    }),
  )
  await page.goto('/login')
  await page.getByRole('button', { name: '注册', exact: true }).click()
  await page.getByLabel('邮箱', { exact: true }).fill('registered@example.com')
  await page.getByRole('button', { name: '发送验证码' }).click()
  await expect(page.getByRole('alert')).toContainText('此邮箱已注册，请登录或找回密码')
  await expect(page.getByRole('status')).toHaveCount(0)
  await page
    .getByRole('navigation', { name: '账号操作' })
    .getByRole('button', { name: '登录', exact: true })
    .click()
  await page.getByRole('link', { name: '忘记密码？' }).click()
  await expect(page).toHaveURL(/\/forgot-password$/)
  await page.getByRole('link', { name: '返回登录' }).click()
  await expect(page).toHaveURL(/\/login$/)
})
