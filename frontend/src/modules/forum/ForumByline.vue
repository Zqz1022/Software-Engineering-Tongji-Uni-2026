<script setup lang="ts">
import type { PublicUser } from '../../api/client'
import UserAvatar from '../../components/UserAvatar.vue'
import { useGoldName } from '../membership/membershipTime'

const props = defineProps<{ author: PublicUser; createdAt: string }>()
const showGold = useGoldName(() => [props.author.membership])
const date = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
</script>

<template>
  <div class="byline">
    <RouterLink class="author" :to="{ name: 'user-profile', params: { userId: author.id } }">
      <UserAvatar :src="author.avatarUrl" :alt="author.displayName + '的头像'" />
      <span :class="{ gold: showGold(author.membership) }">{{ author.displayName }}</span>
    </RouterLink>
    <time :datetime="createdAt">{{ date.format(new Date(createdAt)) }}</time>
  </div>
</template>

<style scoped>
.byline,
.author {
  display: flex;
  align-items: center;
  min-width: 0;
}
.byline {
  flex-wrap: wrap;
  gap: 0.35rem 1rem;
  color: #607583;
  font-size: 0.82rem;
}
.author {
  gap: 0.6rem;
  font-weight: 600;
  color: #365568;
  font-size: 0.9rem;
  text-decoration: none;
}
.author:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
}
.avatar {
  height: 30px;
  width: 30px;
  flex-shrink: 0;
}
.author span:last-child {
  max-width: 12rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.gold {
  color: #91620d;
}
@media (max-width: 650px) {
  .byline {
    flex-direction: column;
    align-items: flex-start;
    font-size: 0.76rem;
  }
  .author {
    max-width: 100%;
  }
}
</style>
