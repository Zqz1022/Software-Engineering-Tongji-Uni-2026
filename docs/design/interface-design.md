# 第 6 课课后：接口设计说明

版本 1.0，2026-12-21；配套[概要设计规约 HLD-1.0](outline-design-specification.md)。HTTP 契约版本为 **1.0.0**，使用 OpenAPI **3.0.3** 格式；完整参数、必填字段、请求／响应 Schema、错误与权限以 [OpenAPI](../../contracts/openapi.yaml) 为维护入口。本文汇编 HTTP、事件、模块间服务及外部渠道边界，随[设计评审单](../reviews/lesson06-design-review.md)共同确认。

## 1. 接口边界与公共协议

| 接口边界 | 协议与文档 | 调用约束 |
| --- | --- | --- |
| 浏览器 → 后端 | HTTPS /api/v1；[OpenAPI](../../contracts/openapi.yaml) | SESSION Cookie；账号、资源和角色由服务端校验；写请求携带 X-CSRF-TOKEN |
| 后端 → 浏览器事件 | WSS /api/v1/chat/events；[事件契约](../../contracts/chat-events.md)、[JSON Schema](../../contracts/chat-events.schema.json) | 会话、Origin、30 秒单次票据；子协议 campus-chat.v1；仅推送，写消息走 HTTP |
| 模块 → 模块 | 同进程 Java api 服务；[签名与调用者](../development/implementation-contracts.md#3-公共对象及调用边界) | 不访问其他模块 Mapper；写服务参与调用方事务 |
| 后端 → 登录／支付平台 | HTTPS；[外部集成约定](../development/external-integrations.md) | 密钥仅在后端，校验应用、身份或交易事实；网络调用置于本地事务外 |

本站 JSON 拒绝未知字段；不能接受客户端指定的作者、购买者、角色或支付结果。普通错误为 code/message/status，未登录 401，明确无权限 403，不可见私有资源 404，业务或幂等冲突 409。头像使用 multipart/form-data，GET 图片返回 image/png。授权回调使用 303，支付通知按平台协议应答，WebSocket 成功握手为 101。完整错误与字段限制见[契约公共约定](../../contracts/README.md)。

## 2. HTTP 与握手接口目录

路径均相对于 /api/v1。以 main 提交 `0543d55` 为实现核对基点，YAML 共 **67 个操作**（含 1 个 WebSocket 握手），其中 **31 个标为 implemented、36 个为 planned**。该标记仅说明接口实现状态；用户故事验收另按[故事—接口覆盖](../../contracts/story-coverage.md)及验收清单核对。契约定稿定义目标接口，不要求 planned 操作在本次文档 PR 中完成。

### 认证与会话

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| GET /auth/options | getLoginOptions | 获取当前环境的登录能力 |
| GET /auth/csrf | getCsrfToken | 获取绑定当前会话的 CSRF token |
| GET /auth/me | getCurrentUser | 获取当前普通账号资料 |
| POST /auth/logout | logout | 注销当前会话 |
| GET /auth/providers | listLoginProviders | 查询真实登录渠道可用性 |
| POST /auth/{provider}/start | startSocialLogin | 发起第三方授权登录 |
| GET /auth/{provider}/callback | completeSocialLogin | 处理登录平台回调 |
| GET /auth/permissions | getPermissions | 读取本人实时管理授权 |

### 用户资料与头像

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| GET /users/me/profile | getMyProfile | 读取本人资料及展示权益 |
| PATCH /users/me/profile | updateMyProfile | 更新本人昵称与校区 |
| GET /users/{userId}/profile | getPublicProfile | 查看用户公开主页 |
| PUT /users/me/avatar | updateMyAvatar | 上传并替换本人头像 |
| GET /users/{userId}/avatar | getUserAvatar | 读取本站存储的用户头像 |

### 论坛

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| GET /boards | listBoards | 读取已启用的校园板块 |
| GET /campuses | listCampuses | 读取四个校区枚举 |
| GET /posts | listPosts | 浏览、搜索及筛选可见帖子 |
| POST /posts | createPost | 发布帖子 |
| GET /posts/{postId} | getPost | 读取帖子详情 |
| PUT /posts/{postId} | updatePost | 编辑本人帖子 |
| DELETE /posts/{postId} | deletePost | 软删除本人帖子 |
| GET /posts/{postId}/comments | listComments | 读取可见评论 |
| POST /posts/{postId}/comments | createComment | 发表评论 |
| DELETE /comments/{commentId} | deleteComment | 软删除本人评论 |

### 私聊

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| POST /chat/conversations | openConversation | 创建或取得双方唯一会话 |
| GET /chat/conversations | listConversations | 读取本人会话列表 |
| GET /chat/conversations/{conversationId} | getConversation | 读取本人会话及未读状态 |
| GET /chat/conversations/{conversationId}/messages | listMessages | 读取历史或重连补齐 |
| POST /chat/conversations/{conversationId}/messages | sendMessage | 保存并确认消息 |
| PUT /chat/conversations/{conversationId}/read | markConversationRead | 单调推进本人已读位置 |
| GET /chat/blocks | listBlocks | 读取本人拉黑列表 |
| PUT /chat/blocks/{userId} | blockUser | 拉黑另一账号 |
| DELETE /chat/blocks/{userId} | unblockUser | 解除本人发起的拉黑 |
| POST /chat/socket-tickets | createSocketTicket | 获取 WebSocket 一次性握手票据 |
| GET /chat/events | connectChatEvents | 建立只推送事件的 WebSocket |

### 会员与支付

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| GET /membership/plans | listPlans | 读取在售 VIP 套餐 |
| GET /membership/payment-options | listPaymentOptions | 读取各支付方式接入能力 |
| POST /membership/orders | createOrder | 创建本人订单及价格快照 |
| GET /membership/orders | listOrders | 分页读取本人订单 |
| GET /membership/orders/{orderId} | getOrder | 读取本人订单已保存结果 |
| POST /membership/orders/{orderId}/checkout | checkoutOrder | 生成本人订单支付入口 |
| POST /membership/orders/{orderId}/refresh | refreshOrder | 主动查单并恢复一致结果 |
| POST /membership/orders/{orderId}/close | closeOrder | 关闭未支付订单 |
| GET /membership/me | getMyMembership | 读取本人实时会员状态 |
| GET /membership/decorations | listDecorations | 读取平台装扮目录 |
| PUT /membership/me/decoration | setMyDecoration | 选择或清除本人主页装扮 |
| POST /payments/alipay/notify | receiveAlipayNotification | 接收支付宝通知 |
| POST /payments/wechat/notify | receiveWechatPayNotification | 接收微信支付通知 |

### 举报与治理

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| POST /reports | createReport | 提交公开内容或所收私聊消息举报 |
| GET /reports | listMyReports | 读取本人举报记录 |
| GET /reports/{reportId} | getMyReport | 读取本人举报状态 |
| GET /moderation/reports | listModerationReports | 读取有权处理的举报队列 |
| GET /moderation/reports/{reportId}/evidence | getReportEvidence | 读取获授权的指定举报证据 |
| PUT /moderation/reports/{reportId}/assignment | assignReport | 由管理员分派私聊举报 |
| POST /moderation/reports/{reportId}/resolution | resolveReport | 按权限处理举报并记录理由 |
| POST /moderation/content-actions | moderateContent | 按板块授权处置公开内容；RESTORE 携带最近隐藏审计 ID 并填写复核理由 |
| GET /moderation/content-actions | listContentActions | 按当前板块范围分页读取直接操作与举报处置历史 |
| GET /moderation/contents/{targetType}/{targetId} | getManagedContent | 当前内容、状态与恢复条件 |
| GET /admin/boards | listAdminBoards | 管理员读取全部板块 |
| POST /admin/boards | createBoard | 管理员创建板块 |
| PUT /admin/boards/{boardId} | updateBoard | 管理员更新板块或停用 |
| GET /admin/users | listAdminUsers | 管理员查询账号与权限 |
| PUT /admin/users/{userId}/restriction | updateRestriction | 管理员限制或恢复账号 |
| PUT /admin/users/{userId}/roles | updateRoles | 管理员更新管理授权 |
| GET /admin/membership/plans | listAdminPlans | 管理员查看全部套餐 |
| POST /admin/membership/plans | createPlan | 管理员创建套餐 |
| PUT /admin/membership/plans/{planId} | updatePlan | 管理员修改或下架套餐 |
| GET /admin/membership/orders | listAdminOrders | 管理员查询订单 |
| GET /admin/audit-events | listAuditEvents | 管理员查询治理操作记录 |

### 开发环境

| 方法与路径 | operationId | 功能 |
| --- | --- | --- |
| POST /dev/session | createDevelopmentSession | 使用固定开发身份建立普通用户会话 |

## 3. 关键交互约定

| 场景 | 请求与返回 | 一致性和异常处理 |
| --- | --- | --- |
| 第三方登录 | POST /auth/{provider}/start → authorizationUrl、expiresAt；浏览器授权后 GET callback → 303 | 一次性 state 绑定浏览器、渠道及应用；服务端核验身份、轮换本站会话；失败按约定跳转错误码 |
| 资料与头像 | PATCH /users/me/profile 提交 displayName、campus → PublicUser；PUT avatar 提交 file → 新头像地址 | JPEG/PNG ≤ 2 MiB，宽高各 ≤ 4096；头像与资料地址原子替换，旧版本地址失效 |
| 私聊发送 | POST messages 提交 clientRequestId、body → 200 Message | sender 来自会话；保存与 outbox 同事务；同键同内容返回原消息，异内容 409 |
| 推送与重连 | POST socket-tickets → ticket、expiresAt；GET events 升级 WSS | 按消息标识去重；断线用 afterSequence/throughSequence 获取连续历史，不用全局自增 ID 代替游标 |
| 充值与发放 | `POST /membership/orders` 提交 planId、channel、clientRequestId → 订单；checkout 返回渠道支付入口 | 本站核验支付通知或查单；一笔订单仅发放一次；成功支付与权益期限在本地同事务保存 |
| 举报处置 | POST /reports 创建举报；POST /moderation/reports/{reportId}/resolution 提交 action、reason | 普通版主限板块；私聊证据仅受派管理员读取；效果、处理结果与审计同事务 |

## 4. 内部与外部接口的设计落点

UserDirectory／AccountPolicy 统一提供身份与授权；MembershipReader 提供按服务端时钟计算的权益；ForumModeration／ChatEvidence 提供经过权限校验的最小内容证据；治理模块编排上述服务。提供方、调用方、参数与 DTO 的完整签名见[四人实施约定](../development/implementation-contracts.md)。

QQ／微信登录的授权、token 交换及 subject 映射，支付宝／微信支付的下单、查单、关单及通知核验，分别见[外部集成约定](../development/external-integrations.md)。登录是浏览器回跳，支付通知是平台服务端回调，二者不共用认证方式。QQ／微信的第三方 token 不用作本站 SESSION；支付页面跳转成功不构成发放依据。

## 5. 契约定稿与变更规则

本次评审覆盖以下维护入口；正文目录用于阅读，不另建一套独立字段定义。

| 契约 | 唯一维护入口／确认范围 | 调用方与核对重点 |
| --- | --- | --- |
| HTTP 与 WebSocket 握手 | OpenAPI 1.0.0；67 项操作及 components | 前后端按同一 Schema 生成类型；核对参数、响应、错误、权限及 CSRF |
| WebSocket 事件 | [chat-events.schema.json](../../contracts/chat-events.schema.json)与[协议说明](../../contracts/chat-events.md)；campus-chat.v1 | 私聊前后端核对事件字段、去重、序号缺口及断线补齐 |
| 模块间服务 | [四人实施约定第 3 节](../development/implementation-contracts.md#3-公共对象及调用边界) | 提供方与调用方共同核对签名、数据归属及事务边界 |
| 第三方渠道 | [外部集成约定](../development/external-integrations.md) | 登录与支付负责人核对应用／商户身份、验签、超时及可信结果；配置来自运行环境 |

HTTP 契约版本与 URL `/api/v1` 分别维护；本次从 0.1.0-design 整理为 1.0.0，仅更新版本与说明，操作、Schema 和事件协议沿用核对基点。OpenAPI `info.version` 不表示软件 Release，也不表示 planned 操作可用。

接口变更先通过 Issue 说明受影响 US、operationId 与调用者，再在 PR 中同步 YAML、生成类型、实现和验收说明。新增必填字段、收紧校验、修改枚举、权限或错误均需调用者参加评审；破坏兼容性的变更明确迁移方案，不能只提高版本号。涉及需求验收含义时另走需求变更。

在 frontend 中执行 `pnpm api:generate`、`pnpm api:check` 和 `pnpm typecheck`，校验结构及类型一致性；实际接口响应、权限与业务效果由对应功能的接口测试验证。评审单与合并提交固定本版材料，后续变更在版本记录中留痕。

| 版本 | 日期 | 内容 |
| --- | --- | --- |
| 0.3 | 2026-12-16 | 第 6 课课前接口目录，覆盖 67 项操作及四类接口边界 |
| 1.0 | 2026-12-21 | 配套 HLD-1.0 与 HTTP 契约 1.0.0；同步 31／36 实现标记，补齐共同评审范围及变更规则 |

接口说明由 OpenAI Codex 辅助整理，人工核对以 YAML、事件契约和对应业务规则为依据，签署记录见设计评审单。
