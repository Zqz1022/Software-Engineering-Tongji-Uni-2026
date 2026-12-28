<script setup lang="ts">
import { computed } from 'vue'
import { publicSite } from './site'

const props = defineProps<{ kind: 'terms' | 'privacy' }>()
const content = computed(() =>
  props.kind === 'terms'
    ? {
        title: '用户协议',
        intro: '欢迎了解同济校园论坛。请在使用服务前阅读以下约定，并同时了解我们的隐私说明。',
        sections: [
          {
            title: '1. 项目与服务范围',
            paragraphs: [
              '本站由 2026 软件工程课程设计项目组开发和维护，是学生课程项目，非学校官方服务，不提供学校身份认证。',
              '本站提供校园话题交流、个人资料、一对一私信、举报与社区治理，以及 VIP 展示权益。当前提供项目展示，账号登录和在线充值尚未开放；开放后以页面实际提供的入口为准。',
            ],
          },
          {
            title: '2. 账号与使用',
            paragraphs: [
              '登录功能开放后，使用已开放的 QQ 或微信渠道授权，首次有效登录建立普通账号。不同渠道的账号不会仅因昵称或头像相同而自动合并。本站不会要求提供 QQ 或微信密码。',
              '请妥善保护第三方账号及登录设备，不冒用他人身份，不出售或出借账号。在共享设备使用后请退出登录。昵称、头像和校区由使用者提供，不代表学校核验身份。',
            ],
          },
          {
            title: '3. 内容与交流规范',
            paragraphs: [
              '请确保有权发布你提交的文字和图片，尊重他人的知识产权与隐私。不得发布违法内容、诈骗信息、恶意链接或他人的私人信息，不骚扰、辱骂、威胁他人，不以刷屏等方式干扰交流。',
              '帖子与评论面向具有访问权限的登录用户。私信供会话参与者交流，请谨慎发送个人信息；对方可能保存或转发内容。发现不当内容时，可使用举报与拉黑功能。',
            ],
          },
          {
            title: '4. 治理与反馈',
            paragraphs: [
              '版主依授权管理所辖板块，管理员负责平台治理。项目组可根据内容和举报核查结果隐藏违规内容、关闭评论或限制账号，相关操作保留记录，并按功能流程反馈处理结果。',
              '如对处理有疑问，可通过联系项目组入口提出复核请求。GitHub Issues 为公开渠道，请先仅描述问题类型，不上传私信证据、支付凭据或其他敏感信息。',
            ],
          },
          {
            title: '5. VIP 与付费功能',
            paragraphs: [
              'VIP 权益为金色昵称、主页装扮等展示功能，不授予管理权限。普通用户的发帖、评论和私信不依赖 VIP；会员到期不影响这些普通交流能力。',
              '当前不接受在线充值，介绍页中的套餐和价格为界面示例，不构成销售报价。充值开放后，购买前应确认实际套餐、价格、有效期和相关交易说明；创建订单不代表付款，权益以服务端核验的支付结果为准。交易疑问可联系项目组核对。',
            ],
          },
          {
            title: '6. 服务变更与联系',
            paragraphs: [
              '课程项目可能因维护、版本更新或外部服务故障暂时不可用。影响使用范围或信息处理方式的变更将在相关页面说明，并更新本协议或隐私说明。',
              '服务由项目组维护，不承诺学校官方支持。使用问题、内容反馈及信息处理请求可通过下方联系入口提出。',
            ],
          },
        ],
      }
    : {
        title: '隐私说明',
        intro:
          '本说明介绍公开页面及论坛功能涉及的信息、使用目的和联系渠道。账号登录与在线充值当前尚未开放，相关信息仅在对应功能开放并使用时处理。',
        sections: [
          {
            title: '1. 谁维护这个项目',
            paragraphs: [
              '同济校园论坛由 2026 软件工程课程设计项目组维护，是学生课程项目。信息处理相关问题可通过页面底部的联系项目组入口提出。',
            ],
          },
          {
            title: '2. 我们处理哪些信息',
            paragraphs: [
              '公开页面：访问时服务器可产生请求路径、时间、网络来源、浏览器类型和响应状态等运行记录，用于提供页面、排障与安全维护。本站未接入广告或第三方访问统计脚本。',
              '账号和资料：第三方登录开放后，处理对应渠道的账号标识及授权提供的昵称、头像，以建立和识别本站账号；你可设置本站昵称、头像及可选校区。本站不收集第三方账号密码，不要求身份证、通讯录或精确定位。',
              '交流内容：保存你发布的帖子、评论、消息及相关时间、作者和会话关系，以展示内容、保存历史、提示未读和支持举报处理。',
              '会员和交易：充值开放后，处理所选套餐、订单号、金额、支付渠道、交易状态、会员期限及装扮选择，用于核验支付和发放权益。支付认证在对应平台完成，本站不要求你提供支付密码或银行卡密码。',
              '治理信息：保存举报原因、所选证据、处理结果及操作记录，以核查问题、控制访问权限和支持复核。',
            ],
          },
          {
            title: '3. 哪些人能够看到',
            paragraphs: [
              '昵称、头像、校区与有效会员展示用于作者信息及个人主页，具有相应访问权限的登录用户可以查看。帖子和评论按板块与内容状态展示。',
              '私信仅供会话参与者读取。若某些消息被举报，获授权的治理人员可核查被选中的消息证据，不因此获得任意浏览完整私信会话的权限。',
              'QQ／微信登录和支付宝／微信支付仅在相应功能开放时参与必要的授权或交易处理，其自身的信息处理适用相应平台规则。点击 GitHub 链接会离开本站，GitHub 的信息处理适用其自身规则。',
            ],
          },
          {
            title: '4. Cookie 与浏览器存储',
            paragraphs: [
              '本站通过必要的会话 Cookie 保持登录，并保护涉及账号的操作。退出登录会使当前本站会话失效；禁用必要 Cookie 将影响登录及相关功能。',
              '创建会员订单时，浏览器标签页可临时保存当前订单请求，用于在网络中断后重试并避免重复下单。这些存储不用于广告画像。',
            ],
          },
          {
            title: '5. 保存与删除',
            paragraphs: [
              '账号资料、交流内容、订单和治理记录按提供服务、核对交易及处理争议的需要保存。退出登录不会删除这些业务记录。',
              '你可以在编辑账号中修改资料，按功能权限编辑或删除本人内容，撤回待处理举报、移除已结束举报的个人展示。界面中的删除或隐藏不必然等于后台物理清除，处理与审计所需记录可能继续保留。',
              '需要查询、更正、删除个人信息或停止使用账号时，可联系项目组申请协助。当前不提供自助账号注销入口。项目组会核验请求归属，说明可处理范围、必要保留记录及处理结果；涉及备份时一并核实清理范围。',
            ],
          },
          {
            title: '6. 保护措施与反馈',
            paragraphs: [
              '公开部署使用 HTTPS 和访问权限控制；账号会话、私信和管理操作按权限处理。请勿在公开帖子或反馈中提交密码、证件、支付凭据及私人消息。',
              '当前联系渠道为公开 GitHub Issues。隐私事项请先仅描述请求类型，不公开身份材料；如需进一步核验，先与项目组约定适当的私下沟通方式，再提供必要信息。',
              '本说明变更时会更新日期。介绍页截图来自隔离环境的虚构示例，不是从真实用户账号采集。',
            ],
          },
        ],
      },
)
</script>

<template>
  <article class="legal-page">
    <header>
      <p class="eyebrow">{{ publicSite.name }} · 使用与信息说明</p>
      <h1>{{ content.title }}</h1>
      <p class="updated">更新日期：{{ publicSite.updatedAt }}</p>
      <p class="intro">{{ content.intro }}</p>
    </header>
    <section v-for="section in content.sections" :key="section.title">
      <h2>{{ section.title }}</h2>
      <p v-for="paragraph in section.paragraphs" :key="paragraph">{{ paragraph }}</p>
    </section>
    <aside>
      <strong>联系项目组</strong>
      <p>{{ publicSite.maintainer }}</p>
      <a :href="publicSite.contactUrl" target="_blank" rel="noopener noreferrer"
        >通过 GitHub Issues 联系 ↗</a
      >
      <p class="updated">公开反馈中请勿包含敏感信息。</p>
    </aside>
    <RouterLink v-if="kind === 'terms'" to="/privacy">继续阅读隐私说明 →</RouterLink>
    <RouterLink v-else to="/terms">阅读用户协议 →</RouterLink>
  </article>
</template>

<style scoped>
.legal-page {
  max-width: 850px;
  margin: auto;
  padding: 3rem 2rem 4rem;
}
h1 {
  font-size: 2.3rem;
  margin-bottom: 0.8rem;
}
.updated {
  font-size: 0.83rem;
  color: #607583;
}
.intro {
  padding-bottom: 1.5rem;
  border-bottom: 1px solid #d9e3e8;
}
section {
  margin-top: 2rem;
}
h2 {
  font-size: 1.2rem;
}
p {
  color: #496575;
}
aside {
  background: #eaf2f5;
  border-radius: 12px;
  padding: 1.5rem;
  margin: 2.5rem 0 1.5rem;
}
aside p {
  margin: 0.65rem 0;
}
a {
  text-underline-offset: 5px;
}
@media (max-width: 600px) {
  .legal-page {
    padding: 1.5rem 1.25rem 3rem;
  }
}
</style>
