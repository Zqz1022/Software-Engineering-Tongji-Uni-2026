<script setup lang="ts">
import AppIcon from '../../components/AppIcon.vue'
import { publicSite } from './site'
</script>

<template>
  <div class="about-page">
    <section class="hero" aria-labelledby="about-title">
      <div class="hero-copy">
        <p class="eyebrow">TONGJI CAMPUS FORUM · 项目介绍</p>
        <h1 id="about-title">相聚校园，<br />让交流发生。</h1>
        <p class="lead">
          一个面向校园交流的论坛。寻找课程伙伴，分享学习心得，把话题延续到下一次对话。
        </p>
        <div class="hero-actions">
          <RouterLink class="primary-link" to="/login"
            >进入论坛 <span aria-hidden="true">→</span></RouterLink
          >
          <a href="#features">看看有哪些功能 <span aria-hidden="true">↓</span></a>
        </div>
        <p class="availability">
          账号使用邮箱注册与登录；注册开放状态以登录页为准，在线充值暂未开放。
        </p>
      </div>
      <figure class="hero-preview">
        <a href="/previews/forum.jpg" target="_blank" rel="noopener" aria-label="查看广场界面大图">
          <img
            src="/previews/forum.jpg"
            width="1440"
            height="1000"
            alt="广场界面：课程组队板块、校区筛选及帖子列表"
            fetchpriority="high"
          />
        </a>
        <figcaption>
          <span class="preview-dot" aria-hidden="true"></span> 广场 · 在共同的话题里找到伙伴
        </figcaption>
      </figure>
    </section>

    <section id="features" class="features" aria-labelledby="features-title">
      <p class="eyebrow">围绕校园里的日常</p>
      <h2 id="features-title">从一个话题开始。</h2>
      <p class="section-intro">论坛、私信和个人空间，连接学习与生活中的每一次交流。</p>
      <div class="feature-notes">
        <article>
          <AppIcon name="plaza" />
          <h3>广场，发现共同兴趣</h3>
          <p>
            在课程组队、学习交流、校园生活和活动信息板块发帖、评论，通过关键词与校区寻找相关话题。
          </p>
        </article>
        <article>
          <AppIcon name="chat" />
          <h3>私信，让对话继续</h3>
          <p>从作者主页发起一对一交流，查看历史消息和未读提醒；遇到打扰时，可以拉黑或举报。</p>
        </article>
        <article>
          <AppIcon name="vip" />
          <h3>个人空间，表达自己</h3>
          <p>设置昵称、头像和校区。VIP 提供金色昵称与主页装扮，普通交流能力不依赖会员身份。</p>
        </article>
      </div>
    </section>

    <section class="walkthrough" aria-labelledby="chat-preview-title">
      <figure>
        <a href="/previews/chat.jpg" target="_blank" rel="noopener" aria-label="查看私信界面大图">
          <img
            src="/previews/chat.jpg"
            width="1440"
            height="1000"
            alt="私信界面：会话列表、双方消息与发送区域，内容为虚构示例"
            loading="lazy"
          />
        </a>
        <figcaption>私信界面 · 示例同学之间的课程讨论</figcaption>
      </figure>
      <div>
        <p class="eyebrow">01 / 聊天</p>
        <h2 id="chat-preview-title">找到伙伴之后，<br />继续聊下去。</h2>
        <p>
          把组队想法、学习疑问和活动安排带进一对一对话。离开后再回来，也能接着查看已保存的消息。
        </p>
        <p class="detail-note">私信不公开展示。治理人员仅能按权限核查举报选中的消息证据。</p>
      </div>
    </section>

    <section class="walkthrough walkthrough-reverse" aria-labelledby="vip-preview-title">
      <figure>
        <a href="/previews/vip.jpg" target="_blank" rel="noopener" aria-label="查看 VIP 界面大图">
          <img
            src="/previews/vip.jpg"
            width="1440"
            height="1585"
            alt="VIP 界面：套餐选择、支付方式及主页装扮预览，价格仅为示例"
            loading="lazy"
          />
        </a>
        <figcaption>VIP 界面 · 展示权益与套餐示例，不构成售卖报价</figcaption>
      </figure>
      <div>
        <p class="eyebrow">02 / VIP</p>
        <h2 id="vip-preview-title">让个人空间，<br />多一点你的风格。</h2>
        <p>
          金色昵称、主页装扮与清晰的会员有效期。VIP 到期后，发帖、评论和私信等普通交流能力不受影响。
        </p>
        <p class="detail-note">
          VIP 不授予版主或管理员权限。在线充值尚未开放，未来以实际开放渠道及订单信息为准。
        </p>
      </div>
    </section>

    <section class="community-note" aria-labelledby="community-title">
      <AppIcon name="shield" />
      <div>
        <h2 id="community-title">友好的交流，也需要共同维护。</h2>
        <p>
          帖子、评论和私信支持举报。版主维护所辖板块，管理员负责平台治理；治理操作留有记录，相关处置会通知被处理内容的作者。
        </p>
        <RouterLink to="/terms">阅读社区使用约定 →</RouterLink>
      </div>
    </section>

    <section class="project-note" aria-labelledby="project-title">
      <div>
        <p class="eyebrow">关于这个项目</p>
        <h2 id="project-title">由课程设计出发。</h2>
        <p>
          本项目由{{
            publicSite.maintainer
          }}开发和维护，是学生课程作品，不代表学校官方服务，也不提供学校身份认证。
        </p>
        <p>
          页面截图来自实际应用，使用隔离环境中的虚构示例账号和内容，不包含真实用户的私信或交易。点击图片可查看大图。
        </p>
      </div>
      <div class="contact">
        <h3>建议与反馈</h3>
        <p>欢迎通过项目 GitHub Issues 联系我们，交流使用问题和改进建议。</p>
        <a :href="publicSite.contactUrl" target="_blank" rel="noopener noreferrer"
          >前往 GitHub Issues ↗</a
        >
        <p class="detail-note">
          Issues 是公开页面，请勿提交密码、支付凭据或私人消息。隐私事项请先仅描述请求类型。
        </p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.about-page {
  max-width: 1200px;
  margin: auto;
  padding: 2.5rem 2rem 4rem;
}
.hero {
  display: grid;
  grid-template-columns: 0.85fr 1.15fr;
  gap: 3rem;
  align-items: center;
  padding: 2rem 0 4rem;
}
.hero h1 {
  font-size: clamp(2.5rem, 4vw, 3.6rem);
  margin-bottom: 1.5rem;
}
.lead {
  color: #496575;
  max-width: 28rem;
  font-size: 1.05rem;
}
.hero-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 1.25rem;
  margin: 2rem 0 1rem;
  font-size: 0.88rem;
}
.hero-actions a {
  text-decoration: none;
}
.primary-link {
  display: inline-flex;
  gap: 1.7rem;
  padding: 0.9rem 1.3rem;
  border-radius: 9px;
  color: white;
  background: #1d5a7a;
  font-weight: 650;
}
.availability {
  font-size: 0.78rem;
  color: #607583;
  margin: 0;
}
figure {
  min-width: 0;
  margin: 0;
}
figure a {
  display: block;
  border: 1px solid #d4e0e6;
  border-radius: 12px;
  overflow: hidden;
  background: white;
  box-shadow: 0 16px 44px #17354a0c;
}
figure img {
  display: block;
  width: 100%;
  height: auto;
}
figcaption {
  font-size: 0.76rem;
  color: #607583;
  padding: 0.9rem 0;
  line-height: 1.6;
}
.preview-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #528574;
  margin-right: 0.4rem;
}
.features {
  scroll-margin-top: 2rem;
  border-top: 1px solid #d9e3e8;
  padding: 3.5rem 0;
}
h2 {
  font-size: clamp(1.5rem, 2.4vw, 2rem);
  line-height: 1.5;
  margin-bottom: 0.7rem;
  letter-spacing: -0.03em;
}
.section-intro {
  color: #607583;
}
.feature-notes {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 3rem;
  margin-top: 2rem;
}
.feature-notes .app-icon {
  width: 1.6rem;
  height: 1.6rem;
  color: #47758a;
}
h3 {
  font-size: 1.05rem;
}
.feature-notes p {
  font-size: 0.9rem;
  color: #496575;
}
.walkthrough {
  display: grid;
  grid-template-columns: 1.3fr 0.8fr;
  gap: 3.5rem;
  align-items: center;
  padding: 2.5rem 0;
}
.walkthrough-reverse {
  grid-template-columns: 0.8fr 1.3fr;
}
.walkthrough-reverse figure {
  order: 2;
}
.walkthrough p {
  color: #496575;
}
.walkthrough .eyebrow {
  color: #427086;
}
.detail-note {
  font-size: 0.8rem;
  color: #607583;
}
.community-note {
  display: flex;
  align-items: flex-start;
  gap: 1.4rem;
  background: #eaf2f5;
  border-radius: 16px;
  padding: 2rem;
  margin: 2.5rem 0;
}
.community-note > .app-icon {
  margin-top: 0.5rem;
  width: 2rem;
  height: 2rem;
}
.community-note h2 {
  font-size: 1.25rem;
}
.community-note p {
  color: #496575;
  font-size: 0.92rem;
}
.community-note a,
.contact a {
  text-underline-offset: 5px;
  font-size: 0.9rem;
  font-weight: 600;
}
.project-note {
  display: grid;
  grid-template-columns: 1.2fr 0.8fr;
  gap: 4rem;
  padding-top: 2rem;
}
.project-note p {
  color: #496575;
  font-size: 0.9rem;
}
.project-note .detail-note {
  font-size: 0.8rem;
  margin-top: 1.2rem;
}
.contact {
  border-left: 1px solid #d9e3e8;
  padding-left: 2rem;
}
a:focus-visible {
  outline: 2px solid #1d5a7a;
  outline-offset: 5px;
}
@media (max-width: 900px) {
  .hero {
    grid-template-columns: 1fr;
    gap: 2rem;
    padding-top: 0;
  }
  .hero-copy {
    max-width: 38rem;
  }
  .feature-notes {
    gap: 1.5rem;
  }
  .walkthrough,
  .walkthrough-reverse {
    grid-template-columns: 1fr;
    gap: 1.2rem;
  }
  .walkthrough > div {
    order: -1;
  }
  .walkthrough-reverse figure {
    order: 0;
  }
}
@media (max-width: 600px) {
  .about-page {
    padding: 1.5rem 1.25rem 2.5rem;
  }
  .hero {
    padding-bottom: 2rem;
  }
  .hero h1 {
    font-size: 2.5rem;
  }
  .feature-notes,
  .project-note {
    grid-template-columns: 1fr;
    gap: 1.5rem;
  }
  .features {
    padding-block: 2rem;
  }
  .walkthrough {
    padding-block: 1.5rem;
  }
  .community-note {
    padding: 1.5rem;
    gap: 0.8rem;
  }
  .contact {
    padding: 1.5rem 0 0;
    border-left: 0;
    border-top: 1px solid #d9e3e8;
  }
}
</style>
