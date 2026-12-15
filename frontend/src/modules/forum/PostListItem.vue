<script setup lang="ts">
import type { PostPage } from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import UserAvatar from '../../components/UserAvatar.vue'

defineProps<{ post: PostPage['items'][number]; campus?: string }>()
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
  <article>
    <RouterLink class="author" :to="{ name: 'user-profile', params: { userId: post.author.id } }">
      <UserAvatar :src="post.author.avatarUrl" :alt="post.author.displayName + '的头像'" />
      <span :class="{ gold: post.author.membership.goldName }">{{ post.author.displayName }}</span>
    </RouterLink>
    <time :datetime="post.createdAt">{{ date.format(new Date(post.createdAt)) }}</time>
    <span class="campus"><AppIcon name="pin" />{{ campus }}</span>
    <h3>
      <RouterLink
        :to="{
          name: 'post-detail',
          params: { postId: post.id },
          query: { boardId: post.boardId, page: $route.query.page },
        }"
      >
        {{ post.title }}
      </RouterLink>
    </h3>
    <p>{{ post.excerpt }}</p>
    <span class="comments"
      ><AppIcon name="comment" />{{ post.commentCount }} 条评论
      <span v-if="!post.commentsEnabled"> · 已关闭评论</span>
    </span>
  </article>
</template>

<style scoped>
article {
  display: grid;
  grid-template-columns: auto 1fr auto;
  gap: 0.65rem 1rem;
  align-items: center;
  padding: 1.4rem 1.75rem;
  border-top: 1px solid #e7edf0;
  color: #607583;
  font-size: 0.82rem;
  overflow-wrap: anywhere;
}
a {
  text-decoration: none;
}
a:hover {
  text-decoration: underline;
  text-underline-offset: 3px;
  color: var(--el-color-primary);
}
.author,
.campus,
.comments {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}
.author {
  gap: 0.6rem;
  font-weight: 600;
  color: #365568;
  font-size: 0.9rem;
}
.avatar {
  height: 30px;
  width: 30px;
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
.campus {
  color: #277161;
  background: #eef8f4;
  border-radius: 6px;
  padding: 0.25rem 0.5rem;
}
.app-icon {
  width: 1rem;
  height: 1rem;
}
h3,
p,
.comments {
  grid-column: 1 / -1;
  margin: 0;
}
h3 {
  font-size: 1.14rem;
  line-height: 1.5;
  color: #17354a;
}
p {
  color: #4a6372;
  font-size: 0.93rem;
  line-height: 1.7;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
@media (max-width: 650px) {
  article {
    padding: 1.1rem;
    grid-template-columns: minmax(0, 1fr) auto;
    gap: 0.6rem;
  }
  .author {
    min-width: 0;
    justify-self: start;
    max-width: 100%;
  }
  .campus {
    grid-area: 1 / 2;
  }
  time {
    grid-area: 4 / 1;
    font-size: 0.76rem;
  }
  .comments {
    grid-area: 4 / 2;
    justify-self: end;
  }
}
</style>
