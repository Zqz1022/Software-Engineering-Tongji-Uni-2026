import { ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError } from '../../api/client'
import { useSessionStore } from '../auth/session'

export function useAdminData<T>(fetchData: () => Promise<T>) {
  const route = useRoute(),
    router = useRouter(),
    session = useSessionStore()
  const data = shallowRef<T>(),
    error = ref(''),
    loading = ref(false),
    saving = ref(false),
    retry = ref(0)
  let version = 0
  function failed(cause: unknown) {
    error.value = cause instanceof Error ? cause.message : '操作失败，请重试。'
    if (cause instanceof ApiError && [401, 403, 404].includes(cause.status)) {
      data.value = undefined
      if (cause.status === 401 || cause.code === 'ACCOUNT_RESTRICTED') {
        session.user = null
        session.permissions = null
        session.profile = null
        void router.replace('/login')
      } else if (cause.status === 403) {
        session.permissions = null
        void router.replace('/forbidden')
      }
    }
  }
  watch(
    [() => route.fullPath, () => session.user?.id, retry],
    async (_, __, cleanup) => {
      const current = ++version
      let stale = false
      cleanup(() => {
        stale = true
        version++
      })
      data.value = undefined
      error.value = ''
      loading.value = true
      try {
        const result = await fetchData()
        if (!stale) data.value = result
      } catch (cause) {
        if (!stale) failed(cause)
      } finally {
        if (current === version) loading.value = false
      }
    },
    { immediate: true },
  )
  async function run(
    task: () => Promise<unknown>,
    message: string,
    options: { refresh?: boolean } = {},
  ) {
    if (saving.value) return false
    const current = version
    saving.value = true
    error.value = ''
    try {
      await task()
      if (current !== version) return false
      ElMessage.success({ message, duration: 3000 })
      if (options.refresh !== false) retry.value++
      return true
    } catch (cause) {
      if (current === version) {
        failed(cause)
        if (cause instanceof ApiError && cause.status === 409) {
          data.value = undefined
          ElMessage.warning({ message: cause.message, duration: 4000 })
          retry.value++
        }
      }
      return false
    } finally {
      saving.value = false
    }
  }
  return { data, error, loading, saving, retry, run }
}
