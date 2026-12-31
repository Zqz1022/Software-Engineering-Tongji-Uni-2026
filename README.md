# 同济大学校园论坛与站内私聊系统

同济大学 2026 年秋季软件工程课程项目，面向课程交流、项目组队和活动咨询，提供公开讨论、一对一文本私聊和 VIP 个性化服务。

## 项目成员

| 成员 | 团队角色 |
| --- | --- |
| 张启政 | 组长 |
| 刘笑云 | 测试负责人 |
| 周禹佟 | DevOps 负责人 |
| 李灏文 | AI 使用负责人 |

## 项目章程概要

项目采用普通用户、VIP 用户、版主和管理员四类业务角色。邮箱验证码注册成功后创建普通账号，随后使用邮箱和本站密码登录，即可浏览、发帖、评论及私聊；忘记密码时通过邮箱验证码重置。不设置游客账号，未登录仅为会话状态。VIP 提供金色昵称和主页装扮，版主与管理员依据本站授权承担社区治理职责。

外部集成包括 SMTP 验证邮件（当前使用 QQ 邮箱）、支付宝和微信支付。邮件认证与微信支付分别处理，登录不产生会员权益。会员以服务端核验的支付结果为依据，同一订单只发放一次权益，续费按购买时长累加，到期后保留普通交流及独立管理权限。

开发采用增量模型，三个增量分别覆盖邮箱认证与公开讨论、可靠私聊、会员充值与社区治理。每轮保留计划、构造、测试、评审和回顾记录，需求和实现通过 Issue、PR、CI 和 Release 关联。

## 课程交付入口

依据《软件工程课程设计_v20262027_评分标准参考》第 1—2 页，文档链按 **2027-01-08 12:00（北京时间）** 仓库状态评定。八类材料直接入口如下；完整性与后续验收事项见[交付核查](docs/process/deliverables-check.md)。

| 交付类别 | 仓库与平台入口 |
| --- | --- |
| 调研材料 | [阶段报告](docs/design/tongji-campus-forum-research-plan.md)、[来源登记](docs/requirements/source-register.md) |
| 用户故事 Issue | [故事清单](docs/requirements/user-stories.md)、[Issue 与验收对应表](docs/development/test-plan.md#story-tests)、[分工](docs/development/user-story-assignment.md) |
| SRS v1.0 Release | [已发布基线](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/releases/tag/srs-v1.0)、[现行 SRS 1.1](docs/requirements/software-requirements-specification.md)、[变更记录](docs/requirements/changes/) |
| 分析模型源文件 | [用例与活动图源](models/requirements/README.md)、[类／状态／顺序图源](models/analysis/README.md)、[CRC](models/analysis/crc-cards.md)、[追溯矩阵](models/analysis/traceability.md) |
| 设计文档与 ADR | [概要设计](docs/design/outline-design-specification.md)、[详细设计](docs/design/detailed-design-specification.md)、[ER 与 SQL](models/design/README.md)、[接口](contracts/openapi.yaml)、[ADR](docs/design/architecture-decisions.md)、[设计评审单](docs/reviews/lesson06-design-review.md) |
| 部署图 | [图源 HTML](models/design/deployment.html)、[SVG](models/design/deployment.svg)、[从零部署指南](docs/deployment.md) |
| 测试计划与 CI 记录 | [测试计划](docs/development/test-plan.md)、[认证测试报告](docs/testing/email-auth-report.md)、[CI 工作流](.github/workflows/ci.yml)、[CI 运行记录](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/actions)、[缺陷与需求跟踪](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues) |
| AI 使用报告 | [工具、环节、人工审核与修改证据](docs/process/ai-usage-report.md) |

[![CI](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/actions/workflows/ci.yml)

[Milestones](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/milestones) · [Tags](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/tags) · [Releases](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/releases) · [邮箱认证完整追溯](docs/development/email-auth-traceability.md)

## 项目文档

- [第一次课后至第二次课前的阶段调研报告](docs/design/tongji-campus-forum-research-plan.md)，包含竞品资料、功能比较、四类业务角色和增量建议；历史需求来源编号见[登记表](docs/requirements/source-register.md)。
- [选题 Issue #1](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/1)。
- [用户故事清单 1.4](docs/requirements/user-stories.md)，按业务分组维护 US-01 至 US-28，包含 26 条功能故事、2 条非功能故事及 Given / When / Then 验收标准。
- [软件需求规格说明书（SRS）1.1](docs/requirements/software-requirements-specification.md)，包含 26 项功能需求、3 项非功能需求、8 项约束条件及验收标准。
- [用例与场景说明](docs/requirements/use-cases-and-scenarios.md)，包含完整用例目录，以及邮箱认证、私聊消息、VIP 充值细化场景。
- [需求模型索引与图源](models/requirements/README.md)，提供用例图及 3 张活动图的 PlantUML 源文件和 SVG 预览。
- [需求分析规约 RAS-1.2](docs/requirements/requirements-analysis-specification.md)，汇编[分析模型](models/analysis/README.md)、[CRC 卡](models/analysis/crc-cards.md)与[追溯矩阵 v1.2](models/analysis/traceability.md)。评审记录见[第 5 课基线](docs/reviews/lesson05-analysis-review.md)与[头像增量](docs/reviews/us02-document-sync-review.md)。
- [第 6 课概要设计规约 HLD-1.1](docs/design/outline-design-specification.md)，配套[架构图与 ER 图](models/design/README.md)、[接口设计](docs/design/interface-design.md)、[架构决策](docs/design/architecture-decisions.md)与[概要设计评审单](docs/reviews/lesson06-design-review.md)。
- [第 7 课详细设计规约 DDD-1.1](docs/design/detailed-design-specification.md)，配套[部署图](models/design/deployment.svg)、[迭代计划 ITER-1.1](docs/development/iteration-plan.md)与[测试计划 TP-1.1](docs/development/test-plan.md)。[详细设计评审单](docs/reviews/lesson07-design-review.md)供成员复核与签字。

报告采用公开资料分析与校园场景分析方法，由 OpenAI Codex 辅助整理，资料来源和 AI 使用范围列于正文。

当前需求以 SRS 1.1 及[后续变更记录](docs/requirements/changes/)为准，覆盖头像、举报、公开处置与平台管理等增量。原 srs-v1.0 Release 保持不变。

## 开发约定

- [邮箱注册、登录与密码重置](docs/development/email-auth.md)：配置 QQ 邮箱 SMTP、验证码规则及部署验收；对应 [认证需求变更](docs/requirements/changes/CR-2026-12-31-email-auth.md)。
- [US-02 个人资料实现与验收](docs/development/us02-profile.md)：头像、昵称和校区编辑、公共读取接口、测试方法及历史迁移说明。
- [US-03 浏览板块帖子](docs/development/us03-plaza.md)：广场、帖子列表接口、开发数据与验收步骤。
- [US-04 发布帖子](docs/development/us04-publish.md)记录发布、刷新详情和返回板块的验收步骤。
- [US-05 查看帖子详情](docs/development/us05-detail.md)记录公开评论分页、作者私聊、权限边界和验收步骤。
- [US-06 发表评论](docs/development/us06-comment.md)记录评论提交、分页定位、并发校验和验收步骤。
- [US-08 删除本人内容](docs/development/us08-delete.md)说明如何确认删除帖子或评论，以及如何验证作者权限和删除后的可见性。
- [US-09 搜索与校区筛选](docs/development/us09-search.md)说明如何在广场搜索标题或正文、组合板块和校区条件，以及验证可见性和分页。
- [US-22 选择 VIP 套餐与下单](docs/development/us22-vip-orders.md)说明如何验证渠道选择、订单快照、防篡改和重复请求。
- [US-23 支付宝 VIP 充值](docs/development/us23-alipay-checkout.md)已实现桌面与移动支付入口、回跳核对及取消关单，真实商户联调待验证。
- [US-24 微信支付 VIP 充值](docs/development/us24-wechat-pay-checkout.md)已实现桌面 Native 扫码、手机 H5 跳转、APIv3 查单与关单，真实商户联调待验证。
- [US-25 金色昵称与主页装扮](docs/development/us25-vip-decoration.md)说明如何验证平台装扮目录、VIP 专属设置／清除、个人主页装扮与全站金色昵称展示。
- [US-26 会员续费与到期](docs/development/us26-vip-renewal.md)说明本人会员状态、续费累加及到期规则。
- [US-27 本人充值订单与会员期限](docs/development/us27-vip-orders-query.md)说明分页、订单详情、手动核对及单笔发放与当前总期限的区别。
- [US-28 支付核验与恢复](docs/development/us28-payment-idempotency.md)说明双渠道通知、幂等发放、主动核对与超时关单；双渠道查单与关单适配器见 US-23、US-24。
- [项目框架与协作开发约定](docs/development/project-bootstrap-and-collaboration.md)：记录 Vue 3／Spring Boot／MySQL 技术栈、工程目录、业务模块、Issue 与 PR 流程、CI、框架验收标准和三个增量安排。
- [用户故事分工与验收安排](docs/development/user-story-assignment.md)：28 条故事的四人分配、逐条验收要点、跨组接口和手动建立 Issue 的步骤。
- [US-07 编辑本人帖子](docs/development/us07-edit.md)说明作者如何从详情页修改帖子、移动板块，以及如何核对权限与失败回滚。

开发前请阅读[四人实施与联调约定](docs/development/implementation-contracts.md)，其中关联完整的[故事与接口覆盖](contracts/story-coverage.md)、[数据设计](docs/development/data-design.md)、[私聊事件](contracts/chat-events.md)、[外部接入配置](docs/development/external-integrations.md)和[验收清单](docs/development/acceptance-matrix.md)。尚未实现的接口标为 planned；当前已实现 US-02 的资料、校区与头像操作，详情见资料实现文档。

## 本地开发

环境：Java 21、Node.js 22.23.1、pnpm 10.32.1、Docker Compose。后端使用仓库内的 Maven Wrapper，无须单独安装 Maven。项目自动使用独立 Maven 配置，依赖和插件统一从公共 Maven Central 下载，缓存在 backend/.cache/maven/repository，不读取个人或系统的 Maven settings.xml。

先准备前端工具。macOS／Linux 使用 nvm 时，在仓库根目录执行：

```sh
nvm install
nvm use
npm install --global pnpm@10.32.1 --registry=https://registry.npmjs.org/
node --version
pnpm --version
```

应分别显示 v22.23.1 和 10.32.1。Node 与 pnpm 按 nvm 的 Node 版本分别安装；每次新开前端终端先在仓库根目录执行 `nvm use`。未使用 nvm 的成员安装同版本 Node.js 后，再执行上述 npm 安装命令。pnpm 不随仓库或 npm 自动安装。

首次准备，在仓库根目录执行：

```sh
cp .env.example .env
docker compose --profile test up -d --wait db test-db
```

终端一启动后端：

```sh
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

终端二启动前端。使用 nvm 时，先在仓库根目录执行 `nvm use`，再执行：

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

不安装全局 pnpm 时，也可在 frontend 中分别用 `npx --yes --registry=https://registry.npmjs.org/ pnpm@10.32.1 install --frozen-lockfile` 和 `npx --yes --registry=https://registry.npmjs.org/ pnpm@10.32.1 dev` 启动，Node 版本要求相同。

访问 <http://127.0.0.1:5173>，选择开发用户一至四中的一个进入应用。顶部可以切换“广场／聊天／VIP／系统消息”，右上角头像菜单提供“编辑账号”“我的举报”和“退出登录”；版主另显示“版主工作台”，管理员显示“管理后台”。编辑账号可上传头像并保存昵称及校区。广场可切换四个板块，查看公开帖子摘要、作者和评论数。刷新页面保持所选板块、页码与会话，退出后受保护页面要求重新登录。四个账号均为开发身份，不对应具体组员，不赋予 VIP。其中用户二是「学习交流」版主，用户三是「课程组队」版主；用户一、四是普通用户。版主可从头像菜单进入独立布局的「版主工作台」，联调步骤见 [US-16 实现说明](docs/development/us16-moderation.md)。

用户端与管理工作台共用账号和会话；/moderation 处理公开举报，/moderation/actions 查看处理记录并恢复隐藏内容，/admin 提供管理员概览。US-17 已提供账号与角色、板块、私信举报和平台审计，开发登录另有 1005／1006 专用管理员；用户与角色页可查看、调整及终止账号 VIP 期限；管理端另提供 VIP 套餐新增、编辑、上下架及删除已下架套餐，以及充值订单只读查询。参见[US-17 联调说明](docs/development/us17-administration.md)。

在广场输入关键词或选择校区，指定“全部板块”或某个板块后点击“搜索”。从帖子详情返回时保留搜索条件与页码。点击“清除”恢复板块浏览。

从顶部进入“VIP”，选择套餐和支付宝或微信支付，核对账号与金额后点击“创建订单”。开发环境只生成待支付订单，显示服务端确认的价格、购买时长和支付截止时间。仅创建订单不会扣款或发放权益。提交结果不明时，点击“重试原请求”可核对原订单。在“我的充值订单”中点击“查看详情”，可查看已保存的支付结果和当前会员总期限；支付回跳或点击“刷新支付结果”会触发服务端核对。开发替身不会模拟支付成功。

在广场点击“发帖”，确认板块、选择校区并填写标题和正文。发布后可以刷新查看全文，也可以返回对应板块重新打开帖子。详情页可分页阅读公开评论、查看作者主页，权限允许时可发表评论或私聊楼主。评论发表后自动定位到新评论，刷新后仍可核对作者和时间。开发登录及示例帖子仅用于 dev/test。部署配置关闭开发登录。

- [开发与协作指南](docs/development/README.md)：版本安装、Windows 命令、模块认领、配置、测试和排错。
- [接口契约](contracts/openapi.yaml)及[接口维护说明](contracts/README.md)。
- [私聊实现与验收](docs/development/chat.md)：US-10—14、US-18、US-20 的本地实现、演示步骤、性能工具和手动协作边界。
- [部署与维护说明](docs/deployment.md)：Dokploy 从 GitHub 自动部署、Traefik 域名与 HTTPS、环境变量、备份恢复及上线验证。
- [公开项目页面](docs/development/public-site.md)：无需登录的 /about、/terms、/privacy，以及功能截图的来源和更新方式。

## 本地检查与 CI

后端在测试数据库启动后执行：

```sh
cd backend
./mvnw verify
```

前端执行：

```sh
cd frontend
pnpm format:check
pnpm api:check
pnpm typecheck
pnpm test
pnpm build
```

后端开发服务运行时，在 frontend 中执行 `pnpm exec playwright install chromium` 和 `pnpm test:e2e`，验证登录、顶部导航、头像菜单、刷新与退出流程，并对照真实接口检查板块切换与帖子列表。

[GitHub Actions](.github/workflows/ci.yml) 在 push／PR 时运行前端检查、后端单元及 MySQL 集成测试、浏览器验收，并保存测试报告。仓库设置中的 main 必需检查应包含 `Frontend checks`、`Backend checks`、`Browser checks`；工作流文件不会自动修改远端保护规则。
