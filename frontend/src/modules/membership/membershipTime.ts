import { onBeforeUnmount, onMounted, ref, watchEffect } from 'vue'
import type { MembershipView } from '../../api/client'
import { serverNow as membershipNow } from '../../api/client'

export { membershipNow }

// Browsers limit a single timeout to a signed 32-bit number of milliseconds.
export function nextCheck(ms: number) {
  return Math.min(ms, 2_147_483_647)
}

function isLive(item: MembershipView | undefined, current: number) {
  return !!item && item.active && !!item.expiresAt && Date.parse(item.expiresAt) > current
}

// This clock can only remove stale styling. The server decides who has privileges.
export function useMembershipClock(read: () => (MembershipView | undefined)[]) {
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
      if (!item?.active || !item.expiresAt) continue
      const deadline = Date.parse(item.expiresAt)
      if (deadline > current) nearest = Math.min(nearest, deadline)
    }
    if (Number.isFinite(nearest)) {
      const timer = setTimeout(update, nextCheck(nearest - current))
      cleanup(() => clearTimeout(timer))
    }
  })
  return {
    isActive: (item?: MembershipView) => isLive(item, Math.max(now.value, membershipNow())),
    showGold: (item?: MembershipView) =>
      !!item?.goldName && isLive(item, Math.max(now.value, membershipNow())),
    decorationCode: (item?: MembershipView) =>
      isLive(item, Math.max(now.value, membershipNow())) ? (item?.decorationCode ?? null) : null,
  }
}

export function useGoldName(read: () => (MembershipView | undefined)[]) {
  return useMembershipClock(read).showGold
}
