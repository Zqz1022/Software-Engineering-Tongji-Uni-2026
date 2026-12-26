<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElAlert, ElButton } from 'element-plus'
import { useRouter } from 'vue-router'
import UserAvatar from '../../components/UserAvatar.vue'
import VipNickname from '../membership/VipNickname.vue'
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
const avatarFile = ref<File | null>(null)
const avatarPreview = ref<string | null>(null)
const avatarInput = ref<HTMLInputElement>()
const avatarSaving = ref(false)
const avatarError = ref('')
const avatarSuccess = ref('')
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
    session.applyProfile(current)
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
  if (saving.value || avatarSaving.value || loading.value || !profile.value) return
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
    session.applyProfile(saved)
    success.value = '资料已保存。'
  } catch (cause) {
    await handleError(cause, '保存结果暂时无法确认，请重新加载核对后再试。')
  } finally {
    saving.value = false
  }
}

onMounted(load)

function clearAvatar() {
  if (avatarPreview.value) URL.revokeObjectURL(avatarPreview.value)
  avatarPreview.value = null
  avatarFile.value = null
  if (avatarInput.value) avatarInput.value.value = ''
}

function selectAvatar(event: Event) {
  const input = event.target as HTMLInputElement
  const selected = input.files?.[0]
  if (!selected) return
  if (avatarPreview.value) URL.revokeObjectURL(avatarPreview.value)
  avatarPreview.value = null
  avatarFile.value = null
  avatarError.value = ''
  avatarSuccess.value = ''
  if (!['image/jpeg', 'image/png'].includes(selected.type)) {
    input.value = ''
    avatarError.value = '请选择 JPEG 或 PNG 图片。'
    return
  }
  if (!selected.size || selected.size > 2 * 1024 * 1024) {
    input.value = ''
    avatarError.value = '请选择不超过 2 MiB 的非空图片。'
    return
  }
  avatarFile.value = selected
  avatarPreview.value = URL.createObjectURL(selected)
}

function previewFailed() {
  if (!avatarPreview.value) return
  clearAvatar()
  avatarError.value = '图片无法读取，请重新选择。'
}

async function saveAvatar() {
  if (!avatarFile.value || !profile.value || avatarSaving.value || saving.value) return
  const userId = profile.value.id
  avatarSaving.value = true
  avatarError.value = ''
  avatarSuccess.value = ''
  try {
    const result = await api.updateMyAvatar(avatarFile.value)
    profile.value.avatarUrl = result.avatarUrl
    session.applyAvatar(userId, result.avatarUrl)
    clearAvatar()
    avatarSuccess.value = '头像已保存。'
  } catch (cause) {
    if (
      cause instanceof ApiError &&
      (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED')
    ) {
      await handleError(cause, '')
    } else {
      avatarError.value =
        cause instanceof ApiError ? cause.message : '保存结果暂时无法确认，请刷新核对后再试。'
    }
  } finally {
    avatarSaving.value = false
  }
}

onBeforeUnmount(clearAvatar)
</script>

<template>
  <section aria-labelledby="account-title">
    <header class="page-heading">
      <h1 id="account-title">编辑账号</h1>
      <p>设置头像、昵称与校区，让校园里的交流多一份熟悉。</p>
    </header>
    <div class="profile-panel" :aria-busy="loading || saving || avatarSaving">
      <p v-if="loading" class="muted" role="status">正在加载资料…</p>
      <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon role="alert" />
      <el-button v-if="!loading && !profile" @click="load">重新加载</el-button>
      <template v-if="!loading && profile">
        <div class="profile-identity">
          <UserAvatar
            class="profile-avatar"
            :src="avatarPreview ?? profile.avatarUrl"
            alt="账号头像"
            @error="previewFailed"
          />
          <div>
            <VipNickname tag="h2" :name="profile.displayName" :membership="profile.membership" />
            <p class="muted small">
              {{ avatarPreview ? '头像预览，保存后生效。' : '让大家更容易认出你。' }}
            </p>
          </div>
        </div>
        <form class="avatar-form" @submit.prevent="saveAvatar">
          <label for="avatar-file">选择头像</label>
          <input
            ref="avatarInput"
            id="avatar-file"
            type="file"
            accept="image/jpeg,image/png"
            :disabled="avatarSaving || saving"
            aria-describedby="avatar-hint"
            @change="selectAvatar"
          />
          <p id="avatar-hint" class="muted small">
            JPEG / PNG，不超过 2 MiB，宽高不超过 4096 像素。居中裁剪为方形头像。
          </p>
          <el-alert
            v-if="avatarError"
            :title="avatarError"
            type="error"
            :closable="false"
            show-icon
            role="alert"
          />
          <p v-if="avatarSuccess" class="profile-success" role="status">{{ avatarSuccess }}</p>
          <div v-if="avatarFile" class="profile-actions">
            <el-button
              type="primary"
              native-type="submit"
              :loading="avatarSaving"
              :disabled="avatarSaving || saving"
              >保存头像</el-button
            >
            <el-button :disabled="avatarSaving || saving" @click="clearAvatar">取消选择</el-button>
          </div>
        </form>
        <form class="profile-form" novalidate @submit.prevent="save">
          <div class="profile-field">
            <label for="profile-name">昵称</label>
            <input
              id="profile-name"
              v-model="displayName"
              type="text"
              autocomplete="nickname"
              :disabled="saving || avatarSaving"
              aria-describedby="name-hint"
              @input="edited"
            />
            <p id="name-hint" class="muted small">
              2—40 个字符，首尾空格不计入。<span>{{ length }} / 40</span>
            </p>
          </div>
          <div class="profile-field">
            <label for="profile-campus">校区</label>
            <select
              id="profile-campus"
              v-model="campus"
              :disabled="saving || avatarSaving"
              @change="edited"
            >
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
            <el-button
              type="primary"
              native-type="submit"
              :loading="saving"
              :disabled="saving || avatarSaving"
              >保存资料</el-button
            >
            <el-button :disabled="saving || avatarSaving" @click="reset">撤销修改</el-button>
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
.avatar-form {
  display: grid;
  gap: 0.8rem;
  padding-bottom: 1.5rem;
  margin-bottom: 1.5rem;
  border-bottom: 1px solid #e0e8ec;
}
.avatar-form label {
  font-weight: 600;
  font-size: 0.9rem;
}
.avatar-form input {
  width: 100%;
  min-width: 0;
  font: inherit;
  font-size: 0.85rem;
}
.avatar-form p {
  margin: 0;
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
