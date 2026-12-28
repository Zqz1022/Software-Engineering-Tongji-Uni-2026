<script setup lang="ts">
import { publicSite } from './site'
</script>

<template>
  <footer class="public-footer">
    <div>
      <strong>{{ publicSite.name }}</strong>
      <p>{{ publicSite.maintainer }} · 学生课程项目，非学校官方服务</p>
      <a
        v-if="publicSite.icpRecord"
        href="https://beian.miit.gov.cn/"
        target="_blank"
        rel="noopener noreferrer"
        >{{ publicSite.icpRecord }}</a
      >
    </div>
    <nav aria-label="网站信息">
      <RouterLink to="/about">了解项目</RouterLink>
      <RouterLink to="/terms">用户协议</RouterLink>
      <RouterLink to="/privacy">隐私说明</RouterLink>
      <a :href="publicSite.contactUrl" target="_blank" rel="noopener noreferrer">联系项目组</a>
    </nav>
  </footer>
</template>

<style scoped>
.public-footer {
  width: 100%;
  max-width: 1200px;
  margin: auto;
  padding: 2rem;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 1rem 2rem;
  color: #607583;
  border-top: 1px solid #dfe7ec;
  font-size: 0.8rem;
}
strong {
  color: #365568;
}
p {
  margin: 0.5rem 0 0;
}
nav {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem 1.2rem;
}
a {
  padding-block: 0.5rem;
  text-underline-offset: 4px;
}
@media (max-width: 760px) {
  .public-footer {
    padding: 1.5rem 1.25rem;
  }
}
</style>
