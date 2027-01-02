# 同济大学校园论坛与站内私聊系统详细设计规约

| 项目 | 内容 |
| --- | --- |
| 版本 | DDD-1.1 · 2026-12-31 · 邮箱认证修订 |
| 实现核对基线 | [main · c6dd621](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/c6dd621b4f1b7cb8063c0c35cfc2891294a4e02c)，PR #90 已合并 |
| 设计依据 | [SRS 1.1](../requirements/software-requirements-specification.md)、[需求变更](../requirements/changes/)、[HLD-1.1](outline-design-specification.md)、[ADR-001～006](architecture-decisions.md) |
| 配套交付 | [部署图](../../models/design/deployment.svg) · [迭代计划 ITER-1.1](../development/iteration-plan.md) · [测试计划 TP-1.1](../development/test-plan.md) · [评审与签字](../reviews/lesson07-design-review.md) |

## 1. 范围与追溯

本规约将概要设计中的业务模块展开到页面、服务、数据所有者和事务边界。评审时，从下表定位需求，在第 3～5 节核对正常流程与失败后的数据状态，再按[测试计划](../development/test-plan.md#story-tests)复现。FR 和 UC 同号，原始映射见[分析追溯矩阵](../../models/analysis/traceability.md)。后续变更单独列出，保留已发布基线。

| 设计位置 | 用户故事 | FR／UC 或质量要求 | 基线之后的验收依据 |
| --- | --- | --- | --- |
| §3.1 身份与资料 | US-01、02、21 | 01、02、19 | [本站头像](../requirements/changes/CR-2026-12-11-us02-avatar.md)与[邮箱注册、重登和找回](../requirements/changes/CR-2026-12-31-email-auth.md) |
| §3.2 论坛 | US-03～09 | 03～09 | [发帖切片](../development/iteration-plan.md#first-slice)和跨板块举报范围 |
| §3.3 私聊 | US-10～14、18 | 10～14、18 | [事件协议](../../contracts/chat-events.md)及历史补齐 |
| §4.1 举报与公开治理 | US-15、16 | 15、16 | [撤回与定位](../requirements/changes/CR-2026-12-21-us15-report-management.md)、[按对象合并与通知](../requirements/changes/CR-2026-12-21-us16-report-groups.md)、[恢复展示](../requirements/changes/CR-2026-12-22-us16-content-history.md) |
| §4.2 平台管理 | US-17 | 17 | [第一阶段](../requirements/changes/CR-2026-12-23-us17-administration.md)后以[直接核查与板块删除](../requirements/changes/CR-2026-12-23-us17-workflow.md)、[人工改期](../requirements/changes/CR-2026-12-23-vip-administration.md)及[管理员相互保护](../requirements/changes/CR-2026-12-23-admin-peer-protection.md)为准 |
| §5 会员与支付 | US-22～28 | 20～26 | [外部接入约定](../development/external-integrations.md)和当前渠道实现 |
| §2～6 跨模块 | US-19、20 | NFR-01、02 | 服务端权限隔离、私聊可见延迟与数量核对 |
| §3.1、§5、§6 外部故障 | US-01、21、23、24、27、28 | NFR-03 | 失败可见、结果可核对、原有会话或权益受保护 |

[OpenAPI 1.1.0](../../contracts/openapi.yaml) 共 81 项操作，81 项 implemented、0 项 planned；原 OAuth 接口已移除，邮箱四接口及管理员套餐／订单操作已合入。实现标记不代表外部服务联调通过。认证依据 [#91](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/91)，测试证据见[报告](../testing/email-auth-report.md)。原第 7 课评审仅针对 DDD-1.0，邮箱修订见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。

## 2. 构件职责与协作

### 2.1 调用方向

下图的业务节点在同一个 Spring Boot 进程内。实线表示调用，虚线表示领域事件。页面在浏览器执行，物理节点和网络端口见[部署图](#deployment)。

```mermaid
flowchart TB
  UI["Vue 客户端"] --> Gate["安全与接入层"]
  Gate --> Forum["论坛"]
  Gate --> Chat["私聊"]
  Gate --> Gov["举报与治理"]
  Gate --> Auth["邮箱认证与会话"]
  Auth -->|UserService| User["账号与授权"]
  Auth -->|EmailCodeSender| SMTP["SMTP 邮件服务"]
  Gate --> User
  Gate --> Member["会员"]
  Gate --> Notifications["系统消息"]
  Gov -->|公开内容与板块| Forum
  Forum -.->|PostMoved 同事务| Gov
  Forum -->|ChatAccess| Chat
  Gov -->|ChatEvidence| Chat
  Gov -->|SystemNotifications| Notifications
  Gov -->|AccountAdministration| User
  Gov -->|MembershipAdministration| Member
  Forum -->|资料与授权| User
  Chat -->|资料与授权| User
  Chat -->|核对凭据版本| Auth
  User -.->|AccountRestricted 提交后| Chat
  Member -->|AccountPolicy| User
  Member -->|PaymentGateway| Pay["支付平台"]
```

图中省略共享读取边。论坛、私聊和管理列表通过 `MembershipReader.getBatch(ids, now)` 合成展示资料，同一批使用同一服务端时刻。权限由 `AccountPolicy` 读取当前账号和授权，金名、装扮、管理权限互相独立。

### 2.2 输入、输出和数据所有者

| 构件及代码入口 | 主要输入 → 输出 | 负责的数据和协作边界 |
| --- | --- | --- |
| [前端模块](../../frontend/src/modules/)与 [client.ts](../../frontend/src/api/client.ts) | 路由、表单、会话 → 页面、提交结果、可重试提示 | 复用 AppLayout、路由守卫、Pinia 和 UserAvatar。前端仅缓存展示状态，身份来自服务端 |
| [EmailAuthController](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/EmailAuthController.java)、[EmailAuthService](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/EmailAuthService.java) | 邮箱、用途、验证码或密码 → 取码回执、登录用户或重置结果 | auth 管理邮箱凭据、验证码及限流。SMTP 只负责投递，本站验证成功后建号或重置密码 |
| [SecurityConfiguration](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/SecurityConfiguration.java)、[ProfileService](../../backend/src/main/java/cn/edu/tongji/campusforum/user/ProfileService.java)、[AvatarService](../../backend/src/main/java/cn/edu/tongji/campusforum/user/AvatarService.java) | SESSION、本人资料或图片 → 当前用户、公开资料或头像地址 | Spring Session JDBC 管理会话。user 维护账号、头像、版主授权和管理互斥行 |
| [PostService](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/PostService.java) | 板块、筛选、帖子或评论 → 分页、详情、写入结果 | forum 管理板块、帖子、评论。对外提供 [ForumModeration](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/api/ForumModeration.java) 与 BoardAdministration |
| [ChatService](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatService.java)、[ChatSocketHandler](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatSocketHandler.java) | 对方、会话、请求键、文本或游标 → 会话、消息、历史窗口与推送 | chat 维护会话、消息、已读、拉黑、票据及 outbox。对外只提供受控的入口判断与证据快照 |
| [ReportService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/ReportService.java)、[ModerationService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/ModerationService.java) | 目标、证据选择、举报集合、理由 → 举报及公开处置结果 | moderation 持有举报、证据、审计。公开内容变更交给 forum |
| [AdminService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/AdminService.java)、[PrivateReportService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/PrivateReportService.java) | 管理者、对象、预期状态、操作 → 授权范围内的结果 | 调用账号、板块、会员服务。通过 AuditWriter 追加审计，由 [NotificationService](../../backend/src/main/java/cn/edu/tongji/campusforum/notifications/NotificationService.java) 写入作者通知并维护收件人的已读时间 |
| [MembershipOrderService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipOrderService.java)、[MembershipCheckoutService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipCheckoutService.java) | 套餐、渠道、请求键、设备类型 → 本人订单快照、跳转或扫码参数 | membership 持有套餐与订单，渠道适配器负责外部通信 |
| [PaymentResultService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/PaymentResultService.java)、[MembershipRenewalService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipRenewalService.java)、[MembershipDecorationService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipDecorationService.java) | 已核验交易、查询时刻、装扮代码 → 逐单发放结果与当前权益 | 交易、发放、权益和装扮由 membership 维护。外部模块经 MembershipReader 或 MembershipAdministration 访问 |

### 2.3 关键协作接口

以下为进程内 Java 签名，省略参数名。调用者传入的操作者 ID 来自本站会话。领域模块自行访问所属表，调用方不得取得对方的 Mapper。

| 提供方 | 方法与返回类型 | 调用约束 |
| --- | --- | --- |
| [AccountPolicy](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/AccountPolicy.java) | `lockUsers(Set<Long>) → Map<Long, UserBasic>` | 参与现有事务。公开资料读取不能替代账号锁 |
| [UserDirectory](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/UserDirectory.java) | `getBatch(Set<Long>) → Map<Long, UserBasic>` | 批量取得作者或对方资料，页面只接收允许展示的字段 |
| [MembershipReader](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/api/MembershipReader.java) | `getBatch(Set<Long>, Instant) → Map<Long, MembershipView>` | 服务端指定展示时刻，不产生发放或改期操作 |
| [ChatAccess](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/api/ChatAccess.java) | `canOpen(long, long) → boolean` | 只供作者入口判断，打开与发送再次授权 |
| [ChatEvidence](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/api/ChatEvidence.java) | `snapshotReceived(long, List<Long>) → MessageEvidence` | 限举报人选中的已收消息，拒绝越权或混合会话 |
| [ForumModeration](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/api/ForumModeration.java) | `snapshotForReport(long, ContentRef) → PublicEvidence`、`lockForModeration(long, ContentRef) → long` | 先锁相关账号，按实际板块复核。内容写入用 `applyAction(long, ContentRef, ContentAction, String)` |
| [AccountAdministration](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/AccountAdministration.java) | `setRestriction(long, long, boolean) → AdminUser`、`replaceRoles(long, long, RoleUpdate) → AdminUser` | 治理事务先取得管理互斥行和账号锁，再检查目标保护规则 |
| [MembershipAdministration](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/api/MembershipAdministration.java) | `adjustExpiry(long, long, ExpiryUpdate) → ExpiryChange` | 返回改期前后值，供治理在同一事务内审计 |
| [SystemNotifications](../../backend/src/main/java/cn/edu/tongji/campusforum/notifications/api/SystemNotifications.java) | `reportUpheld(long, long, String, long, String, String) → void` | 用作者、审计 ID、类型、对象、标签和理由生成一条通知 |

### 2.4 统一请求与事务规则

1. 浏览器先取 `GET /api/v1/auth/csrf`，写请求带返回的请求头名、token 和会话 Cookie。Spring Security 恢复身份，业务层校验账号、资源归属和当前授权。认证变更后重新取得 CSRF。支付平台专用的两个通知 POST 走第 5 节的独立验证。
2. 同步跨模块写入只调用[提供方服务](../development/implementation-contracts.md)，共享事务。需加账号锁时，由 [AccountPolicy.lockUsers](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/AccountPolicy.java) 按 ID 升序锁定，再锁业务资源。涉及管理互斥行的操作先取得该行，见 §4.2。user 内部资料修改直接锁本人行。
3. [ApiExceptionHandler](../../backend/src/main/java/cn/edu/tongji/campusforum/common/ApiExceptionHandler.java) 统一处理业务异常，页面按 `code` 分支。401 清理失效身份，403 提示无权操作或 CSRF 失败，非本人订单、非成员会话返回 404。409 要区分请求键冲突和资源已变化，先核对状态。保存失败回滚，页面保留可恢复的输入。
4. 区分数据库瞬态失败与客户端没收到确认。前者仅在事务回滚后有限重试。后者只有具备请求键或明确重放规则的操作才能自动重试，具体见下文。

## 3. 从登录到公开交流和私聊

### 3.1 登录、会话与资料

| 操作 | 处理顺序 | 失败与恢复 |
| --- | --- | --- |
| 验证码注册 | Spring Security 校验 CSRF，EmailAuthController 校验输入并调用限流服务。EmailAuthService 发码，注册时锁定验证码，同事务创建 app_user、email_credential 并消费码。SessionLoginService 轮换会话和 CSRF | SMTP 失败回滚新码；已注册邮箱申请注册码返回 409，重放已消费的码返回 400；错码次数和限流持久化，并发只建一账号 |
| 密码登录 | 根据规范化邮箱查询凭据，PBKDF2 校验密码，确认账号正常，轮换会话及 CSRF 并记录凭据版本 | 无需发信。密码错误与账号不存在统一返回 401，受限账号拒绝登录 |
| 找回密码 | 从 /forgot-password 提交重置码和新密码。先锁验证码再锁凭据，更新密码哈希和版本，消费码并删除旧 JDBC 会话。成功后回 /login | 未注册邮箱申请重置码返回 202 且不发信。重置后 EmailSessionVersionFilter 和私聊鉴权拒绝旧版本，资料、授权、会员及账号限制保留 |
| 现有会话 | `getCurrentUser` 恢复身份，`getPermissions` 获取当前管理范围，`logout` 使会话失效 | 退出或换号清除旧页面与聊天状态。开发入口 `createDevelopmentSession` 仅限 dev/test |
| 资料与头像 | `updateMyProfile` 一并保存本人昵称和校区，昵称去首尾空白后须为 2～40 个码点，校区取自枚举。`updateMyAvatar` 独立提交单个 JPEG/PNG，校验实际内容、文件 ≤ 2 MiB、宽高各 ≤ 4096，居中裁剪缩放至不超过 512×512 并重编码 PNG | 预览仅在本地，取消或离页释放临时地址。图片和版本化地址同事务替换，出错保留旧值。保存后统一刷新顶部与资料页，读取失败显示默认图标 |

### 3.2 帖子与评论

以 [PostComposer](../../frontend/src/modules/forum/PostComposer.vue) 提交 US-04 为例，页面通过 `listBoards` 和 `listCampuses` 提供选项，提交时禁用重复点击。

1. `createPost` 只接收 `title`、`body`、`boardId`、`campus`。标题去首尾空白后 1～120 个 Unicode 码点，正文 1～20000 个码点，保留换行，拒绝全空白。作者和时间由服务端确定。
2. `PostService.create` 在事务内锁当前账号、核验正常状态、锁启用板块、写入帖子并组装详情。提交成功进入详情，刷新或从广场重新打开仍可读。数据库回滚时无新帖。若确认丢失，先核对列表，避免无条件重发。
3. `listPosts` 将板块、校区与标题或正文的关键词条件取交集。列表、详情、评论均按当前可见性过滤，内容以纯文本呈现。新筛选结果不能被更早返回的旧请求覆盖。

| 后续操作 | 锁内判定与写入 | 冲突或不可见时 |
| --- | --- | --- |
| `createComment` | 锁账号、所属板块及父帖，重查板块归属、可见性和评论开关，保存作者及时间 | 与移动、隐藏、关闭评论或删除竞争时，按锁内状态决定，失败无新增评论 |
| `updatePost` | 按 ID 顺序锁原板块和目标板块，再锁帖并重查原属、可见性与作者。跨板块发布 PostMoved，由 [DatabaseReportScopeUpdater](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/DatabaseReportScopeUpdater.java) 同步更新帖子和评论的举报范围 | 事件处理失败时帖子和举报一起回滚，成功后按新板块复核治理权限 |
| `deletePost`、`deleteComment` | 锁定并确认本人归属后软删除，同作者重复删除返回 204 | 其他用户不能代删。父帖不可见时屏蔽其公开评论，证据和审计仍保留 |

### 3.3 私聊发送与恢复

[ForumByline](../../frontend/src/modules/forum/ForumByline.vue) 将帖子和评论作者链接至[公开资料页](../../frontend/src/modules/user/PublicProfilePage.vue)，由资料页复用 [StartChatButton](../../frontend/src/modules/chat/StartChatButton.vue) 发起私聊。`ChatAccess.canOpen` 给出入口可用性。`openConversation` 拒绝自聊，锁双方账号并检查双向拉黑。以排序后的账号对查找或创建唯一会话，首次创建同时写两条已读位置，接收者可以离线。

```mermaid
sequenceDiagram
  participant A as 发送页
  participant C as ChatService
  participant D as MySQL
  participant W as ChatSocketHandler
  participant B as 接收页
  A->>C: HTTP sendMessage（会话、固定请求键、原文）
  C->>D: 查成员，升序锁账号，复核双方状态与拉黑，锁会话
  C->>D: 按发送者与请求键查原消息
  alt 同键不同会话或正文
    C-->>A: 409 IDEMPOTENCY_CONFLICT
  else 同键同内容
    C-->>A: 返回原消息
  else 首次发送
    C->>D: 递增序号、写消息和双方 outbox，一起提交
    par 保存确认
      C-->>A: HTTP 返回已保存消息
    and 异步推送
      W->>D: 读已提交事件，复核持久会话及权限
      W-->>B: 有效连接接收 message.created
    end
  end
  opt 断线或发现序号缺口
    B->>C: listMessages（最后连续序号、固定水位）
    C-->>B: 按序返回窗口及后续游标
  end
```

- **写入。** 请求键为 UUID，正文长度为 1～2000 个 Unicode 码点且不能全为空白，原文参与比对。即使重试也先授权。采用 READ_COMMITTED，瞬态数据访问异常最多尝试三次。事务回滚时消息、序号和 outbox 都不生效。拉黑和发送共享双方账号锁，任一方向拉黑均阻止新消息，解除仅移除本人方向，原成员仍可读取历史。
- **连接。** `createSocketTicket` 返回绑定 SESSION 的 30 秒一次性票据。[握手](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatSocketConfiguration.java) 校验精确 Origin、`campus-chat.v1` 和票据。WebSocket 仅推送，约每 200 ms 尝试处理 outbox，每 20 秒心跳，退出或过期关闭 4401，账号受限关闭 4403。`delivered_at` 仅表示投递处理，不能推断页面已显示。
- **补齐。** [timeline.ts](../../frontend/src/modules/chat/timeline.ts) 和 [store.ts](../../frontend/src/modules/chat/store.ts) 合并 HTTP 与事件并去重。已连续到 5，先见 7 时仍从 `afterSequence=5` 补齐，后续页传首轮 `highWatermark` 为 `throughSequence`。收到 6 才能越过缺口。翻旧页用互斥的 `beforeSequence`，换号后丢弃旧请求和连接回调。
- **已读。** 页面可见且消息实际显示后才提交 `markConversationRead`。已读位置只前进，未读以服务端统计的对方消息为准，避免用最近一页推算总数。重复推送、后台接收和查看举报选择集都不应跨过未读消息。

## 4. 举报与治理

### 4.1 举报生命周期与公开处置

| 阶段 | 输入与判定 | 持久化和失败结果 |
| --- | --- | --- |
| 提交 | `createReport` 锁举报人账号，公开对象经 `ForumModeration.snapshotForReport` 取证。私信经 [ChatEvidence.snapshotReceived](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/api/ChatEvidence.java) 只取本人收到、同一会话和发送者的 1～20 条指定消息，目标必须在其中 | 同一举报人已有 OPEN 的同一公开对象或私信选择集有交集时，整次拒绝并返回 `REPORT_ALREADY_PENDING`。否则原子保存 OPEN 和最小证据 |
| 本人查询 | `listMyReports`、`getMyReport` 只查本人未删除记录。公开目标重查可见性，私信经 `getMyReportMessages` 按 sequence 返回所选集合 | 页面隐藏内部编号，不补取中间消息。失去公开访问权时撤去原文链接，原始证据保留 |
| 撤回、个人删除 | `withdrawMyReport` 与处置竞争同一举报行，只有 OPEN 可撤回。对 WITHDRAWN、RESOLVED、REJECTED 才允许 `deleteMyReport` | 撤回记录时间并清除旧分派，退出管理队列。删除只设 `reporter_deleted_at`。重复操作按本人及当前状态处理，不删除证据 |
| 公开核查 | `listModerationReports` 按帖子或评论聚合，`getReportedTarget` 展开未撤回原因。版主限当前授权板块，管理员可核查全站公开内容 | 跨板块拒绝，撤回原因不可见，不能从此入口取得私信证据 |
| 批量处置 | `resolveReportedTarget` 锁涉及账号、当前板块、内容及举报，复核权限与完整 OPEN 集合。成立调用 `ForumModeration.applyAction` 隐藏，驳回保留原内容 | 集合变化返回 409 `REPORT_SET_CHANGED`。同批、同动作和理由重放复用结果。批次结案、内容、审计与成立时的一条作者通知同事务，任一步失败全部回滚 |
| 直接管理 | `listContentActions` 和 `getManagedContent` 供复核。`moderateContent` 支持隐藏、开关评论及恢复。恢复须匹配最近隐藏审计 `expectedHideAuditId`，且内容仍为 HIDDEN、板块和父帖可见 | 旧版本返回 409 `CONTENT_STATE_CHANGED`。DELETED 永不恢复。恢复追加审计，不重开举报、不重复通知、不顺带恢复其他隐藏评论 |

系统消息使用收件人和来源审计 ID 去重。列表、未读数和标读都校验收件人，重复标读保持结果。公开成立通知不包含举报人身份，私信成立通知与全站审计不含私信正文或核查自由文本。

### 4.2 管理员与私信证据

管理入口的 `AdminService.execute` 在事务内复核 `requireAdministrator`。角色替换、限制或恢复账号、删除板块、私信处置等需要串行协调的写操作先锁 `administration_guard` 固定行，再按 ID 升序锁相关账号，最后锁板块或举报。人工改期按账号 → 权益顺序，与付款发放一致。

- **私信处置。** `listPrivateReports` 只提供元数据。正常管理员经 `getReportEvidence` 直接核查指定举报的快照，每次读取留审计，旧分派列不参与授权。`resolveReport` 只能驳回或成立并限制账号。结论、限制、审计及成立通知一起提交，提交后由 chat 处理 AccountRestricted 关闭连接。两个管理员并发处理只能产生一个结论，仅同一处理者的相同请求可重放。
- **账号与交接。** `updateRoles`、`updateRestriction` 在锁内检查目标，不能限制本人，也不能修改其他管理员的角色、范围或限制状态，私信处置同样受限。至少保留一名正常管理员。本人撤权成功后刷新权限并离开后台。失去管理员资格或账号受限后，后续证据请求立即拒绝。
- **板块。** `deleteBoard` 只允许已停用板块。软删除、清理版主范围和审计同事务，重复删除不重复记账。保留历史内容与引用，禁止重新启用或复用板块代码。
- **人工改期。** `adjustMembershipExpiry` 调用 [MembershipAdministration.adjustExpiry](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/api/MembershipAdministration.java)，限本人或非管理员目标。旧值 `expectedExpiresAt` 不符返回 409 `MEMBERSHIP_STATE_CHANGED`，新值为空表示以服务端当前时刻终止。期限变化和前后值审计一起提交，不改历史订单、交易、逐单发放或装扮选择。
- **后续管理操作。** 套餐维护和管理端只读订单查询由治理入口复核管理员身份，再委托会员服务。套餐变更应记录理由和审计，既有订单快照保持原值。查询不得提供手动置支付成功的途径。

## 5. 会员、支付与恢复

### 5.1 订单与渠道交互

1. `createOrder` 锁购买者，按本人和 `clientRequestId` 查重。同键同套餐同渠道返回原单，参数冲突返回 409。新请求确认渠道可用、锁在售套餐，保存价格、币种和天数快照，创建 PENDING。浏览器不能指定购买者、价格或支付结果。
2. `checkoutOrder` 仅接收设备类型。短事务核对购买者、PENDING、截止时间和产品开关，先提交 `provider_request_started`，再于事务外生成支付参数或调用渠道。模式禁用时不写标记，渠道失败保留原单及已写标记，使用原单号重试。
3. [支付宝](../development/us23-alipay-checkout.md) 的桌面和移动网站支付均返回跳转地址。[微信支付](../development/us24-wechat-pay-checkout.md) 的 Native 返回二维码内容，H5 返回跳转地址。关闭二维码不等于关单。浏览器回跳只触发本人订单复查。
4. `listOrders`、`getOrder` 读本人快照，其他购买者访问返回 404。`refreshOrder` 在单实例按人和订单每 5 秒限一次，429 按 `Retry-After` 等待。订单的 `grantedUntil` 表示当次发放后的期限，`getMyMembership` 返回当前总期限。

### 5.2 可信结果与幂等发放

[支付通知入口](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/PaymentNotificationController.java) 仅对支付宝和微信各自的通知 POST 免本站会话及 CSRF。支付宝核验表单签名，微信支付核验原始请求、时间和平台标识后解密。查单响应同样需要受信验证。无论来源，只有匹配应用、商户、渠道、订单、金额、币种和交易标识的成功结果才能发放。

| 到达的事实 | `PaymentResultService` 的处理 | 重试或竞态 |
| --- | --- | --- |
| 未通过验证或订单不匹配 | 拒绝，事务内发现冲突则回滚 | 重放也须重新验证，不能放宽条件 |
| 等待支付、超时或结果不明 | 保留已保存状态，无新增权益 | 本人再次查单或由后台补偿，超时本身不证明支付失败 |
| 确认关闭 | 仅关闭仍待支付的订单 | 不覆盖已成功状态。已关闭订单迟到的可信成功仍进入发放流程 |
| 首次可信成功 | 锁购买者 → 权益 → 订单 → 核验交易，保存交易并调用 `applyVerifiedOrder`，逐单发放、总期限和订单一起提交 | 同一渠道及商户的交易号不能关联另一订单。瞬态数据库失败最多尝试三次，每次新事务，提交后才向渠道应答成功 |
| 同单同交易重复成功 | 复用已保存结果，不增加期限 | 通知、查单并发也只发一次，旧单重放不覆盖人工改期。不同成功订单各自累加 |

通知应答以事务结果为准。支付宝成功返回 200 和 `success`，核验失败返回 200 和 `failure`，保存失败返回 500 和 `failure`。微信支付成功返回空正文 204，核验失败与保存失败分别返回 400、500 及 `FAIL`。

[恢复服务](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipOrderRecoveryService.java) 处理主动关闭和过期补偿。未发起渠道请求的订单可在锁内本地关闭，已发起的订单先查单再决定是否向渠道关单。关单提示已付款时再查，未确认则保留原状态。[后台任务](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipOrderReconciliationScheduler.java) 默认每 60 秒扫描一批至多 50 笔已过期的待支付订单，单笔失败留待后续重试。

### 5.3 到期与展示

每笔新发放计算 `max(原到期时刻, 发放时刻) + 快照天数 × 24 小时`，无原期限时从发放时刻起算。服务端以 UTC 记录时刻，界面按北京时间显示。仅 `now < expiresAt` 时提供金名与有效装扮。设置专属装扮须有有效权益且代码在平台目录内，清除仅移除选择。到期停用展示，保留普通交流、独立管理授权及已存选择。

<a id="deployment"></a>

## 6. 部署与运行边界

![生产目标部署图，浏览器和支付通知经主机 HTTPS 入口进入 Nginx，单实例 Spring Boot 使用内网 MySQL 与持久卷](../../models/design/deployment.svg)

[可编辑图源与大图](../../models/design/deployment.html) · [部署说明](../deployment.md) · [Compose 服务](../../deploy/compose.yaml) · [Nginx 路由](../../deploy/nginx.conf) · [prod 配置](../../backend/src/main/resources/application-prod.yaml)

### 6.1 节点、制品与通信

| 发起方 → 目标 | 协议与位置 | 约束与检查点 |
| --- | --- | --- |
| 电脑或手机浏览器 → 服务器 HTTPS 入口 | 公网 HTTPS / WSS，默认 443，同一站点 | Dokploy Traefik 管理域名、证书及 TLS 终止，80 用于 HTTP 跳转与证书验证。SESSION 使用 Secure、HttpOnly、SameSite=Lax。入口保留 Origin 与升级头，日志排除票据和授权参数 |
| HTTPS 入口 → web | Traefik 经 `dokploy-network` 访问 `web:80`，无宿主端口映射 | Dokploy Domains 只绑定 web，保留项目 default 网络。[前端镜像](../../frontend/Dockerfile) 将 Vue 构建产物放入 Nginx，页面路由回退到 index.html。后端重建时同步重建 web，刷新上游地址 |
| web → backend | Compose 内网 `http://backend:8080/api/`，事件路径 `/api/v1/chat/events` 升级为 WebSocket | 透传 Upgrade、Connection，读超时 65 秒。APP_PUBLIC_ORIGIN 等于浏览器实际来源。普通请求上限 1 MiB，头像路径 3 MiB，应用仍限制文件 2 MiB |
| backend → db → 卷 | [Java 21 单实例](../../backend/Dockerfile) 运行 `/app/app.jar`，JDBC 连接 `db:3306/campus_forum`，`mysql-data` 挂载到 `/var/lib/mysql` | MySQL 8.4.8 健康检查通过后启动后端，Flyway 迁移。会话、业务数据、头像和 outbox 持久化。8080 与 3306 无宿主机端口映射 |
| 浏览器、后端 ↔ 外部平台 | 浏览器参与支付跳转，后端以 SMTP/TLS 发验证码、HTTPS 查单／关单；支付通知经统一 HTTPS 入口 | 邮件用户在本站输入码，不存在登录回调。密钥后端注入；真实邮件与支付分别验收 |

### 6.2 数据与故障边界

[Flyway V1～V19](../../backend/src/main/resources/db/migration/) 共创建 28 张运行表。V17 为管理员查单索引，V18 为套餐软删除，V19 新增邮箱凭据、验证码及认证限流。HLD 的 SQL 快照同步认证部分，其他业务域仍是设计范围；真实建库和升级仅执行 Flyway，旧迁移不覆写。

- **单实例故障。** 进程内连接表和投递任务只服务一个后端实例。重启后浏览器重新取票，以永久历史填补空缺，支付按原单核对。扩容前需解决连接路由、任务协调及跨实例限流。单机和单数据卷仍有故障风险，部署验收须验证备份可还原。
- **环境隔离。** 本地使用 Vite 5173 → 后端 8080，开发和独立测试库端口为 3307、3308。prod 禁止开发登录和支付替身，真实渠道凭据、日志和测试数据分开。微信 H5 当前客户端 IP 为固定回环值，商户联调前须核验代理和真实客户端 IP 的取得方式。
- **验证。** 对照[部署验收用例](../development/test-plan.md#deployment-tests)确认 HTTPS、静态路由、票据握手、重启恢复、端口暴露和外部失败反馈。部署图表示目标环境，单机开发结果单独记录。

## 7. 评审与变更

| 版本 | 日期 | 变更范围 |
| --- | --- | --- |
| DDD-0.1 | 2026-12-23 | [课前草稿 · PR #74](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/74)，构件划分、关键流程、事务与异常 |
| DDD-1.0 | 2026-12-28 | 补齐需求追溯、治理增量、支付恢复、部署图和验证入口，按当前 main 核对实现状态 |
| DDD-1.1 | 2026-12-31 | 邮箱认证构件、事务与会话撤销；V19 及当前接口状态，原签字仅对应旧版 |
| DDD-1.1 校订 | 2027-01-02 | 按基线 OpenAPI 更正操作总数，补充邮件投递与凭据版本调用，区分重复申请注册码和重放已消费验证码 |

本版与部署图、迭代及测试计划一并提交[第 7 课评审单](../reviews/lesson07-design-review.md)。需求变更先关联 Issue 和变更记录，接口变化先更新契约，再同步实现、测试、本文及图件。签署后以合并提交固定评审版本。OpenAI Codex 辅助整理和静态核对，评审结论与签字由成员本人填写。
