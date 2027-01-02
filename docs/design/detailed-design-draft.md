# 第 7 课课前：构件级详细设计草稿

> 历史草稿：保留第 7 课课前的过程记录，不作为当前实施依据。现行内容见[定稿](detailed-design-specification.md)；其中旧 OAuth 方案已由 CR-2026-12-31 的邮箱认证替换。

> 本文保留 DDD-0.1 的课前基线。当前设计、部署图和签字入口见[现行详细设计规约](detailed-design-specification.md)。

| 项目         | 内容                                                                                                                                                                                                                        |
| ------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 版本         | DDD-0.1，2026-12-23，草稿                                                                                                                                                                                                   |
| 范围         | 构件职责、调用关系、关键操作、事务与失败处理；配套[迭代计划草稿](../development/iteration-plan-draft.md)                                                                                                                    |
| 实现核对基线 | `main` 的 `efd7517741be064822c58a58260b7e44ad8cbf97`                                                                                                                                                                        |
| 设计输入     | [概要设计草稿](outline-design-specification.md)、[接口设计](interface-design.md)、[SRS 1.0](../requirements/software-requirements-specification.md)、[US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md) |

## 1. 设计范围

本稿展开业务构件的职责、接口、调用顺序、事务和失败处理。HTTP 字段、错误码与实现标记以 [OpenAPI](../../contracts/openapi.yaml) 为准。

文中“已有实现”指基线中已有相应代码；“待接入”表示契约或设计已给出，生产链路尚未完成。

## 2. 构件划分与调用关系

后端保持分层的模块化单体。下图表示一个应用进程内的代码构件和调用方向，不表示服务器部署拓扑。箭头上的接口由被调用模块提供，调用者不访问对方 Mapper／Repository。

```mermaid
flowchart TB
    UI["Vue 页面、路由、Pinia 与 API client"]
    Entry["Spring Security / Controller / WebSocket 握手"]
    Profile["ProfileService / AvatarService"]
    Forum["PostService"]
    Chat["ChatService / ChatTickets / ChatSocketHandler"]
    Reports["ReportService / ModerationService"]
    Member["MembershipOrderService / MembershipRenewalService"]
    Policy["AccountPolicy / UserDirectory"]
    UserData["user 内部 ProfileMapper / AvatarMapper"]
    Rights["MembershipReader"]
    Notify["AuditWriter / SystemNotifications"]
    UI --> Entry
    Entry --> Profile
    Entry --> Forum
    Entry --> Chat
    Entry --> Reports
    Entry --> Member
    Profile --> UserData
    Forum --> Policy
    Chat --> Policy
    Reports --> Policy
    Member --> Policy
    Forum -->|会员展示读取| Rights
    Chat -->|会员展示读取| Rights
    Forum -->|ChatAccess| Chat
    Reports -->|ChatEvidence| Chat
    Reports -->|ForumModeration| Forum
    Reports --> Notify
```

各构件通过本模块的数据访问对象使用同一 MySQL 数据源；Spring Session JDBC 另负责本站会话。治理包含举报和处置两个职责：`ReportService` 保存举报与最小证据，`ModerationService` 核验管理范围并协调内容变更、审计和通知。会员展示读取与支付写入分开，避免论坛或私聊为显示金名而依赖下单流程。

### 2.1 构件清单

后端路径均相对于 `backend/src/main/java/cn/edu/tongji/campusforum/`。

| 构件及落点                                                                                                                                                                                                                                             | 输入与输出                                                 | 负责的规则／状态                                                       | 依赖和数据归属                                                                                     |
| ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ---------------------------------------------------------- | ---------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------- |
| [安全入口](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/SecurityConfiguration.java)、`auth/AuthController`                                                                                                                               | SESSION、CSRF、当前用户响应                                | 先认证再访问业务；退出使持久会话失效；prod 禁止开发登录                | auth/user 及 Spring Session；QQ／微信适配仍待接入                                                  |
| [ProfileService](../../backend/src/main/java/cn/edu/tongji/campusforum/user/ProfileService.java)、[AvatarService](../../backend/src/main/java/cn/edu/tongji/campusforum/user/AvatarService.java)                                                       | 本人资料修改、图片输入／公开资料                           | 昵称／校区校验；头像格式、尺寸、重编码；失败保留原值                   | 仅 user 访问用户和头像数据，公开资料不返回渠道凭据                                                 |
| [PostService](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/PostService.java)                                                                                                                                                            | `actorId`、查询／帖子／评论输入；分页或详情                | 作者取会话身份；板块、内容可见性和本人编辑／删除校验；正文按纯文本展示 | `AccountPolicy`、`UserDirectory`、`MembershipReader`、`ChatAccess`；forum 数据由本模块 Mapper 维护 |
| [ChatService](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatService.java)                                                                                                                                                             | `actor`、目标／会话 ID、请求键、原文；会话／消息／历史窗口 | 双方唯一会话、成员权限、拉黑、消息连续序号、幂等和已读位置             | 通过 `AccountPolicy` 加账号锁；仅 `ChatRepository` 访问私聊六表                                    |
| [ChatTickets](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatTickets.java)、[ChatSocketHandler](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatSocketHandler.java)                                                     | 绑定 SESSION 的一次性票据；只读事件输出                    | Origin、子协议、票据消费；逐帧会话／账号复核、心跳、outbox 投递尝试    | 持久会话、私聊票据和 outbox；在线连接注册表在单进程内                                              |
| [ReportService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/ReportService.java)                                                                                                                                                   | 举报对象、理由、指定消息 ID；本人举报及证据                | 校验可举报对象、待处理重叠、撤回／删除状态；只保留相关证据             | `ForumModeration`／`ChatEvidence`；moderation 保存举报及快照                                       |
| [ModerationService](../../backend/src/main/java/cn/edu/tongji/campusforum/moderation/ModerationService.java)                                                                                                                                           | 管理者、内容引用、待处理批次／理由；处理结果               | 授权板块、待处理集合变化检查、隐藏／恢复及并发重放；不恢复已删除内容   | 内容写入委托 `ForumModeration`；同事务调用 `AuditWriter` 与 `SystemNotifications`                  |
| [MembershipOrderService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipOrderService.java)                                                                                                                                 | 本人、套餐、渠道、请求键；订单快照                         | 服务端读取价格和天数；同键重放；下单不发权益                           | 账号、套餐及订单锁；套餐／订单由 membership 维护                                                   |
| [MembershipRenewalService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipRenewalService.java)、[DatabaseMembershipReader](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/DatabaseMembershipReader.java) | 已核验订单／查询时刻；发放后期限／展示权益                 | 同单只发放一次；不同成功订单累加；到期不提供金名和生效装扮             | 发放要求调用方已有事务；真实支付核验仍待渠道接入                                                   |

### 2.2 跨模块接口与事务要求

下列签名来自现有 `api` 目录。参数中的 `actorId` 由服务端会话确定，不从用户提交的作者／角色字段取值。返回对象的完整字段见对应 Java 定义与契约。

| 接口与已有签名                                                                                                                                                                                                                                | 调用位置及约束                                                                 |
| --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------ |
| [AccountPolicy](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/AccountPolicy.java)：`lockUsers(Set<Long>)`、`requireActive(long)`、`requireBoardModerator(long, long)`、`requireAdministrator(long)`                          | 锁操作必须参加已有事务，按 ID 升序锁定；权限每次从数据库读取，VIP 不授予管理权 |
| [UserDirectory](../../backend/src/main/java/cn/edu/tongji/campusforum/user/api/UserDirectory.java)：`getBatch(Set<Long>)`                                                                                                                     | forum/chat 等批量读取公开用户资料；普通查询不替代并发账号锁                    |
| [MembershipReader](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/api/MembershipReader.java)：`get(long, Instant)`、`getBatch(Set<Long>, Instant)`                                                                          | 组合展示时统一传入服务端时刻；不更改管理权限                                   |
| [ChatAccess](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/api/ChatAccess.java)：`canOpen(long, long)`                                                                                                                           | 帖子作者入口判断；实际打开／发送仍在 chat 再授权                               |
| [ChatEvidence](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/api/ChatEvidence.java)：`snapshotReceived(long, List<Long>)`                                                                                                        | 举报只取本人收到的 1—20 条指定消息，要求同一发送者／会话；不返回整段私聊       |
| [ForumModeration](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/api/ForumModeration.java)：`snapshotForReport(long, ContentRef)`、`lockForModeration(long, ContentRef)`、`applyAction(long, ContentRef, ContentAction, String)` | 内容归 forum；治理方先取得所需账号锁，内容变更参加调用方事务                   |
| [SystemNotifications](../../backend/src/main/java/cn/edu/tongji/campusforum/notifications/api/SystemNotifications.java)：`reportUpheld(long, long, String, long, String, String)`                                                             | 举报成立后的系统通知参加处置事务；用户端不提供创建系统通知的接口               |

## 3. 关键操作的处理顺序

### 3.1 发布与修改公开内容

`PostController`／`ContentDeletionController` 只提取身份、解析输入和转换 HTTP 响应，业务规则集中在 `PostService`。

1. 开始事务，锁操作者账号并核验正常状态。
2. 发布时核验并锁定启用板块，使用服务端账号及时间保存帖子。编辑／删除时先读取受锁保护的归属与当前状态，不能只相信页面上曾显示的权限。
3. 评论先锁父帖并复核所属板块、可见性和评论开关；正文写入本次事务。隐藏或删除父帖后，普通详情和公开评论读取按 forum 可见性规则处理。
4. 组装公开作者资料及会员展示信息，事务提交后返回结果。数据库瞬时并发失败仅在回滚后重试；HTTP 确认丢失不等于可以无条件再发一篇帖子。

前端落点为 [PostComposer](../../frontend/src/modules/forum/PostComposer.vue)、[PostArticle](../../frontend/src/modules/forum/PostArticle.vue)、[PostComments](../../frontend/src/modules/forum/PostComments.vue) 和 [ForumByline](../../frontend/src/modules/forum/ForumByline.vue)。作者私聊入口复用 [StartChatButton](../../frontend/src/modules/chat/StartChatButton.vue)，论坛不直接写私聊表。

### 3.2 私聊发送、推送与补齐

```mermaid
sequenceDiagram
    participant A as 发送页面
    participant C as ChatController
    participant S as ChatService
    participant P as AccountPolicy
    participant D as MySQL
    participant W as ChatSocketHandler
    participant B as 接收页面
    A->>C: POST 消息（固定请求键、原文）
    C->>S: send(actor, conversationId, key, body)
    S->>P: 在事务内按账号 ID 升序锁定双方
    S->>D: 复核成员、账号、双向拉黑，锁定会话
    alt 已有同键同会话同原文
        D-->>S: 原消息
    else 首次合法发送
        S->>D: 连续序号、消息、双方 outbox 同事务保存
    end
    S-->>C: 事务提交后的消息
    C-->>A: HTTP 保存确认
    W->>D: 轮询已提交 outbox
    W->>D: 复核持久 SESSION、账号与参与关系
    alt 接收者有有效在线连接
        W-->>B: message.created
    else 离线或连接失效
        Note over B,D: 恢复连接后从永久历史补齐
    end
    B->>C: 按最后连续 sequence 分页取历史
    Note over B: 合并去重；实际显示且页面可见后标读
```

设计要点与代码落点：

- `ChatService.send` 以 `(sender_id, client_request_id)` 去重。同键但正文或会话不同返回冲突；已保存消息重试也要先验证当前发送权限。账号锁、会话锁、消息和 outbox 属于同一写事务，使用 `READ_COMMITTED`，防止等待锁期间保留旧快照。正文按 Unicode 码点校验 1—2000，保留原文。
- `ChatSocketConfiguration` 校验准确 Origin、`campus-chat.v1`、有效 SESSION 与 30 秒一次性票据。HTTP 负责业务写入，WebSocket 仅输出事件；退出／过期关闭 4401，账号受限关闭 4403。
- `ChatSocketHandler` 每 200ms 尝试投递 outbox，每 20 秒心跳。`delivered_at` 是投递处理标记，不是接收页面的显示确认；离线、重连或重复事件由永久历史和前端去重恢复，不能宣称 WebSocket 恰好投递一次。
- [Timeline](../../frontend/src/modules/chat/timeline.ts) 与 [store](../../frontend/src/modules/chat/store.ts) 只推进连续序号。见到 7 而缺 6 时继续补齐，分页固定首轮 `highWatermark`，避免追赶新消息而漏页。最新 50 条窗口不能推算全量未读，已读使用服务端计数；旧账号响应、错误和 socket 回调按 generation 隔离。
- 在线连接表只在一个后端进程中。本轮沿用单实例约束；扩为多实例前，需要另行解决连接路由和投递协调。

### 3.3 举报证据与公开内容处置

| 步骤           | 构件与规则                                                                                                                           | 失败时的结果                                                         |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------ | -------------------------------------------------------------------- |
| 提交举报       | `ReportService.create` 锁举报者账号；调用 `ForumModeration.snapshotForReport` 或 `ChatEvidence.snapshotReceived`；保存举报及相关证据 | 对象无权访问、消息选择无效或待处理举报重叠时拒绝；不返回无关私聊正文 |
| 查看队列／证据 | `ModerationService` 复核账号和管理板块，按公开内容聚合举报；证据查看留审计                                                           | 跨板块拒绝；版主公开内容入口不授予读取私聊证据的权限                 |
| 处理待办       | 锁定当前目标与待处理举报，核对提交的举报 ID 集合；委托 forum 隐藏，写入处理结果、审计及成立通知                                      | 集合变化返回冲突，前端刷新后重新核查；相同已提交批次才可作为幂等重放 |
| 恢复内容       | 比较期望的隐藏审计记录及当前内容／父帖／板块状态                                                                                     | 不恢复已删除内容；隐藏操作或可见性已变化时返回冲突                   |

成功的内容处置、处理结果、审计与系统通知在同一数据库事务内提交。`AuditWriter.append` 和 `NotificationService.reportUpheld` 均要求已有事务；通过治理服务协调，不由页面分别调用多个写接口拼接一次处置。管理员完整治理能力仍按各故事和契约补齐。

### 3.4 订单快照与可信交易发放

已有实现分为两段：`MembershipOrderService.createOrder` 创建订单快照，`MembershipRenewalService.applyVerifiedOrder` 处理已核验交易的权益发放。二者之间的真实支付适配尚待接入；创建待支付订单不会续费。

1. 下单事务先锁用户，按用户及请求键查重，再核验渠道可用性、锁套餐并保存服务端价格／天数快照。重放相同请求返回原订单，不以当前套餐价格重算历史订单。
2. 真实渠道接入后，在数据库事务外完成平台通信与可信结果核验。服务端核对渠道、应用／商户、订单、金额、币种及成功状态，前端“支付成功”不触发发放。
3. 可信交易写入与 `applyVerifiedOrder(orderId)` 必须参加同一事务。发放构件依次锁用户、权益和订单／交易；复核匹配关系，计算 `max(原到期时间, 发放时间) + 订单快照天数`，按 UTC 的 24 小时天数累加。
4. 同单重放返回当次发放期限；不同成功订单分别累加。发放记录、用户总期限、订单结果原子更新，失败回滚后可重试。
5. `MembershipReader` 按 `now < expiresAt` 提供展示权益，到期后金名和生效装扮停用，普通交流与独立管理授权保留。

[PaymentChannels](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/PaymentChannels.java) 当前仅在 dev/test 提供下单演示开关，生产不得据此宣称渠道已可支付。[US-26 实现说明](../development/us26-vip-renewal.md)也明确：测试构造的已核验交易不替代真实支付核验。

## 4. 待接入构件的设计边界

QQ／微信登录及支付宝／微信支付按[外部接入约定](../development/external-integrations.md)实施。待接入构件的职责如下。

| 拟接入构件     | 输入／输出职责                                                               | 与本站业务的边界                                                                                                                   |
| -------------- | ---------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------- |
| 登录渠道适配器 | 授权码与回调上下文输入，输出经平台核验的渠道身份                             | 回调服务先校验浏览器绑定的一次性 state，再使用渠道、应用及用户标识定位账号；重复授权保留本站昵称、校区和头像，不按同名自动合并账号 |
| 支付渠道适配器 | 本人订单快照输入，输出支付参数；原始通知／查单响应输入，输出经核验的支付事实 | 网络调用不占用订单写事务；通知／查单必须共享同一套订单匹配和幂等发放逻辑，不能各自增加会员天数                                     |
| 管理员操作服务 | 管理动作、目标及理由输入，输出执行结果和审计标识                             | 先核验管理员权限，再调用数据所属模块的服务；账号限制、板块及套餐操作不能跨模块直接改表                                             |

拟接入服务沿用现有 OpenAPI 和事件契约中的 HTTP 路径、Schema、回调与错误规则；具体类名和签名在实现时确定。

## 5. 数据、异常和验证落点

### 5.1 数据约束与并发

现有 Flyway 迁移为 V1—V12，见[迁移目录](../../backend/src/main/resources/db/migration)。目标 ER／SQL 快照与实际建库脚本分别维护，不能把设计快照当成已经运行的迁移。

| 业务不变量                     | 保证方式                                           | 相关代码或迁移                                                                                                             |
| ------------------------------ | -------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| 一对用户只有一个会话           | 排序双方 ID、唯一约束、同序账号锁                  | `ChatService.open`；[V5](../../backend/src/main/resources/db/migration/V5__reliable_chat.sql)                              |
| 消息不重复，序号不跳过回滚     | 发送者／请求键唯一；消息、会话序号、outbox 同事务  | `ChatService.send`；V5                                                                                                     |
| 拉黑与发送有确定先后           | 双方账号锁先于会话锁；解除仅删本人方向             | `ChatService.block/send`                                                                                                   |
| 评论写入服从父帖当前状态       | 锁父帖后重查板块、可见性及评论开关                 | `PostService.createComment`；[V6](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)                       |
| 举报仅保存相关证据             | 受控快照、提交者锁、待处理重叠检查、同事务保存     | `ReportService.create`；[V7](../../backend/src/main/resources/db/migration/V7__moderation_reports.sql)                     |
| 公开处置不留下半次通知         | 处理、内容变更、审计和通知共用事务；重核待处理批次 | `ModerationService.resolve`；[V10](../../backend/src/main/resources/db/migration/V10__report_groups_and_notifications.sql) |
| 历史订单不随套餐变化           | 订单保存服务端价格、币种和天数快照                 | [V11](../../backend/src/main/resources/db/migration/V11__membership_plans_and_orders.sql)                                  |
| 同单只发一次，不同订单分别累加 | 用户锁、逐单发放记录、条件更新和总期限同事务       | `MembershipRenewalService`；[V12](../../backend/src/main/resources/db/migration/V12__membership_renewals.sql)              |

锁顺序应在同一业务链中保持一致。跨模块业务通过 `AccountPolicy.lockUsers` 按账号 ID 升序加锁，之后再锁所属业务资源；user 内部的资料和头像事务直接使用本模块 `ProfileMapper.lock` 核验并锁定本人账号。数据库瞬时并发异常的有限重试不绕过业务权限，也不替代客户端请求键。

### 5.2 失败反馈

| 触发条件                               | 处理原则                                                      |
| -------------------------------------- | ------------------------------------------------------------- |
| 未登录／会话失效                       | HTTP 401；实时连接撤销；前端清理当前账号状态并重新认证        |
| 账号受限、无管理权、缺少 CSRF          | 按契约返回 403 或对应业务状态；目标受限等冲突以各接口契约为准 |
| 会话／本人订单／举报不存在或不属于本人 | 按资源契约返回 404，拒绝响应不带无权查看的数据                |
| 请求键冲突、目标状态或处理批次变化     | 409；提示刷新或保留原请求重试，不覆盖他人的新状态             |
| 渠道尚未配置或第三方失败               | 明确不可用或可重试状态；不伪造登录／支付成功，不提前发放权益  |
| 数据库写入失败                         | 整个业务事务回滚；页面保留可恢复输入，不显示已保存            |

统一响应结构由 [ApiError](../../backend/src/main/java/cn/edu/tongji/campusforum/common/ApiError.java) 与 [ApiExceptionHandler](../../backend/src/main/java/cn/edu/tongji/campusforum/common/ApiExceptionHandler.java)维护。头像、公开内容、私聊及订单的具体状态码保持现有契约，不能只凭前端隐藏按钮判定授权。

### 5.3 验证入口

测试策略和每轮验收见[迭代草稿第 4 节](../development/iteration-plan-draft.md#4-测试与验收安排草稿)。可复用的现有用例包括：

- [PostCreateIT](../../backend/src/test/java/cn/edu/tongji/campusforum/PostCreateIT.java)、[CommentCreateIT](../../backend/src/test/java/cn/edu/tongji/campusforum/CommentCreateIT.java)、[ContentDeletionIT](../../backend/src/test/java/cn/edu/tongji/campusforum/forum/ContentDeletionIT.java)：作者、父帖状态及可见性。
- [ChatIT](../../backend/src/test/java/cn/edu/tongji/campusforum/ChatIT.java)、[ChatSocketIT](../../backend/src/test/java/cn/edu/tongji/campusforum/ChatSocketIT.java)：并发、去重、回滚、握手和会话撤销；[chat.spec.ts](../../frontend/e2e/chat.spec.ts)覆盖双用户页面流程。
- [ReportIT](../../backend/src/test/java/cn/edu/tongji/campusforum/moderation/ReportIT.java)、[ModerationIT](../../backend/src/test/java/cn/edu/tongji/campusforum/moderation/ModerationIT.java)：最小证据、授权范围和处置一致性。
- [MembershipOrderIT](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipOrderIT.java)、[MembershipRenewalIT](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipRenewalIT.java)：订单快照、重复请求、可信交易匹配、并发累加及时间边界。
