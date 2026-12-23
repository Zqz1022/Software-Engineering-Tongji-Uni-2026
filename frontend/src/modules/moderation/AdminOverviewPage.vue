<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'

const available = [
  {
    title: '用户与角色',
    path: '/admin/users',
    description: '管理账号限制、版主范围和管理员授权。',
  },
  {
    title: '私信举报',
    path: '/admin/message-reports',
    description: '分派举报并核查获授权的消息证据。',
  },
  { title: '板块管理', path: '/admin/boards', description: '创建板块，维护排序与启用状态。' },
  { title: '平台操作审计', path: '/admin/audit', description: '查询管理操作、处理人和执行时间。' },
]
const upcoming = [
  { title: 'VIP 套餐', description: '维护会员套餐与上架状态。' },
  { title: '充值订单', description: '查询订单与支付结果。' },
]
</script>

<template>
  <section class="admin-overview">
    <header class="page-heading">
      <h1>管理概览</h1>
      <p>集中处理社区举报与平台运营事务。</p>
    </header>
    <RouterLink class="available-tool" to="/moderation">
      <AppIcon name="shield" />
      <div>
        <h2>公开举报</h2>
        <p>核查全站被举报的帖子和评论，查看举报原因并提交处理结果。</p>
      </div>
      <span>进入处理 →</span>
    </RouterLink>
    <RouterLink class="available-tool history-tool" to="/moderation/actions">
      <AppIcon name="book" />
      <div>
        <h2>处理记录</h2>
        <p>查看直接管理和举报处置的记录，复核并恢复被隐藏的内容。</p>
      </div>
      <span>查看记录 →</span>
    </RouterLink>
    <RouterLink
      v-for="item in available"
      :key="item.path"
      class="available-tool history-tool"
      :to="item.path"
    >
      <AppIcon name="shield" />
      <div>
        <h2>{{ item.title }}</h2>
        <p>{{ item.description }}</p>
      </div>
      <span>进入管理 →</span>
    </RouterLink>
    <h2 class="upcoming-heading">更多管理功能</h2>
    <ul class="upcoming-tools">
      <li v-for="item in upcoming" :key="item.title">
        <div>
          <h3>{{ item.title }}</h3>
          <span>开发中</span>
        </div>
        <p>{{ item.description }}</p>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.history-tool {
  margin-top: 1rem;
}
.available-tool {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 1rem;
  padding: 1.5rem;
  border: 1px solid #cbdfe8;
  border-radius: 12px;
  text-decoration: none;
  background: white;
}
.available-tool:hover {
  border-color: #1d5a7a;
  background: #fafdff;
}
.available-tool:focus-visible {
  outline: 2px solid #1d5a7a;
  outline-offset: 3px;
}
.available-tool > div {
  flex: 1;
  min-width: min(240px, 100%);
}
.available-tool h2 {
  margin-bottom: 0.5rem;
}
.available-tool p {
  margin: 0;
  font-size: 0.9rem;
  color: #607583;
}
.available-tool > span {
  font-size: 0.9rem;
  color: #1d5a7a;
}
.upcoming-heading {
  margin-top: 2.5rem;
}
.upcoming-tools {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(230px, 100%), 1fr));
  gap: 1rem;
  padding: 0;
  list-style: none;
}
.upcoming-tools li {
  padding: 1.25rem;
  border: 1px solid #e0e8ec;
  border-radius: 12px;
  background: white;
}
.upcoming-tools li > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}
.upcoming-tools h3 {
  margin: 0;
  font-size: 1rem;
}
.upcoming-tools span {
  white-space: nowrap;
  font-size: 0.72rem;
  padding: 0.25rem 0.5rem;
  background: #f1f5f7;
  color: #607583;
  border-radius: 5px;
}
.upcoming-tools p {
  margin: 0.8rem 0 0;
  font-size: 0.85rem;
  color: #607583;
}
</style>
