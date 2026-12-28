<script setup lang="ts">
import PublicFooter from './PublicFooter.vue'
import { publicSite } from './site'
</script>

<template>
  <div class="public-layout">
    <a class="skip-link" href="#public-content">跳转到主要内容</a>
    <header class="public-header">
      <RouterLink class="brand" to="/about" :aria-label="publicSite.name + '项目介绍'">
        <span class="brand-mark" aria-hidden="true">同</span>
        <span>{{ publicSite.name }}</span>
      </RouterLink>
      <nav aria-label="公开页面导航">
        <RouterLink to="/about">项目介绍</RouterLink>
        <RouterLink to="/login" class="entry-link"
          >进入论坛 <span aria-hidden="true">↗</span></RouterLink
        >
      </nav>
    </header>
    <main id="public-content" tabindex="-1"><RouterView /></main>
    <PublicFooter />
  </div>
</template>

<style scoped>
.public-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}
.public-header {
  width: 100%;
  max-width: 1200px;
  margin: auto;
  padding: 1.5rem 2rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 1.5rem;
}
nav {
  display: flex;
  align-items: center;
  gap: 1.6rem;
  font-size: 0.88rem;
}
nav a {
  text-decoration: none;
  padding: 0.75rem 0;
}
nav a.router-link-active {
  text-decoration: underline;
  text-underline-offset: 6px;
}
.entry-link {
  display: flex;
  gap: 1rem;
  font-weight: 650;
}
main {
  flex: 1;
  min-width: 0;
}
@media (max-width: 600px) {
  .public-header {
    padding: 1.25rem;
    flex-wrap: wrap;
    gap: 0.75rem;
  }
  nav {
    gap: 1.5rem;
  }
  .brand {
    font-size: 1rem;
  }
}
</style>
