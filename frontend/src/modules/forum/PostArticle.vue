<script setup lang="ts">
import type { Post, PostPage } from '../../api/client'
import AppIcon from '../../components/AppIcon.vue'
import ForumByline from './ForumByline.vue'
import { plazaQuery } from './postSearch'

defineProps<{ post: PostPage['items'][number] | Post; campus?: string; board?: string }>()
</script>

<template>
  <article :class="{ detail: 'body' in post }">
    <ForumByline :author="post.author" :created-at="post.createdAt" />
    <span class="campus"><AppIcon name="pin" />{{ campus }}</span>
    <template v-if="'body' in post">
      <h2>{{ post.title }}</h2>
      <p>{{ post.body }}</p>
      <footer>
        <RouterLink class="board" :to="{ name: 'home', query: { boardId: post.boardId } }">
          <AppIcon name="plaza" />{{ board }}
        </RouterLink>
        <slot />
      </footer>
    </template>
    <template v-else>
      <h3>
        <RouterLink
          :to="{
            name: 'post-detail',
            params: { postId: post.id },
            query: plazaQuery($route.query, post.boardId),
          }"
        >
          {{ post.title }}
        </RouterLink>
      </h3>
      <p>{{ post.excerpt }}</p>
      <span class="comments">
        <span v-if="board" class="board"><AppIcon name="plaza" />{{ board }}</span>
        <AppIcon name="comment" />{{ post.commentCount }} 条评论
        <span v-if="!post.commentsEnabled"> · 已关闭评论</span>
      </span>
    </template>
  </article>
</template>

<style scoped>
article {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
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
.campus,
.comments {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
}
.comments .board {
  margin-right: 0.65rem;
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
h2,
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
.detail {
  border: 0;
  padding: clamp(1.2rem, 4vw, 2.25rem);
}
.detail h2 {
  text-wrap: balance;
  color: #17354a;
  margin-top: 1rem;
  font-size: 1.45rem;
  line-height: 1.5;
}
.detail p {
  display: block;
  white-space: pre-wrap;
  font-size: 1rem;
  line-height: 1.85;
  color: #29495d;
  padding-bottom: 1.5rem;
  border-bottom: 1px solid #e7edf0;
}
footer {
  grid-column: 1 / -1;
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
  align-items: center;
}
.board {
  margin-right: auto;
  display: inline-flex;
  gap: 0.45rem;
  align-items: center;
  color: var(--el-color-primary);
}
@media (max-width: 650px) {
  article {
    padding: 1.1rem;
    gap: 0.6rem;
  }
}
</style>
