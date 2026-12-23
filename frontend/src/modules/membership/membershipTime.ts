import { onBeforeUnmount, onMounted, ref, watchEffect } from 'vue'
import type { MembershipView } from '../../api/client'
import { serverNow as membershipNow } from '../../api/client'

export { membershipNow }

// Browsers limit a single timeout to a signed 32-bit number of milliseconds.
export function nextCheck(ms: number) {
  return Math.min(ms, 2_147_483_647)
}

// This clock can only remove stale styling. The server decides who has privileges.
export function useGoldName(read: () => (MembershipView | undefined)[]) {
  const now = ref(membershipNow())
  const update = () => {
    now.value = membershipNow()
  }
  onMounted(() => window.addEventListener('focus', update))
  onBeforeUnmount(() => window.removeEventListener('focus', update))
  watchEffect((cleanup) => {
    const current = Math.max(now.value, membershipNow())
    let nearest = Infinity
    for (const item of read()) {
      if (!item?.active || !item.goldName || !item.expiresAt) continue
      const deadline = Date.parse(item.expiresAt)
      if (deadline > current) nearest = Math.min(nearest, deadline)
    }
    if (Number.isFinite(nearest)) {
      const timer = setTimeout(update, nextCheck(nearest - current))
      cleanup(() => clearTimeout(timer))
    }
  })
  return (item: MembershipView) =>
    item.active &&
    item.goldName &&
    !!item.expiresAt &&
    Date.parse(item.expiresAt) > Math.max(now.value, membershipNow())
}
