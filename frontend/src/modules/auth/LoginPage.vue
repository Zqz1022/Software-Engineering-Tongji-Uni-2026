<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElAlert, ElButton, ElTag } from 'element-plus'
import { useRouter } from 'vue-router'
import { api, ApiError } from '../../api/client'
import { useSessionStore } from './session'
import PublicFooter from '../public/PublicFooter.vue'

const props = defineProps<{ recovery?: boolean }>()
const session = useSessionStore()
const router = useRouter()
const enabled = ref(false)
const verificationEnabled = ref(false)
const ready = ref(false)
const busy = ref(false)
const sending = ref(false)
const userId = ref(1001)
const error = ref('')
const notice = ref('')
const activeTab = ref<'login' | 'register'>('login')
const mode = computed(() => (props.recovery ? 'reset' : activeTab.value))
const email = ref('')
const password = ref('')
const confirmation = ref('')
const displayName = ref('')
const code = ref('')
const agreed = ref(false)
const cooldown = ref(0)
let cooldownUntil = 0
let timer: ReturnType<typeof setInterval> | undefined
const title = computed(
  () => ({ login: '登录', register: '创建账号', reset: '重置密码' })[mode.value],
)

onMounted(async () => {
  timer = setInterval(() => {
    cooldown.value = Math.max(0, Math.ceil((cooldownUntil - Date.now()) / 1000))
  }, 1000)
  try {
    const options = await api.options()
    enabled.value = options.devLoginEnabled
    verificationEnabled.value = options.emailVerificationEnabled
    ready.value = true
  } catch {
    error.value = '暂时无法连接服务，请稍后刷新重试。'
  }
})
onUnmounted(() => clearInterval(timer))
function switchMode(value: typeof activeTab.value) {
  activeTab.value = value
  password.value = ''
  confirmation.value = ''
  code.value = ''
  error.value = ''
  notice.value = ''
}
watch(
  () => props.recovery,
  () => switchMode('login'),
)
function waitToResend(seconds: number) {
  cooldownUntil = Date.now() + seconds * 1000
  cooldown.value = seconds
}
async function sendCode() {
  error.value = ''
  notice.value = ''
  const address = email.value.trim()
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address) || address.length > 254) {
    error.value = '请先填写有效的邮箱地址'
    return
  }
  sending.value = true
  try {
    const receipt = await api.requestEmailCode({
      email: address,
      purpose: mode.value === 'register' ? 'REGISTER' : 'RESET_PASSWORD',
    })
    waitToResend(receipt.retryAfterSeconds)
    notice.value =
      mode.value === 'register'
        ? '验证码邮件已发送，请查收邮箱（含垃圾邮件）。验证码 10 分钟内有效。'
        : '请求已受理。如果此邮箱已注册，你会收到重置验证码，请同时检查垃圾邮件。验证码 10 分钟内有效。'
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '发送失败，请稍后重试'
    if (cause instanceof ApiError && cause.retryAfter) waitToResend(cause.retryAfter)
  } finally {
    sending.value = false
  }
}
async function submit() {
  error.value = ''
  notice.value = ''
  if (mode.value !== 'login' && password.value !== confirmation.value) {
    error.value = '两次输入的密码不一致'
    return
  }
  if (mode.value === 'register' && !agreed.value) {
    error.value = '请先阅读并同意用户协议与隐私说明'
    return
  }
  busy.value = true
  try {
    const input = { email: email.value.trim(), password: password.value }
    if (mode.value === 'reset') {
      await api.resetEmailPassword({ ...input, code: code.value })
      session.user = null
      session.profile = null
      session.permissions = null
      await router.push('/login')
      notice.value = '密码已重置，原有登录已失效。请使用新密码登录。'
    } else {
      if (mode.value === 'register')
        await session.registerEmail({
          ...input,
          code: code.value,
          displayName: displayName.value.trim(),
        })
      else await session.loginEmail(input)
      password.value = ''
      confirmation.value = ''
      code.value = ''
      await router.push('/')
    }
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '操作失败，请重试'
  } finally {
    busy.value = false
  }
}
async function login() {
  busy.value = true
  error.value = ''
  try {
    await session.login(userId.value)
    await router.push('/')
  } catch (cause) {
    error.value = cause instanceof Error ? cause.message : '登录失败，请重试'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="login-shell">
    <main class="login-layout">
      <section class="intro">
        <p class="eyebrow">TONGJI CAMPUS FORUM</p>
        <h1>相聚校园，<br />让交流发生。</h1>
        <p>寻找课程伙伴，分享学习心得，发现校园里的新鲜事。</p>
        <div class="intro-tags">
          <span>课程组队</span><span>学习交流</span><span>校园生活</span>
        </div>
        <RouterLink class="learn-more" to="/about">了解项目，看看论坛的样子 →</RouterLink>
      </section>
      <section class="login-card" aria-labelledby="login-title">
        <h2 id="login-title">{{ recovery ? '找回密码' : '欢迎来到同济校园论坛' }}</h2>
        <p class="muted">
          {{ recovery ? '通过邮箱验证码设置新密码。' : '使用邮箱注册，登录后进入校园交流空间。' }}
        </p>
        <RouterLink v-if="recovery" class="back-to-login" to="/login">← 返回登录</RouterLink>
        <el-alert
          v-if="error"
          :title="error"
          type="error"
          :closable="false"
          show-icon
          role="alert"
        />
        <el-alert
          v-if="notice"
          :title="notice"
          type="success"
          :closable="false"
          show-icon
          role="status"
        />
        <template v-if="ready">
          <nav v-if="!recovery" class="auth-modes" aria-label="账号操作">
            <button
              type="button"
              :aria-pressed="mode === 'login'"
              :disabled="busy || sending"
              @click="switchMode('login')"
            >
              登录
            </button>
            <button
              type="button"
              :aria-pressed="mode === 'register'"
              :disabled="busy || sending || !verificationEnabled"
              @click="switchMode('register')"
            >
              注册
            </button>
          </nav>
          <form
            v-if="!recovery || verificationEnabled"
            class="login-form email-form"
            @submit.prevent="submit"
          >
            <fieldset :disabled="busy || sending">
              <label for="email-address">邮箱</label>
              <input
                id="email-address"
                v-model="email"
                type="email"
                autocomplete="username"
                maxlength="254"
                required
              />
              <template v-if="mode === 'register'">
                <label for="display-name">昵称</label>
                <input id="display-name" v-model="displayName" autocomplete="nickname" required />
                <p class="small muted">2—40 个字符，之后可以在账号页修改。</p>
              </template>
              <template v-if="mode !== 'login'">
                <label for="email-code">邮箱验证码</label>
                <div class="code-row">
                  <input
                    id="email-code"
                    v-model="code"
                    inputmode="numeric"
                    autocomplete="one-time-code"
                    pattern="[0-9]{6}"
                    maxlength="6"
                    required
                  />
                  <el-button :disabled="cooldown > 0" :loading="sending" @click="sendCode">{{
                    cooldown ? cooldown + ' 秒后重发' : '发送验证码'
                  }}</el-button>
                </div>
              </template>
              <label for="account-password">{{ mode === 'reset' ? '新密码' : '密码' }}</label>
              <input
                id="account-password"
                v-model="password"
                type="password"
                :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
                minlength="8"
                maxlength="64"
                required
              />
              <RouterLink
                v-if="mode === 'login' && verificationEnabled"
                class="forgot-password-link"
                to="/forgot-password"
                :aria-disabled="busy || sending"
                @click="
                  (event: MouseEvent) => {
                    if (busy || sending) event.preventDefault()
                  }
                "
                >忘记密码？</RouterLink
              >
              <p v-if="mode !== 'login'" class="small muted">
                设置 8—64 位密码，建议使用与其他网站不同的密码。
              </p>
              <template v-if="mode !== 'login'">
                <label for="confirm-password">确认密码</label>
                <input
                  id="confirm-password"
                  v-model="confirmation"
                  type="password"
                  autocomplete="new-password"
                  minlength="8"
                  maxlength="64"
                  required
                />
              </template>
              <label v-if="mode === 'register'" class="agreement"
                ><input v-model="agreed" type="checkbox" required />我已阅读并同意
                <RouterLink to="/terms" target="_blank">用户协议</RouterLink>与<RouterLink
                  to="/privacy"
                  target="_blank"
                  >隐私说明</RouterLink
                ></label
              >
              <el-button type="primary" native-type="submit" :loading="busy">{{ title }}</el-button>
            </fieldset>
          </form>
          <p v-if="!verificationEnabled" class="small muted">
            邮箱验证暂未开放，已有账号仍可登录。
          </p>
        </template>
        <p v-else-if="!error" class="muted" role="status">正在连接服务…</p>
        <form v-if="enabled && !recovery" class="login-form dev-form" @submit.prevent="login">
          <el-tag type="warning" effect="plain">本地开发环境</el-tag>
          <label for="dev-user">选择联调账号</label>
          <select id="dev-user" v-model="userId" :disabled="busy">
            <option :value="1001">开发用户一</option>
            <option :value="1002">开发用户二</option>
            <option :value="1003">开发用户三</option>
            <option :value="1004">开发用户四</option>
            <option :value="1005">开发管理员一</option>
            <option :value="1006">开发管理员二</option>
          </select>
          <el-button type="primary" native-type="submit" :loading="busy">进入论坛</el-button>
          <p class="small muted">
            这些账号仅供本地联调；用户二、三为版主，管理员账号用于平台治理测试。
          </p>
        </form>
      </section>
    </main>
    <PublicFooter />
  </div>
</template>

<style scoped>
.forgot-password-link {
  justify-self: end;
  font-size: 0.88rem;
  text-underline-offset: 4px;
}
.back-to-login {
  display: inline-block;
  margin-bottom: 1rem;
  font-size: 0.88rem;
  text-underline-offset: 4px;
}
.login-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.login-layout {
  min-height: 0;
  flex: 1;
  width: 100%;
}
.learn-more {
  display: inline-block;
  margin-top: 1.5rem;
  font-size: 0.88rem;
  text-underline-offset: 5px;
}

.login-card {
  min-width: 0;
}
.auth-modes {
  display: flex;
  gap: 1rem;
  margin-top: 1.5rem;
  flex-wrap: wrap;
}
.auth-modes button {
  background: transparent;
  border: 0;
  padding: 0.5rem 0;
  color: #607583;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}
.auth-modes button[aria-pressed='true'] {
  color: #1d5a7a;
  border-bottom-color: #1d5a7a;
}
.auth-modes button:disabled {
  opacity: 0.5;
  cursor: default;
}
.email-form fieldset {
  margin: 0;
  padding: 0;
  border: 0;
  min-width: 0;
  display: grid;
  gap: 0.75rem;
}
.email-form input:not([type='checkbox']) {
  width: 100%;
  min-width: 0;
  padding: 0.7rem;
  font: inherit;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  color: #17354a;
  background: white;
}
.email-form p {
  margin: 0;
}
.code-row {
  display: flex;
  gap: 0.5rem;
  align-items: center;
}
.code-row input {
  flex: 1;
}
.agreement {
  font-size: 0.8rem;
  line-height: 1.8;
}
.agreement a {
  text-decoration: underline;
}
.dev-form {
  border-top: 1px solid #d9e3e8;
  padding-top: 1.5rem;
}
</style>
