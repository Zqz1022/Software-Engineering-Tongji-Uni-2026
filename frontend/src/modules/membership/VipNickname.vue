<script setup lang="ts">
import { computed } from 'vue'
import type { MembershipView } from '../../api/client'
import { useGoldName } from './membershipTime'

const props = withDefaults(
  defineProps<{
    name: string
    membership?: MembershipView | null
    tag?: 'span' | 'h1' | 'h2' | 'strong'
  }>(),
  { tag: 'span', membership: undefined },
)

const showGold = useGoldName(() => [props.membership ?? undefined])
const active = computed(() => !!props.membership && showGold(props.membership))
</script>

<template>
  <component
    :is="tag"
    class="vip-nickname"
    :class="{ gold: active, 'gold-name': active }"
    :data-vip-gold="active ? 'true' : 'false'"
    >{{ name }}</component
  >
</template>

<style scoped>
.vip-nickname.gold {
  color: #91620d;
}
</style>
