<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'

const available = [
  {
    title: '用户与角色',
    path: '/admin/users',
    description: '管理账号限制、管理授权和 VIP 到期时间。',
  },
  {
    title: '私信举报',
    path: '/admin/message-reports',
    description: '核查被举报的消息证据，直接提交处理结果。',
  },
  {
    title: '板块管理',
    path: '/admin/boards',
    description: '创建板块，维护排序与状态，删除已停用板块。',
  },
  {
    title: 'VIP 套餐',
    path: '/admin/membership/plans',
    description: '维护套餐价格、时长和上下架状态。',
  },
  {
    title: '充值订单',
    path: '/admin/membership/orders',
    description: '查询购买记录、支付结果及权益发放状态。',
  },
  { title: '平台操作审计', path: '/admin/audit', description: '查询管理操作、处理人和执行时间。' },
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
</style>
