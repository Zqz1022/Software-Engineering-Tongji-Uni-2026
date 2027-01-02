# 开发与协作指南

第 7 课的[详细设计规约](../design/detailed-design-specification.md)说明构件和部署边界。[迭代计划](iteration-plan.md)安排三轮 Milestone、分工与联调顺序。[测试计划](test-plan.md)按故事列出 Issue、用例、验收判据与复测记录。

技术与流程依据：[项目框架与协作开发约定](project-bootstrap-and-collaboration.md)。框架已通过 PR #40 合入 main。已发布 SRS v1.0 的后续变更汇编为[现行 SRS 1.1](../requirements/software-requirements-specification.md)，实施约定见[四人实施与联调约定](implementation-contracts.md)。

## 1. 环境与首次启动

| 工具 | 版本与检查 |
| --- | --- |
| JDK | Java 21，执行 `java -version`；IDE 项目 SDK 也设为 21 |
| Node.js | 22.23.1，根目录提供 `.nvmrc`；nvm 用户可执行 `nvm install`、`nvm use` |
| pnpm | 先切换 Node 22，再执行 `npm install --global pnpm@10.32.1 --registry=https://registry.npmjs.org/`；执行 `pnpm --version` 确认 |
| Maven | Wrapper 固定 3.9.13，在 backend 中使用 `./mvnw` 或 `mvnw.cmd`，自动加载仓库内独立配置 |
| Docker | 启动 Docker Desktop 或其他兼容引擎，并确认 `docker compose version` 可用 |

按根目录 [README](../../README.md) 启动数据库、后端和前端。Windows PowerShell 使用 `Copy-Item .env.example .env`，并在 backend 中执行 `.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev`；其余 pnpm 和 Docker 命令相同。

nvm 为不同 Node 版本分别维护全局工具。在一个 Node 版本中安装 pnpm，不代表切换到另一个版本后仍可直接使用。macOS／Linux 的每个新前端终端应先在仓库根目录执行 `nvm use`，再进入 frontend；pnpm 不随项目依赖自动安装。无需全局安装时，可用 `npx --yes --registry=https://registry.npmjs.org/ pnpm@10.32.1` 替代命令中的 `pnpm`。

### Maven 与 npm 的公共仓库隔离

在 backend 中运行 Maven Wrapper 时，.mvn/maven.config 自动传入项目的 settings.xml 和空 global-settings.xml，替代个人及安装目录中的 Maven 配置。项目以 mirrorOf=* 将依赖与插件仓库统一映射到 `https://repo.maven.apache.org/maven2`，避免传递依赖的 POM 引入其他仓库。

本地依赖缓存在 `backend/.cache/maven/repository`，与个人 ~/.m2/repository 分开。首次切换需要重新下载，后续复用项目缓存；Git 和 Docker 构建上下文都排除该目录。CI 也缓存同一路径。个人 Maven 配置保持原样，供其他项目继续使用。

可执行 `./mvnw help:effective-settings -Doutput=target/effective-settings.xml` 检查生效配置。IDE 直接运行 Maven 时，也应启用读取 .mvn/maven.config，或使用仓库中的配置文件；不要通过额外的 -s／-gs 或环境参数覆盖回公司配置。frontend/.npmrc 将 npm 包仓库固定为 `https://registry.npmjs.org/`，首次安装 pnpm 的命令同样显式使用公共仓库。

| 服务 | 默认地址或端口 | 数据与用途 |
| --- | --- | --- |
| 前端 | http://127.0.0.1:5173 | Vite 代理 /api 到后端，浏览器使用同源 Cookie |
| 后端 | http://127.0.0.1:8080 | /actuator/health 为健康检查，业务接口统一 /api/v1 |
| 开发 MySQL | 127.0.0.1:3307 | campus_forum；Docker 数据卷保存开发数据 |
| 测试 MySQL | 127.0.0.1:3308 | campus_forum_test；独立容器临时文件系统，不能用于保留开发数据 |

默认本地数据库配置与 `.env.example` 一致。根目录 `.env` 只由 Compose 读取，Spring Boot 不会自动读取它；改动数据库端口或凭据时，同步给后端设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`。测试连接使用 `TEST_DB_URL`、`TEST_DB_USERNAME`、`TEST_DB_PASSWORD`。

例如自定义后端端口时设置 `SERVER_PORT`，并在启动前端时设置 `API_PROXY_TARGET`。统一使用浏览器入口的同一主机名，避免 localhost 与 127.0.0.1 混用造成 Cookie 不一致。开发服务用于本机联调，不向公网暴露。

## 2. 当前可用能力

- [邮箱注册、登录与密码重置](email-auth.md)：当前正式账号入口；SMTP 配置、验证码、限流与测试。

- [US-25 金色昵称与主页装扮](us25-vip-decoration.md)说明平台内置装扮目录、VIP 专属设置与清除、以及帖子／评论／个人主页统一展示。
- [US-26 会员续费与到期](us26-vip-renewal.md)说明本人状态、发放事务边界、并发续期及过期后的展示规则。
- [US-27 本人充值订单与会员期限](us27-vip-orders-query.md)说明分页、订单详情、手动核对及单笔发放与当前总期限的区别。
- [US-28 支付通知幂等、核验与恢复](us28-payment-idempotency.md)说明验签、补偿、关单竞态和 dev/test 替身边界。

- [US-22 选择 VIP 套餐与下单](us22-vip-orders.md)提供在售套餐、渠道可用性与本人订单快照。演示数据仅在 dev/test 加载。
- [US-23 支付宝 VIP 充值](us23-alipay-checkout.md)说明 RSA2 支付入口、查单关单、回跳核对、配置及待验证项。
- [US-24 微信支付 VIP 充值](us24-wechat-pay-checkout.md)已实现桌面 Native 扫码、手机 H5 跳转、APIv3 查单与关单，真实商户联调待验证。
- [US-15 提交举报](us15-reports.md)：帖子／评论举报、私聊选定消息举报及本人举报查询；V7 保存举报与最小证据快照。

- [US-02 资料编辑](us02-profile.md)：从头像菜单上传本人头像并编辑昵称及校区，保存后刷新和再次登录仍生效；包含接口、公共读取服务与迁移合并说明。
- [US-03 广场](us03-plaza.md)：切换启用板块、分页浏览公开帖子、进入发帖与详情路由。V6 增加帖子和评论表，dev/test 提供样例。
- [US-04 发布帖子](us04-publish.md)复用 V6，支持发布、在板块查看和刷新阅读全文。
- [US-05 查看帖子详情](us05-detail.md)复用 V6，支持阅读公开评论、查看评论作者和从帖子发起私聊。
- [US-06 发表评论](us06-comment.md)支持在详情页发表纯文本评论、查看最新评论和核对公开评论数。
- [US-08 删除本人内容](us08-delete.md)支持作者在详情页确认删除自己的帖子或评论。
- Flyway 管理 Spring Session 表、基础用户表和板块表；迁移写入四个校园板块。
- dev/test 配置额外加载四个固定联调用户，ID 为 1001—1004；US-17 另提供 1005／1006 两个专用管理员，见 [平台管理联调](us17-administration.md)；US-16 的开发角色脚本将 1002 授权为学习交流版主、1003 授权为课程组队版主，1001／1004 为普通用户。正式迁移不创建这些用户或授予角色，见 [版主治理联调](us16-moderation.md)。
- 页面先获取 CSRF token，再建立开发会话；登录更换会话标识与 CSRF token，JDBC 持久化会话。
- 板块和当前用户接口要求有效会话及正常账号；退出注销服务端会话。
- 默认配置关闭开发登录；prod 与 dev/test 混用，或在非开发环境强行启用开发登录，均在常规 Bean 初始化与迁移前拒绝启动。

开发登录仅为联调替身；正式用户通过邮箱验证码注册，不再等待 QQ／微信 OAuth 审核。当前认证约束以[认证需求变更](../requirements/changes/CR-2026-12-31-email-auth.md)与[邮箱认证说明](email-auth.md)为准。

## 3. 四人并行工作方式

本轮人员与故事分配见[用户故事分工与验收安排](user-story-assignment.md)，包含全部 28 条故事的负责人、建议 Milestone 和验收要点；组长手动维护远端 Issue。

1. 在 Issue 中确定 US／工程任务、主要负责人、验收条件、依赖和 Milestone。姓名分配在 Issue 中记录。
2. 所需契约合入后从最新 main 创建短期任务分支；功能分支按实际合并顺序同步 main，重点协调迁移编号。
3. 在对应业务模块添加页面、接口、测试与迁移。修改共享契约、登录规则或公共目录前，在 Issue／PR 中说明影响。
4. 先用 OpenAPI 约定接口，执行类型生成；前端可围绕接口开发，后端用验收场景验证行为。
5. 本地检查通过后提交 PR，附验证证据和 AI 使用说明。部分工作用 Refs，完整交付才用 Closes。
6. 非作者成员评审，组长统筹集成与合并；跨迭代交换结对或评审对象。

| 业务方向 | 前端目录 | 后端目录与协作重点 |
| --- | --- | --- |
| 工程、账号与社区治理（张启政） | src/modules/auth、src/modules/user、src/modules/moderation、src/api、src/router | auth、user、moderation、common；统一认证、举报、管理授权及审计 |
| 论坛（刘笑云） | src/modules/forum | forum；作者权限、板块管理与内容治理服务 |
| 私聊（周禹佟） | src/modules/chat | chat；消息持久化、参与者权限、未读、重试与拉黑 |
| VIP 与支付（李灏文） | src/modules/membership | membership；支付适配、幂等发放、到期与展示 |

Spring Boot、MyBatis、Flyway 等库的具体版本固定在 pom 和父 BOM 中；前端依赖与 pnpm 锁文件一起提交。禁止额外提交 package-lock.json 或 yarn.lock。修改依赖使用 pnpm，不手工编辑锁文件。

业务开发入口：[HTTP 与故事覆盖](../../contracts/story-coverage.md)、[数据设计](data-design.md)、[外部接入](external-integrations.md)、[验收清单](acceptance-matrix.md)。先阅读自己模块及依赖服务；契约中的 planned 端点不能当作已可调用接口。

## 4. 接口与数据开发

用户端布局位于 `frontend/src/layouts/AppLayout.vue`。顶部导航对应广场 `/`、聊天 `/chat`、VIP `/vip`，头像菜单进入编辑账号 `/account` 或退出登录。广场的发帖页 `/posts/new`、单帖页 `/posts/:postId` 和[编辑页](us07-edit.md) `/posts/:postId/edit` 沿用公共导航、路由守卫和会话。顶部、资料页与论坛共用 UserAvatar，头像缺失或加载失败时显示默认图标。

接口规范见 [契约维护说明](../../contracts/README.md)。后端请求校验失败返回 400，未认证返回 401，权限或 CSRF 不通过返回 403；前端不把失败展示成成功。Cookie 不进入 localStorage，会员及管理身份由后端判定。

新增业务接口必须校验账号状态和资源权限。当前框架通过 `UserService.requireActive` 统一查询账号状态，板块接口展示其调用方式；登录身份不自动意味着可以访问任意订单、会话或管理功能。禁止在整个 API 上关闭 CSRF；仅两个平台通知的精确 POST 路径豁免并独立验签，刷新和关单仍要求 CSRF。

新建迁移使用 `V3__描述.sql` 等版本名，合并前检查与 main 的版本冲突。已合并且被共享数据库执行过的脚本保持不变，变更新增迁移。开发身份使用单独目录下的可重复迁移，普通业务迁移不混入开发身份。测试不连接开发库或部署数据库。

管理界面采用独立 ManagementLayout：版主头像菜单进入“版主工作台” /moderation，管理员进入“管理后台” /admin；公开举报共用原页面，US-17 已接通用户与角色、板块、私信举报和审计；另提供 [VIP 套餐维护与充值订单只读查询](us17-membership-operations.md)。两种布局共用会话与消息订阅，直达管理地址也检查权限。设计与验收见[管理工作台约定](management-workspace.md)。

## 5. 检查与报告

| 检查 | 命令与前置条件 |
| --- | --- |
| 后端单元测试 | backend 中 `./mvnw test`，无需 MySQL |
| 后端完整验证 | 测试数据库启动后，backend 中 `./mvnw verify`，包含 *IT 集成测试及打包 |
| 前端检查 | frontend 中 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test`、`pnpm build` |
| 浏览器验收 | 开发数据库和后端 dev 服务运行；frontend 中安装 Playwright Chromium，再执行 `pnpm test:e2e`，测试自动启动 Vite |

后端测试报告位于 `backend/target/surefire-reports` 和 `failsafe-reports`，JaCoCo HTML 报告位于 `backend/target/site/jacoco/index.html`。覆盖率范围是当前 Java 实现，不能代表真实登录或支付渠道已完成联调。浏览器报告位于 `frontend/playwright-report`；CI 上传这些报告。

CI 的三个检查名为 Frontend checks、Backend checks、Browser checks。首次推送工作流后，在 main 保护规则中将它们设为必需检查。保护规则、Reviewer 和 CODEOWNERS 的远端设置由仓库管理员维护；本次框架不替代实际人工评审记录。

## 6. 常见问题

- 端口占用：修改 Compose 的 MYSQL_PORT／TEST_MYSQL_PORT，及相应后端 DB_URL／TEST_DB_URL。前端 5173 被占用时会直接报错，避免测试悄悄访问另一个端口。
- pnpm command not found：先在仓库根目录执行 nvm use，再按第一节安装固定版本 pnpm；不使用 nvm 时确认 Node 的安装目录已加入 PATH。
- pnpm 提示 Node 版本不符：切换到 .nvmrc 对应版本后再安装，不忽略 engines 检查。
- Docker Hub 下载失败：可使用 Docker 官方镜像的公开镜像源下载相同版本，再赋予本地 mysql:8.4.8 标签；不要更换成未经确认的第三方数据库镜像。
- Maven 日志仍出现公司镜像：确认在 backend 目录使用本分支的 Wrapper，.mvn/maven.config 已加载；检查 IDE 或命令是否覆盖了 -s／-gs 配置。无需删除个人 ~/.m2/settings.xml。
- 登录接口 403：通过 /auth/csrf 获取同一会话的 token，写请求携带对应 Cookie 与请求头；登录、退出后重新获取 token。
- 账号被限制：更换会话不会解除限制，应检查开发数据或授权的管理操作，不通过前端字段覆盖账号状态。
- 停止开发环境：在根目录执行 `docker compose --profile test stop`。保留开发数据卷；删除卷会丢失本地开发数据，不作为常规启动步骤。

## 7. AI 使用

本次框架由 OpenAI Codex 辅助生成和修改，涉及代码、测试、配置、页面与文档。构建、测试的实际执行结果记录在 [框架验证记录](bootstrap-validation.md)；成员应在 PR 中记录人工阅读、修改与运行检查，不将自动检查替代人的评审。
