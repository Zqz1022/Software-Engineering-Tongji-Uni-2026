<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElAlert, ElButton } from 'element-plus'
import { useRouter } from 'vue-router'
import AppIcon from '../../components/AppIcon.vue'
import {
  api,
  ApiError,
  type CampusItem,
  type ProfileUpdate,
  type PublicUser,
} from '../../api/client'
import { useSessionStore } from '../auth/session'

const router = useRouter()
const session = useSessionStore()
const profile = ref<PublicUser | null>(null)
const campuses = ref<CampusItem[]>([])
const displayName = ref('')
const campus = ref<ProfileUpdate['campus'] | ''>('')
const loading = ref(true)
const saving = ref(false)
const error = ref('')
const success = ref('')
const validation = ref('')
const avatarFailed = ref(false)
const length = computed(() => Array.from(displayName.value.trim()).length)

function fillProfile(value: PublicUser) {
  profile.value = value
  displayName.value = value.displayName
  campus.value = value.campus ?? ''
}

async function handleError(cause: unknown, fallback: string) {
  if (cause instanceof ApiError && cause.status === 401) {
    session.user = null
    await router.replace('/login')
    return
  }
  if (cause instanceof ApiError && cause.code === 'ACCOUNT_RESTRICTED') {
    session.user = null
    profile.value = null
  }
  error.value = cause instanceof ApiError ? cause.message : fallback
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [current, options] = await Promise.all([api.myProfile(), api.campuses()])
    fillProfile(current)
    campuses.value = options.items
  } catch (cause) {
    await handleError(cause, '资料加载失败，请重试。')
  } finally {
    loading.value = false
  }
}

function edited() {
  validation.value = ''
  success.value = ''
}

function reset() {
  if (profile.value) fillProfile(profile.value)
  edited()
  error.value = ''
}

async function save() {
  if (saving.value || loading.value || !profile.value) return
  success.value = ''
  error.value = ''
  if (length.value < 2 || length.value > 40) {
    validation.value = '昵称需为 2—40 个字符。'
    return
  }
  if (!campus.value) {
    validation.value = '请选择校区。'
    return
  }
  validation.value = ''
  saving.value = true
  try {
    const saved = await api.updateMyProfile({
      displayName: displayName.value.trim(),
      campus: campus.value,
    })
    fillProfile(saved)
    if (session.user?.id === saved.id) session.user.displayName = saved.displayName
    success.value = '资料已保存。'
  } catch (cause) {
    await handleError(cause, '保存结果暂时无法确认，请重新加载核对后再试。')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <section aria-labelledby="account-title">
    <header class="page-heading">
      <h1 id="account-title">编辑账号</h1>
      <p>完善昵称与校区，让校园里的交流多一份熟悉。</p>
    </header>
    <div class="profile-panel" :aria-busy="loading || saving">
      <p v-if="loading" class="muted" role="status">正在加载资料…</p>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon role="alert" />
      <el-button v-if="!loading && !profile" @click="load">重新加载</el-button>
      <template v-if="!loading && profile">
        <div class="profile-identity">
          <span class="avatar profile-avatar">
            <img
              v-if="profile.avatarUrl && !avatarFailed"
              :src="profile.avatarUrl"
              alt="账号头像"
              referrerpolicy="no-referrer"
              @error="avatarFailed = true"
            />
            <AppIcon v-else name="account" />
          </span>
          <div>
            <h2>{{ profile.displayName }}</h2>
            <p class="muted small">头像来自登录账号。</p>
          </div>
        </div>
        <form class="profile-form" novalidate @submit.prevent="save">
          <div class="profile-field">
            <label for="profile-name">昵称</label>
            <input
              id="profile-name"
              v-model="displayName"
              type="text"
              autocomplete="nickname"
              :disabled="saving"
              aria-describedby="name-hint"
              @input="edited"
            />
            <p id="name-hint" class="muted small">
              2—40 个字符，首尾空格不计入。<span>{{ length }} / 40</span>
            </p>
          </div>
          <div class="profile-field">
            <label for="profile-campus">校区</label>
            <select id="profile-campus" v-model="campus" :disabled="saving" @change="edited">
              <option disabled value="">请选择校区</option>
              <option v-for="item in campuses" :key="item.code" :value="item.code">
                {{ item.name }}
              </option>
            </select>
          </div>
          <el-alert
            v-if="validation"
            :title="validation"
            type="error"
            :closable="false"
            show-icon
            role="alert"
          />
          <p v-if="success" class="profile-success" role="status">{{ success }}</p>
          <div class="profile-actions">
            <el-button type="primary" native-type="submit" :loading="saving" :disabled="saving"
              >保存资料</el-button
            >
            <el-button :disabled="saving" @click="reset">撤销修改</el-button>
          </div>
        </form>
      </template>
    </div>
  </section>
</template>

<style scoped>
.profile-panel {
  max-width: 680px;
  padding: 2rem;
  border: 1px solid #e0e8ec;
  border-radius: 20px;
  background: white;
  box-shadow: 0 8px 32px #17354a03;
}
.profile-panel > .el-alert {
  margin-bottom: 1.5rem;
}
.profile-identity {
  display: flex;
  align-items: center;
  gap: 1rem;
  margin-bottom: 2rem;
}
.profile-identity h2 {
  margin-bottom: 0.3rem;
  overflow-wrap: anywhere;
}
.profile-identity p {
  margin-bottom: 0;
}
.profile-avatar {
  width: 58px;
  height: 58px;
  overflow: hidden;
}
.profile-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.profile-form {
  display: grid;
  gap: 1.5rem;
}
.profile-field {
  display: grid;
  gap: 0.6rem;
}
.profile-field label {
  font-weight: 600;
  font-size: 0.9rem;
}
.profile-field input {
  width: 100%;
  min-width: 0;
  padding: 0.7rem;
  font: inherit;
  border: 1px solid #bccdd7;
  border-radius: 6px;
  color: #17354a;
  background: white;
}
.profile-field input:focus-visible,
.profile-field select:focus-visible {
  outline: 2px solid #1d5a7a;
  outline-offset: 2px;
}
.profile-field p {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 0.4rem;
  margin: 0;
}
.profile-success {
  margin: 0;
  color: #237149;
}
.profile-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.8rem;
}
.profile-actions .el-button {
  margin: 0;
}
@media (max-width: 760px) {
  .profile-panel {
    padding: 1.5rem;
    border-radius: 16px;
  }
}
</style>
