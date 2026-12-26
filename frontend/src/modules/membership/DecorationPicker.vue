<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api, ApiError, type Decoration, type MembershipView } from '../../api/client'
import UserAvatar from '../../components/UserAvatar.vue'
import { useSessionStore } from '../auth/session'
import { resolveDecorationTheme, safePreviewPath } from './decorations'
import { useMembershipClock } from './membershipTime'
import VipNickname from './VipNickname.vue'

const props = defineProps<{ membership?: MembershipView | null }>()
const emit = defineEmits<{ updated: [MembershipView] }>()

const router = useRouter()
const session = useSessionStore()
const items = ref<Decoration[]>([])
const localMembership = ref<MembershipView | null>(null)
const selectedCode = ref<string | null>(null)
const loading = ref(true)
const saving = ref(false)
const loadError = ref('')
const actionError = ref('')
const notice = ref('')
let loadVersion = 0
let saveVersion = 0
let accountVersion = 0
let hasUnsavedChoice = false

const effectiveMembership = computed(() => props.membership ?? localMembership.value)
const clock = useMembershipClock(() => [effectiveMembership.value ?? undefined])
const isVip = computed(() => clock.isActive(effectiveMembership.value ?? undefined))
const activeDecorationCode = computed(() =>
  clock.decorationCode(effectiveMembership.value ?? undefined),
)
const previewCode = computed(() => selectedCode.value ?? activeDecorationCode.value)
const previewTheme = computed(() => resolveDecorationTheme(previewCode.value, items.value))
const activeTheme = computed(() => resolveDecorationTheme(activeDecorationCode.value, items.value))
const canSave = computed(
  () =>
    isVip.value &&
    !saving.value &&
    !!selectedCode.value &&
    selectedCode.value !== activeDecorationCode.value,
)
const canClear = computed(
  () =>
    !saving.value &&
    (!!activeDecorationCode.value || (!isVip.value && !!effectiveMembership.value?.expiresAt)),
)

async function load({ preserveActionError = false }: { preserveActionError?: boolean } = {}) {
  const currentLoad = ++loadVersion
  const account = accountVersion
  const userId = session.user?.id
  const isCurrent = () =>
    currentLoad === loadVersion && account === accountVersion && session.user?.id === userId
  loading.value = true
  loadError.value = ''
  if (!preserveActionError) actionError.value = ''
  notice.value = ''
  if (!userId) {
    items.value = []
    loading.value = false
    return
  }
  try {
    const [catalog, status] = await Promise.all([
      api.listDecorations(),
      props.membership === undefined ? api.getMyMembership() : Promise.resolve(null),
    ])
    if (!isCurrent()) return
    items.value = catalog.items
    if (status) {
      localMembership.value = status
      session.applyMembership(userId, status)
    }
    syncSelection()
  } catch (cause) {
    if (!isCurrent()) return
    if (cause instanceof ApiError && cause.status === 401) {
      session.user = null
      session.profile = null
      await router.replace('/login')
      return
    }
    if (cause instanceof ApiError && cause.code === 'ACCOUNT_RESTRICTED') {
      session.user = null
      session.profile = null
    }
    loadError.value =
      cause instanceof ApiError ? cause.message : '主页装扮目录加载失败，请稍后重试。'
  } finally {
    if (currentLoad === loadVersion && account === accountVersion) loading.value = false
  }
}

function syncSelection(currentCode = activeDecorationCode.value) {
  if (
    hasUnsavedChoice &&
    isVip.value &&
    items.value.some((item) => item.code === selectedCode.value)
  )
    return
  hasUnsavedChoice = false
  selectedCode.value =
    items.value.find((item) => item.code === currentCode)?.code ?? items.value[0]?.code ?? null
}

watch(
  () => props.membership,
  (value) => {
    if (value) syncSelection()
  },
)

watch(
  () => session.user?.id,
  () => {
    accountVersion++
    saveVersion++
    saving.value = false
    hasUnsavedChoice = false
    items.value = []
    localMembership.value = null
    selectedCode.value = null
    void load()
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  accountVersion++
  saveVersion++
})

async function applyChoice(code: string | null) {
  const userId = session.user?.id
  if (!userId || saving.value) return
  if (code !== null && !isVip.value) return
  const currentSave = ++saveVersion
  const account = accountVersion
  const isCurrent = () =>
    currentSave === saveVersion && account === accountVersion && session.user?.id === userId
  saving.value = true
  actionError.value = ''
  notice.value = ''
  try {
    const saved = await api.setMyDecoration({ decorationCode: code })
    if (!isCurrent()) return
    hasUnsavedChoice = false
    syncSelection(saved.decorationCode)
    localMembership.value = saved
    session.applyMembership(userId, saved)
    emit('updated', saved)
    if (saved.decorationCode) {
      const theme = resolveDecorationTheme(saved.decorationCode, items.value)
      notice.value = theme ? `已保存主页装扮「${theme.name}」。` : '主页装扮已保存。'
    } else {
      notice.value = code === null ? '已清除主页装扮，恢复默认主页样式。' : '装扮状态已更新。'
    }
  } catch (cause) {
    if (!isCurrent()) return
    if (cause instanceof ApiError && cause.status === 401) {
      session.user = null
      session.profile = null
      await router.replace('/login')
      return
    }
    if (cause instanceof ApiError && cause.code === 'ACCOUNT_RESTRICTED') {
      session.user = null
      session.profile = null
      actionError.value = cause.message
      return
    }
    if (cause instanceof ApiError && cause.code === 'VIP_REQUIRED') {
      actionError.value = cause.message
      try {
        const latest = await api.getMyMembership()
        if (isCurrent()) {
          localMembership.value = latest
          session.applyMembership(userId, latest)
          emit('updated', latest)
        }
      } catch {
        // Keep the server rejection message visible if refresh also fails.
      }
      return
    }
    if (cause instanceof ApiError && cause.code === 'NOT_FOUND') {
      actionError.value = cause.message
      void load({ preserveActionError: true })
      return
    }
    actionError.value =
      cause instanceof ApiError ? cause.message : '装扮保存结果暂未确认，请刷新后核对。'
  } finally {
    if (currentSave === saveVersion) saving.value = false
  }
}

function choose(code: string) {
  hasUnsavedChoice = code !== activeDecorationCode.value
  selectedCode.value = code
  actionError.value = ''
  notice.value = ''
}
</script>

<template>
  <section class="sheet decorations" aria-labelledby="decorations-heading">
    <header class="decorations-head">
      <div>
        <h2 id="decorations-heading">主页装扮与金色昵称</h2>
        <p class="hint">
          {{
            isVip
              ? activeTheme
                ? `当前生效装扮：${activeTheme.name} · 有效期内全站昵称统一显示为 VIP 金色。`
                : '当前使用默认主页样式 · 有效期内全站昵称统一显示为 VIP 金色。'
              : '普通账号可浏览平台内置装扮；开通或续费有效 VIP 后即可保存并在个人主页展示。'
          }}
        </p>
      </div>
      <RouterLink
        v-if="session.user"
        class="profile-link"
        :to="{ name: 'user-profile', params: { userId: session.user.id } }"
      >
        查看我的主页
      </RouterLink>
    </header>

    <p v-if="actionError" class="feedback error" role="alert">{{ actionError }}</p>
    <p v-if="loading" role="status" class="state-line">正在加载主页装扮目录…</p>
    <div v-else-if="loadError" class="state-line">
      <p role="alert">{{ loadError }}</p>
      <button type="button" class="secondary" @click="load()">重试加载</button>
    </div>
    <p v-else-if="!items.length" role="status" class="state-line">暂无可用的平台主页装扮。</p>

    <template v-else>
      <div
        v-if="session.user"
        class="preview-card"
        :data-preview-decoration="previewTheme?.code ?? ''"
        :style="
          previewTheme
            ? {
                background: previewTheme.surface,
                borderColor: previewTheme.border,
              }
            : undefined
        "
      >
        <div v-if="previewTheme" class="preview-banner">
          <img :src="previewTheme.previewPath" :alt="previewTheme.name + '装扮预览'" />
          <span class="preview-pill" :style="{ color: previewTheme.bannerText }">
            预览效果 · {{ previewTheme.name }}
          </span>
        </div>
        <div class="preview-body">
          <UserAvatar :src="session.avatarUrl" :alt="session.user.displayName + '头像'" />
          <div class="preview-identity">
            <VipNickname
              tag="strong"
              :name="session.user.displayName"
              :membership="effectiveMembership"
            />
            <span class="muted small">
              {{
                isVip
                  ? 'VIP 金色昵称生效中 · 帖子、评论与个人主页样式统一'
                  : '普通昵称预览 · 开通有效 VIP 后启用金色昵称与专属装扮'
              }}
            </span>
          </div>
        </div>
      </div>

      <p v-if="notice" class="feedback success" role="status">{{ notice }}</p>

      <div class="catalog-grid" role="radiogroup" aria-label="选择平台主页装扮">
        <label
          v-for="item in items"
          :key="item.code"
          class="decor-card"
          :class="{
            selected: selectedCode === item.code,
            applied: activeDecorationCode === item.code,
          }"
        >
          <input
            type="radio"
            name="profile-decoration"
            :value="item.code"
            :checked="selectedCode === item.code"
            :disabled="saving"
            @change="choose(item.code)"
          />
          <div class="decor-thumb">
            <img
              v-if="safePreviewPath(item.previewPath)"
              :src="safePreviewPath(item.previewPath)!"
              :alt="item.name + '预览'"
            />
          </div>
          <div class="decor-meta">
            <strong>{{ item.name }}</strong>
            <span v-if="activeDecorationCode === item.code" class="badge active">当前使用</span>
            <span v-else-if="item.vipOnly" class="badge vip">VIP 专属</span>
          </div>
        </label>
      </div>

      <div class="decor-actions">
        <button
          type="button"
          class="primary"
          :disabled="!canSave"
          @click="applyChoice(selectedCode)"
        >
          {{
            saving
              ? '正在保存…'
              : !isVip
                ? '有效 VIP 可保存装扮'
                : selectedCode === activeDecorationCode
                  ? '已应用当前装扮'
                  : '保存装扮'
          }}
        </button>
        <button v-if="canClear" type="button" class="secondary" @click="applyChoice(null)">
          {{ isVip ? '恢复默认主页' : '清除已保存装扮' }}
        </button>
      </div>
    </template>
  </section>
</template>

<style scoped>
.decorations {
  margin-top: 1.5rem;
  padding: 2rem;
}
.decorations-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.4rem;
}
.decorations-head h2 {
  font-size: 1.15rem;
  margin: 0 0 0.35rem;
}
.hint {
  margin: 0;
  color: #526d7e;
  font-size: 0.88rem;
  line-height: 1.6;
}
.profile-link {
  display: inline-flex;
  align-items: center;
  min-height: 40px;
  padding: 0.5rem 0.95rem;
  border-radius: 9px;
  border: 1px solid #b9ccd7;
  color: var(--el-color-primary);
  font-size: 0.88rem;
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
}
.profile-link:hover {
  background: #edf6fa;
  border-color: var(--el-color-primary);
}
.state-line {
  color: #526d7e;
  margin: 0.5rem 0 0;
}
.preview-card {
  border: 1px solid #dce5eb;
  border-radius: 14px;
  overflow: hidden;
  background: #fbfcfd;
  margin-bottom: 1.25rem;
}
.preview-banner {
  position: relative;
  height: 112px;
  overflow: hidden;
}
.preview-banner img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.preview-pill {
  position: absolute;
  left: 1rem;
  top: 0.85rem;
  padding: 0.25rem 0.65rem;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.82);
  font-size: 0.76rem;
  font-weight: 600;
}
.preview-body {
  display: flex;
  align-items: center;
  gap: 0.9rem;
  padding: 1rem 1.25rem;
}
.preview-identity {
  display: grid;
  gap: 0.2rem;
  min-width: 0;
}
.preview-identity strong {
  font-size: 1.05rem;
  overflow-wrap: anywhere;
}
.catalog-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(210px, 100%), 1fr));
  gap: 0.9rem;
}
.decor-card {
  position: relative;
  display: grid;
  gap: 0.6rem;
  padding: 0.7rem;
  border: 1px solid #c9d8e1;
  border-radius: 12px;
  cursor: pointer;
  background: white;
}
.decor-card:hover {
  border-color: var(--el-color-primary);
}
.decor-card.selected {
  border-color: var(--el-color-primary);
  background: #eff7fb;
}
.decor-card:has(:focus-visible),
button:focus-visible,
.profile-link:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 3px;
}
.decor-card input {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}
.decor-thumb {
  aspect-ratio: 16 / 5;
  border-radius: 8px;
  overflow: hidden;
  background: #edf3f6;
}
.decor-thumb img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.decor-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding-inline: 0.15rem;
}
.decor-meta strong {
  font-size: 0.94rem;
  overflow-wrap: anywhere;
}
.badge {
  flex-shrink: 0;
  font-size: 0.72rem;
  padding: 0.18rem 0.5rem;
  border-radius: 999px;
  font-weight: 600;
}
.badge.vip {
  color: #84590c;
  background: #fbf2db;
}
.badge.active {
  color: #165472;
  background: #dff0f7;
}
.feedback {
  margin: 0 0 1rem;
  font-size: 0.9rem;
}
.feedback.error {
  color: #983831;
}
.feedback.success {
  color: #237149;
}
.decor-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  margin-top: 1.25rem;
}
button {
  border: 0;
  cursor: pointer;
  font-weight: 600;
  border-radius: 9px;
  padding: 0.7rem 1.1rem;
  min-height: 44px;
}
.primary {
  color: white;
  background: var(--el-color-primary);
}
.primary:hover:enabled {
  background: #164867;
}
.primary:disabled {
  background: #d3e1e8;
  color: #425e70;
  cursor: not-allowed;
}
.secondary {
  background: transparent;
  color: var(--el-color-primary);
  border: 1px solid #c5d6e0;
}
.secondary:hover:enabled {
  background: #e8f1f6;
}
@media (max-width: 760px) {
  .decorations {
    padding: 1.25rem;
  }
  .preview-banner {
    height: 88px;
  }
}
</style>
