<script setup lang="ts">
import { ref } from 'vue'
import {
  ElDropdown,
  ElDropdownItem,
  ElDropdownMenu,
  ElMessage,
  type DropdownInstance,
} from 'element-plus'
import { useRouter } from 'vue-router'
import AppIcon from './AppIcon.vue'
import UserAvatar from './UserAvatar.vue'
import VipNickname from '../modules/membership/VipNickname.vue'
import { useSessionStore } from '../modules/auth/session'

withDefaults(defineProps<{ managementEntry?: boolean }>(), { managementEntry: true })
const router = useRouter()
const session = useSessionStore()
const loggingOut = ref(false)
const dropdown = ref<DropdownInstance>()
const trigger = ref<HTMLButtonElement>()
function closeMenu() {
  dropdown.value?.handleClose()
  trigger.value?.focus()
}
async function command(value: string) {
  if (value === 'profile' && session.user) {
    await router.push('/users/' + session.user.id)
    return
  }
  if (value === 'account' || value === 'reports' || value === 'moderation' || value === 'admin') {
    await router.push('/' + value)
    return
  }
  if (value !== 'logout' || loggingOut.value) return
  loggingOut.value = true
  try {
    await session.logout()
    await router.replace('/login')
  } catch {
    ElMessage.error({ message: '退出失败，请重试。', duration: 3000 })
  } finally {
    loggingOut.value = false
  }
}
</script>

<template>
  <el-dropdown
    ref="dropdown"
    class="account-dropdown"
    trigger="click"
    placement="bottom-end"
    @command="command"
  >
    <button
      ref="trigger"
      class="account-trigger"
      type="button"
      aria-label="账号菜单"
      :disabled="loggingOut"
      @keydown.esc.stop.prevent="closeMenu"
    >
      <UserAvatar :src="session.avatarUrl" alt="当前账号头像" />
      <VipNickname
        class="account-name"
        :name="session.user?.displayName ?? ''"
        :membership="session.profile?.membership"
      />
      <AppIcon name="chevron" />
    </button>
    <template #dropdown>
      <el-dropdown-menu class="account-menu" @keydown.esc.capture.stop.prevent="closeMenu">
        <el-dropdown-item v-if="session.user" command="profile"
          ><AppIcon name="account" />我的主页</el-dropdown-item
        >
        <el-dropdown-item command="account"><AppIcon name="write" />编辑账号</el-dropdown-item>
        <el-dropdown-item command="reports"><AppIcon name="report" />我的举报</el-dropdown-item>
        <el-dropdown-item
          v-if="managementEntry && session.canModerate"
          :command="session.isAdministrator ? 'admin' : 'moderation'"
        >
          <AppIcon name="shield" />{{ session.isAdministrator ? '管理后台' : '版主工作台' }}
        </el-dropdown-item>
        <el-dropdown-item command="logout" divided :disabled="loggingOut"
          ><AppIcon name="logout" />退出登录</el-dropdown-item
        >
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>
