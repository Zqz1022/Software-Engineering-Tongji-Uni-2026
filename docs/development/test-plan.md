# 同济大学校园论坛与站内私聊系统测试计划

2027-01-02 校订 TP-1.1。按[邮箱认证变更](../requirements/changes/CR-2026-12-31-email-auth.md)核对 US-01、US-21 及关联的资料与安全场景。按[邮箱认证说明](email-auth.md)准备环境，分别记录本地回归和部署验收结果。

| 项目 | 内容 |
| --- | --- |
| 版本 | TP-1.1 · 2026-12-31 · 邮箱认证修订 |
| 本次核对版本 | [main · c6dd621](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/c6dd621b4f1b7cb8063c0c35cfc2891294a4e02c) · [详细设计 DDD-1.1](../design/detailed-design-specification.md) · [部署图](../../models/design/deployment.svg) |
| 验收依据 | [用户故事与 Given / When / Then](../requirements/user-stories.md) · [用例与场景](../requirements/use-cases-and-scenarios.md) · [需求变更](../requirements/changes/) · [验收清单](acceptance-matrix.md) |
| 配套计划 | [迭代计划 ITER-1.1](iteration-plan.md) · [故事分工](user-story-assignment.md) |
| 评审入口 | [第 7 课评审单](../reviews/lesson07-design-review.md)记录旧版；邮箱认证修订见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。对照[协作约定](project-bootstrap-and-collaboration.md)检查分工、证据与交付条件 |

本计划覆盖三个 Milestone 的 28 条用户故事及跨模块质量和部署验收。每轮开始时记录候选提交、环境和阻塞条件。模块负责人执行本轮用例，刘笑云汇总测试结果，非作者成员复核缺陷修复。执行结果按第 5 节留证。

## 1. 测试环境与测试层次

每轮按**单元测试、集成测试、验收测试**三个层次组织验证。单元测试检查单个构件的规则，集成测试检查多个构件协作和数据一致性，验收测试从用户视角判断该轮交付是否满足故事及质量要求。

### 1.1 环境与数据

- 按[开发指南](README.md)准备 Java 21、Node.js 22.23.1、pnpm 10.32.1 和 Docker Compose。根目录执行 `docker compose --profile test up -d --wait db test-db`。开发库 3307，独立 MySQL 测试库 `campus_forum_test` 3308。记录实际提交、依赖版本和 Flyway 版本。
- [隔离测试数据](acceptance-matrix.md)使用 A 普通、B 有效 VIP、C 仅 X 板块版主、D 管理员。另建第二管理员测试交接，构造 X/Y 启用板块、Z 停用板块、A↔B 和 B↔C 两个会话、两渠道订单及固定时钟 T。角色由测试数据建立，不套用开发账号的默认权限。
- 并发场景分别保留两次响应和提交后数据库结果。失败注入、清理与回滚只在隔离库进行。邮件投递和支付分开记录替身、官方测试或获授权真实环境，CI 不发起真实付款。

相关改动先做静态检查。根目录执行 `python -X utf8 models/design/verify-diagrams.py` 和 `git diff --check`。在 frontend 中执行 `pnpm install --frozen-lockfile`、`pnpm format:check`、`pnpm api:check`、`pnpm typecheck`，用 `pnpm build` 验证前端构建。

### 1.2 单元测试

模块负责人在提交前用 JUnit 和 Vitest 独立验证输入校验、状态计算及错误分支。用固定时钟、内存数据或替身隔离数据库、网络和第三方服务。

| 轮次与故事 | 单元测试入口 | 输入与预期 |
| --- | --- | --- |
| v0.1 · US-01、21 | [LoginPage.test.ts](../../frontend/src/modules/auth/LoginPage.test.ts)、[SmtpEmailCodeSenderTest](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/SmtpEmailCodeSenderTest.java) | 表单切换、密码确认、取码倒计时、邮件用途与异常脱敏。发送器使用替身 |
| v0.1 · US-04 | [PostInputTest](../../backend/src/test/java/cn/edu/tongji/campusforum/forum/PostInputTest.java) | 标题去首尾空白后 120 个码点通过、121 个拒绝，正文保留换行，全空白拒绝 |
| v0.2 · US-18 | [timeline.test.ts](../../frontend/src/modules/chat/timeline.test.ts) | 先收到序号 7 时不越过缺失的 6，补齐后有序显示。HTTP、推送、历史返回同一消息时只显示一次 |
| v0.3 · US-26 | [MembershipReaderTest](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipReaderTest.java) | 到期前 1 毫秒展示金名和装扮，到期时立即停用，保留已保存的装扮选择 |

在 backend 执行 `./mvnw test`（PowerShell 用 `.\mvnw.cmd test`），在 frontend 执行 `pnpm test`。核对本轮相关断言全部通过，保存 Surefire 和 Vitest 结果，单列跳过或未执行的用例。

### 1.3 集成测试

各模块负责人在合并前使用独立 MySQL 测试库，验证接口、业务服务、持久化和跨模块事务。并发或故障用例同时检查响应和事务结束后的数据。

| 轮次与故事 | 集成测试入口 | 协作与通过条件 |
| --- | --- | --- |
| v0.1 · US-01、21 | [EmailAuthIT](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/EmailAuthIT.java) | 核对邮箱唯一、验证码一次消费、发信失败回滚、会话轮换和重置后旧版本拒绝。使用独立 MySQL 和邮件替身 |
| v0.1 · US-04 | [PostCreateIT](../../backend/src/test/java/cn/edu/tongji/campusforum/PostCreateIT.java) | 会话身份、板块校验与帖子写入一致。写入后发生故障且重试耗尽时，不留下新帖 |
| v0.2 · US-18 | [ChatIT](../../backend/src/test/java/cn/edu/tongji/campusforum/ChatIT.java) | 同一发送者以相同请求键和正文并发发送 12 次，返回同一消息 ID，序号只增加 1。outbox 写入失败时消息和序号一起回滚 |
| v0.3 · US-26 | [MembershipRenewalIT](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipRenewalIT.java) | 订单、发放记录和会员总期限一致。同单重放不重复发放，不同成功订单并发续费时保留两笔时长 |

在 backend 执行 `./mvnw verify`（PowerShell 用 `.\mvnw.cmd verify`），核对 `*IT.java` 用例及打包结果，保存 Failsafe 和 JaCoCo 报告，列明涉及的核心包、行及分支覆盖结果。失败时按第 5 节复测。

### 1.4 验收测试

每轮退出前，刘笑云组织验收，模块负责人准备候选版本和演示数据，非作者成员按普通用户、VIP、版主或管理员的实际操作复核结果。逐条对照第 2 节的故事与当前 Given / When / Then，分别记录前置条件、操作、预期、实际结果和证据。

1. **业务流程。** 在电脑和手机视口执行当轮端到端场景，包括[双账号发帖](#publish-test)、[私聊重试](#retry-acceptance)及会员充值和治理。开发库与 dev 后端启动后，在 frontend 首次执行 `pnpm exec playwright install chromium`，再执行 `pnpm test:e2e`。浏览器报告、脱敏截图和失败追踪作为复核材料。
2. **质量与部署。** 按第 3 节核对权限、消息显示延迟及故障恢复，按第 4 节验证部署。SMTP 邮件和两种支付渠道须分别按[外部接入清单](external-integrations.md)留证。测试替身仅证明其覆盖的本地流程。
3. **通过条件。** 当轮故事的正常、失败和权限场景均符合预期，适用的质量指标与部署要求达标，阻塞缺陷已修复并复测通过，方可记录验收通过。缺少必要环境或证据时标为阻塞或未执行。验收人将结论和证据写入第 5 节，再汇总至迭代退出记录。

<a id="story-tests"></a>

## 2. 用户故事与验收测试用例

每行链接实际 Issue。FR 与 UC 同号，非功能故事列 NFR。接口按[覆盖表](../../contracts/story-coverage.md)及 [OpenAPI](../../contracts/openapi.yaml)定位。下列为计划用例，原故事的其他验收条件仍须逐项复核。

### v0.1　账号与论坛

| 故事 · Issue | FR／UC 或 NFR | 正常操作与预期 | 失败、边界与并发判定 |
| --- | --- | --- | --- |
| [US-01 · #12](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/12) | [01](../requirements/use-cases-and-scenarios.md#31-uc-01-注册与密码登录) | 邮箱验证码注册普通账号并自动登录，可发帖评论。退出后以密码进入原账号 | 已注册邮箱申请注册码 409 且不发信。错码、过期、用途混用和重放均拒绝。核对并发唯一、限流、会话与 CSRF 轮换 |
| [US-21 · #13](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/13) | [19](../requirements/use-cases-and-scenarios.md#32-uc-19-邮箱验证找回密码) | 从密码框下进入找回页，重置后回登录页，用新密码进入原账号 | 未注册邮箱取重置码统一 202 且不发信。无效码不改密，成功后旧密码及全部旧会话失效，资料、权限和限制保留 |
| [US-02 · #14](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/14) | 02 | 昵称与校区一起保存，头像单独保存，刷新、重登与重置后仍一致。资料编辑不能更改邮箱、凭据、会员或授权 | 昵称 2、40 码点通过，1、41 码点拒绝。检验图片伪装、2 MiB 和 4096 像素边界，失败保留原图 |
| [US-03 · #19](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/19) | 03 | 按启用板块分页，同时间顺序稳定，有合法入口 | 空板块、尾页正常，停用或不可见内容不返回 |
| [US-04 · #20](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/20) | 04 | 按[发帖用例](#publish-test)发布、刷新并从广场重开 | 作者伪造、空白、超长、写入失败不新增帖子 |
| [US-05 · #21](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/21) | 05 | 详情展示作者、板块、校区与分页评论 | 隐藏、删除或停用后不可读，私聊及举报入口按对象授权 |
| [US-06 · #22](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/22) | 06 | 评论带作者时间，刷新后计数与展示一致 | 空白、2001 码点拒绝，与关闭评论或删除父帖并发时按锁内状态判定 |
| [US-07 · #23](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/23) | 07 | 作者编辑并换板块，创建时间不变，举报范围同步 | 其他人无权编辑，范围更新失败回滚帖子变更 |
| [US-08 · #24](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/24) | 08 | 作者软删除帖子或评论，重复返回 204 | 他人拒绝，父帖删除后评论不可见，历史举报证据保留 |
| [US-09 · #25](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/25) | 09 | 关键词命中标题或正文，再与校区和板块取交集 | % 和 `_` 按字面匹配，无结果有提示，旧响应不覆盖新条件 |

以 ProfileIT、AvatarIT、PostListIT、PostCreateIT、CommentCreateIT、PostUpdateIT、ContentDeletionIT 及 [forum.spec.ts](../../frontend/e2e/forum.spec.ts) 为起点。按[邮箱认证细化用例](../requirements/use-cases-and-scenarios.md#3-邮箱认证细化用例)逐项核对 SC-01-01～08、SC-19-01～08。[邮箱页面用例](../../frontend/e2e/email-auth.spec.ts)拦截接口，真实邮件证据按第 4 节单独归档。

<a id="publish-test"></a>

#### US-04 发帖验收用例

对应[首轮可运行切片](iteration-plan.md#first-slice)。开发身份只能验证论坛流程，邮箱认证保留实际邮件收发和账号操作证据。

1. 准备两个独立浏览器上下文，A、B 均为正常账号。记录启用板块 X、停用板块 Z 和测试前帖子数。
2. A 选择 X 与校区，输入唯一标题以及含换行、中文、emoji 和 HTML 字符串的正文。单次提交后核对详情中的作者、时间、板块和校区，正文按文本显示。
3. A 刷新，B 按板块和校区搜索并打开同一帖子。核对 ID 与正文。B 尝试编辑或删除 A 的帖子应失败，A 重新读取时原文不变。
4. 逐项替换为无会话、受限账号、缺 CSRF、伪造作者、Z、空白或超长输入，再注入保存失败。每次检查错误反馈、数据库无新增无效帖、页面无成功提示。
5. 记录基线、测试身份类型、请求结果、可见页面与数据核对结果。缺陷定位到原故事，修复后重跑失败步骤和完整双账号流程。

### v0.2　私聊与性能

| 故事 · Issue | FR／UC 或 NFR | 正常操作与预期 | 失败、边界与并发判定 |
| --- | --- | --- | --- |
| [US-10 · #26](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/26) | 10 | 通过帖子和评论真实作者入口相向开聊，返回唯一会话 | 对方离线可建，自聊、受限和拉黑拒绝 |
| [US-11 · #27](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/27) | 11 | 跨次登录读取本人历史，断线期间新增 105 条后逐页补齐 | 第三人 404，非法游标 400，固定水位时并发新消息不漏序号 |
| [US-12 · #28](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/28) | 12 | 1 和 2000 码点文本保存后确认，对端实际显示 | 2001 码点、纯空白拒绝，写入回滚无消息、序号增量或待推送事件 |
| [US-13 · #29](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/29) | 13 | 可见页面读取后多标签未读一致，只计对方消息 | 后台接收不标读，旧位置不回退，标读时新消息仍未读 |
| [US-14 · #30](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/30) | 14 | 拉黑后历史可读、双方禁发，解除本人方向可重复 | 双向拉黑只解除一方仍拒绝，拉黑与发送先后有确定结果 |
| [US-18 · #31](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/31) | 18 | 丢失确认后同键原文重试，历史及页面只有一条 | 同键改会话或正文 409，重试前撤权仍拒绝，乱序推送补齐 |
| [US-20 · #32](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/32) | NFR-02 | 正式负载下核对全部 1500 条及显示 P95 | 任一重漏、未显示、超时或超过阈值均不能通过 |

以 ChatIT、ChatSocketIT、timeline 与 store 测试、[chat.spec.ts](../../frontend/e2e/chat.spec.ts) 和[压测脚本](../../frontend/scripts/chat-load.mjs) 为起点。按 SC-12-01～06 核对收发，再补测事件早于 HTTP 确认、旧账号回调、末条推送丢失及过期票据。

<a id="retry-acceptance"></a>

#### US-18 私聊发送确认丢失后重试

对应 FR-18／UC-18 和 SC-12-02。周禹佟准备环境，非作者成员分别从发送方和接收方复核。

| 阶段 | 操作与判定 |
| --- | --- |
| Given | A、B 在独立浏览器中登录，双方账号正常、未拉黑且已打开同一会话。记录当前最后一条消息的序号，空会话记为 0。测试期间只发送这一条带唯一标记的消息 |
| When | A 发送消息。用 Playwright 让请求到达服务端并完成保存，仅丢弃首次 HTTP 确认。若显示重试按钮，点击重试。若推送已提前确认，保持当前页面，由自动化用原请求键和正文重放请求 |
| Then | A、B 的页面各显示一次该消息。刷新并重开会话后，双方历史仍各有一条，消息 ID 相同，序号只增加 1。若出现重复、丢失或发送状态持续未确认，判定失败 |
| 证据 | 记录候选提交、重试或推送先到的实际路径，附脱敏的请求键与消息 ID 对照、双端刷新前后截图和验收人结论 |

### v0.3　治理、权限与会员

| 故事 · Issue | FR／UC 或 NFR | 正常操作与预期 | 失败、边界与并发判定 |
| --- | --- | --- | --- |
| [US-15 · #15](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/15) | 15 | 举报公开对象或本人收到的 1～20 条选中消息，撤回后个人删除 | 混合会话、自己发送、超量或待处理集合重叠整次拒绝，删除保留后台证据 |
| [US-16 · #16](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/16) | 16 | 同对象多份举报统一处置，成立仅通知作者一次，恢复追加审计 | 跨板块拒绝，撤回不展示，集合变化 409，旧隐藏版本或已删内容不可恢复，通知失败整体回滚 |
| [US-17 · #17](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/17) | 17 | 管理员直接核查指定私信，管理板块、角色、限制及账号改期 | 撤权立即拒绝，保护其他管理员及最后正常管理员，旧期限冲突拒绝，审计失败回滚 |
| [US-19 · #18](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/18) | NFR-01 | 合法对照成功，逐轮执行 NFC-01 权限矩阵。核对密码与验证码存储、限流和旧凭据版本拒绝 | 未登录、受限、缺 CSRF、非成员或跨权限请求拒绝率 100%，响应和日志无敏感内容 |
| [US-22 · #33](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/33) | 20 | 选择在售套餐和渠道，同键同参返回原单，改价后旧快照不变 | 下架、客户端篡改金额或购买者拒绝，同键不同参数 409 |
| [US-23 · #34](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/34) | 21 | 支付宝桌面与移动支付分别回站核对，可信成功发放一次 | 取消、验签失败、应用或卖家不符不发放，篡改回跳参数无效 |
| [US-24 · #35](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/35) | 22 | 微信 Native 扫码、H5 跳转、通知和查单分别验证 | 禁用模式、时间异常、解密失败或商户及币种不符不发放，未支付超时不增加时长 |
| [US-25 · #36](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/36) | 23 | 有效期内帖子、评论、主页金名一致，装扮保存可刷新 | 普通或过期账号不能设专属装扮，未知代码和任意样式拒绝 |
| [US-26 · #37](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/37) | 24 | 以 T 为到期时刻，核对 T−1ms、T、T+1ms，按每个购买日 24 小时累加 | 不同成功订单并发均保留，到期停用展示且保留普通及独立管理权 |
| [US-27 · #38](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/38) | 25 | 本人分页、详情、刷新展示逐单期限与当前总期限 | 他人 404，5 秒内重复刷新 429，渠道异常 503 保留已有结果 |
| [US-28 · #39](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/39) | 26 | 通知、查单与关单并发，可信成功仅一笔交易和发放 | 保存中断后重试可恢复，交易号跨单复用拒绝，关闭结果不覆盖成功 |

以 ReportIT、ModerationIT、AdministrationIT、MembershipAdministrationIT、MembershipOrderIT、MembershipAlipayCheckoutIT、MembershipWechatCheckoutIT、MembershipPaymentIdempotencyIT、MembershipPaymentFailureIT、MembershipRenewalIT、MembershipDecorationIT 和 MembershipOrderQueryIT 为起点。浏览器覆盖 [治理](../../frontend/e2e/moderation.spec.ts)、[管理员](../../frontend/e2e/administration.spec.ts)及[会员](../../frontend/e2e/membership.spec.ts)流程。双渠道分别执行 SC-21-01～07，并单独验证微信支付解密失败。

## 3. 跨模块质量验收

| 场景 | 操作与判定 | 牵头与证据 |
| --- | --- | --- |
| NFC-01 权限隔离 | 用普通、VIP、版主、管理员及撤权后的原管理员逐项对照。替换资源 ID、角色字段和会话后直接请求。私聊、订单、举报证据及管理入口越权全部拒绝，原数据不变 | 张启政汇总各模块脱敏请求结果、允许与拒绝数量及响应字段核对 |
| NFC-02 负载与一致性 | 20 名已登录用户同时在线，同一网络合计每秒 5 条，持续 300 秒。1500 个不同请求键与保存记录、接收页显示一一匹配。延迟升序第 1425 个样本 ≤ 1000 ms | 周禹佟提交环境、原始样本、失败数、历史与 DOM 去重结果、P95 和截图 |
| NFC-03 外部故障恢复 | 模拟 SMTP 不可达、支付超时、通知延迟和发放中断。已有有效会话仍能浏览，已有账号仍可密码登录，注册／找回恢复后重试，支付状态未确认时不发放。恢复后按原订单核对，成功仅发一次 | 张启政、李灏文分别提交故障前后会话、订单、交易及权益对照，记录正式渠道验证范围 |

**正式负载步骤。** 停止集成测试及占用端口的开发实例，按[私聊压测步骤](chat.md)在本地隔离测试库启动 ChatLoadHarness，另启 Vite，在 frontend 执行 `pnpm test:chat-load`。通过 `CHAT_LOAD_OUTPUT` 为当前提交单独保存报告。用同一控制器单调时钟，从发送前计到接收页 DOM 渲染并确认可见，保留超时、失败和未显示样本。不得用 HTTP 返回耗时或仅成功样本判定。故障注入另跑，影响投递的修改后重跑完整负载。[旧报告](evidence/chat-load/summary.json)仅供对比。

<a id="deployment-tests"></a>

## 4. 部署验收

在获准的独立部署环境按[部署说明](../deployment.md)执行，由周禹佟记录版本、镜像、域名、拓扑和结果。禁止将开发账号、原始通知、票据、商户凭据及测试会话写入报告。

| 检查 | 操作 | 预期与证据 |
| --- | --- | --- |
| 入口与网络 | 对照[部署图](../../models/design/deployment.svg)检查 Compose 端口和 Traefik 入口，从电脑、手机访问深层路由并刷新 | HTTPS 证书和来源正确，静态页面与 API 同源。三个服务均无宿主端口映射，Traefik 仅连接 web:80，backend 和 db 不在共享代理网络；记录脱敏配置及页面 |
| 会话与实时连接 | 核对 prod 开关与 Cookie，使用授权测试会话检验 WSS 握手、错误 Origin、已消费票据和退出 | Secure 生效，开发登录和支付替身关闭。正常连接收事件，异常握手被拒绝，退出后旧连接不再接收正文 |
| 数据恢复 | 记录帖子、消息和订单，重启后端并重新取票补齐。在隔离目标验证备份还原 | 迁移无冲突，持久化数据一致，断线历史无重漏，待核对订单按原单恢复，无重复发放。记录前后计数 |
| 邮箱认证 | 核对 `/api/v1/auth/options` 和[邮件配置](email-auth.md)。实际收码、注册、退出重登并参与交流，再保留两个旧会话，找回密码 | 开发登录关闭。重置后拒绝旧密码与全部旧会话，新密码进入原账号。在 #12 和 #13 分别记录部署提交、时间、脱敏证据和复核人。无 SMTP 时单独验证已有账号登录，真实投递标记阻塞 |
| 支付通路 | 分别核验支付宝与微信支付的通知地址、后端出站和回站查单，检查微信 H5 客户端 IP 与可信代理配置 | 浏览器回跳不能充当付款证明，通知经同一 HTTPS 入口送达。条件不足列出未验产品和负责人 |

<a id="test-exit"></a>

## 5. 缺陷处理与复测记录

发现缺陷时，记录复现输入、期望、实际、环境与脱敏证据，关联故事 Issue。越权、数据丢失、重复发放、消息重漏及不达性能目标均阻止对应轮次通过。修复后由非作者复核原失败用例和相邻流程。无法运行的项写明阻塞原因，不记为通过。

每项测试记录为通过、失败、阻塞或未执行。涉及真实渠道的用例须单列验证环境，邮件替身和支付模拟结果不能代替真实投递或商户验收。各轮用例满足原故事及相关质量判据后，将报告、缺陷处理结果和未完成项汇入[迭代退出记录](iteration-plan.md#iteration-exit)。

| 轮次与提交 | 测试层次与故事或场景 | 测试人、日期与环境 | 预期与实际结果 | 结论与证据链接 | 缺陷 Issue、修复 PR 及复测结果 |
| --- | --- | --- | --- | --- | --- |
| | | | | | |

OpenAI Codex 辅助整理测试用例和核对追溯关系。测试执行、结果判定与签署由项目组据实记录。

## 邮箱认证测试追溯

SC-01／SC-19 的自动化用例、实现提交及实际结果见[认证追溯](email-auth-traceability.md)和[测试报告](../testing/email-auth-report.md)。第 7 课评审只适用于当时版本。
