<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <section class="page-heading">
    <h1>{{ route.name === 'post-new' ? '发布帖子' : '帖子详情' }}</h1>
    <p>此功能正在开发中。</p>
    <RouterLink
      :to="{ name: 'home', query: { boardId: route.query.boardId, page: route.query.page } }"
    >
      返回广场
    </RouterLink>
  </section>
</template>

<style scoped>
a {
  display: inline-block;
  margin-top: 1.5rem;
  color: var(--el-color-primary);
}
</style>
