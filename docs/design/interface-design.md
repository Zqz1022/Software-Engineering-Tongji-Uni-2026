# 第 6 课课后：接口设计说明

版本 1.1，2026-12-31；配套[概要设计规约 HLD-1.1](outline-design-specification.md)。HTTP 契约版本为 **1.1.0**，使用 OpenAPI **3.0.3** 格式；完整参数、必填字段、请求／响应 Schema、错误与权限以 [OpenAPI](../../contracts/openapi.yaml) 为维护入口。本文汇编 HTTP、事件、模块间服务及外部渠道边界，历史签字见[第 6 课评审单](../reviews/lesson06-design-review.md)，邮箱修订见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。

## 1. 接口边界与公共协议

| 接口边界 | 协议与文档 | 调用约束 |
| --- | --- | --- |
| 浏览器 → 后端 | HTTPS /api/v1；[OpenAPI](../../contracts/openapi.yaml) | SESSION Cookie；账号、资源和角色由服务端校验；写请求携带 X-CSRF-TOKEN |
| 后端 → 浏览器事件 | WSS /api/v1/chat/events；[事件契约](../../contracts/chat-events.md)、[JSON Schema](../../contracts/chat-events.schema.json) | 会话、Origin、30 秒单次票据；子协议 campus-chat.v1；仅推送，写消息走 HTTP |
| 模块 → 模块 | 同进程 Java api 服务；[签名与调用者](../development/implementation-contracts.md#3-公共对象及调用边界) | 不访问其他模块 Mapper；写服务参与调用方事务 |
| 后端 → 邮件／支付平台 | SMTP/TLS 发件、HTTPS 支付；[外部集成](../development/external-integrations.md) | 邮件仅投递，本站核验验证码和密码；支付结果由服务端核验 |

本站 JSON 拒绝未知字段；不能接受客户端指定的作者、购买者、角色或支付结果。普通错误为 code/message/status，未登录 401，明确无权限 403，不可见私有资源 404，业务或幂等冲突 409。头像使用 multipart/form-data，GET 图片返回 image/png。邮箱注册／登录返回 User，找回返回 204，支付通知按平台协议应答，WebSocket 成功握手为 101。完整错误与字段限制见[契约公共约定](../../contracts/README.md)。

## 2. HTTP 与握手接口目录

下表按 [OpenAPI 1.1.0](../../contracts/openapi.yaml) 的 `paths` 展开，路径相对 `/api/v1`。基线 `c6dd621` 与 `66ad9e6` 的路径定义相同，65 条路径共 81 个操作，含 WebSocket 握手。同一路径的不同 HTTP 方法分别计数。

| 方法 | 路径 | operationId |
| --- | --- | --- |
| POST | /auth/email/codes | requestEmailCode |
| POST | /auth/email/register | registerEmailAccount |
| POST | /auth/email/login | loginWithEmail |
| POST | /auth/email/password-reset | resetEmailPassword |
| GET | /auth/options | getLoginOptions |
| GET | /auth/csrf | getCsrfToken |
| GET | /auth/me | getCurrentUser |
| POST | /auth/logout | logout |
| POST | /dev/session | createDevelopmentSession |
| GET | /boards | listBoards |
| GET | /auth/permissions | getPermissions |
| GET | /users/me/profile | getMyProfile |
| PATCH | /users/me/profile | updateMyProfile |
| GET | /users/{userId}/profile | getPublicProfile |
| PUT | /users/me/avatar | updateMyAvatar |
| GET | /users/{userId}/avatar | getUserAvatar |
| GET | /campuses | listCampuses |
| GET | /posts | listPosts |
| POST | /posts | createPost |
| GET | /posts/{postId} | getPost |
| PUT | /posts/{postId} | updatePost |
| DELETE | /posts/{postId} | deletePost |
| GET | /posts/{postId}/comments | listComments |
| POST | /posts/{postId}/comments | createComment |
| DELETE | /comments/{commentId} | deleteComment |
| POST | /chat/conversations | openConversation |
| GET | /chat/conversations | listConversations |
| GET | /chat/conversations/{conversationId} | getConversation |
| GET | /chat/conversations/{conversationId}/messages | listMessages |
| POST | /chat/conversations/{conversationId}/messages | sendMessage |
| PUT | /chat/conversations/{conversationId}/read | markConversationRead |
| GET | /chat/blocks | listBlocks |
| PUT | /chat/blocks/{userId} | blockUser |
| DELETE | /chat/blocks/{userId} | unblockUser |
| POST | /chat/socket-tickets | createSocketTicket |
| GET | /chat/events | connectChatEvents |
| GET | /membership/plans | listPlans |
| GET | /membership/payment-options | listPaymentOptions |
| POST | /membership/orders | createOrder |
| GET | /membership/orders | listOrders |
| GET | /membership/orders/{orderId} | getOrder |
| POST | /membership/orders/{orderId}/checkout | checkoutOrder |
| POST | /membership/orders/{orderId}/refresh | refreshOrder |
| POST | /membership/orders/{orderId}/close | closeOrder |
| GET | /membership/me | getMyMembership |
| GET | /membership/decorations | listDecorations |
| PUT | /membership/me/decoration | setMyDecoration |
| POST | /reports | createReport |
| GET | /reports | listMyReports |
| GET | /reports/{reportId} | getMyReport |
| DELETE | /reports/{reportId} | deleteMyReport |
| GET | /reports/{reportId}/messages | getMyReportMessages |
| POST | /reports/{reportId}/withdrawal | withdrawMyReport |
| GET | /moderation/reports | listModerationReports |
| GET | /moderation/reports/{reportId}/evidence | getReportEvidence |
| POST | /moderation/reports/{reportId}/resolution | resolveReport |
| GET | /moderation/contents/{targetType}/{targetId} | getManagedContent |
| GET | /moderation/content-actions | listContentActions |
| POST | /moderation/content-actions | moderateContent |
| GET | /admin/boards | listAdminBoards |
| POST | /admin/boards | createBoard |
| PUT | /admin/boards/{boardId} | updateBoard |
| DELETE | /admin/boards/{boardId} | deleteBoard |
| GET | /admin/users | listAdminUsers |
| PUT | /admin/users/{userId}/restriction | updateRestriction |
| PUT | /admin/users/{userId}/roles | updateRoles |
| PUT | /admin/users/{id}/membership | adjustMembershipExpiry |
| GET | /admin/membership/plans | listAdminPlans |
| POST | /admin/membership/plans | createPlan |
| PUT | /admin/membership/plans/{planId} | updatePlan |
| DELETE | /admin/membership/plans/{planId} | deletePlan |
| GET | /admin/membership/orders | listAdminOrders |
| GET | /admin/audit-events | listAuditEvents |
| POST | /payments/alipay/notify | receiveAlipayNotification |
| POST | /payments/wechat/notify | receiveWechatPayNotification |
| GET | /moderation/reports/{targetType}/{targetId}/evidence | getReportedTarget |
| POST | /moderation/reports/{targetType}/{targetId}/resolution | resolveReportedTarget |
| GET | /notifications | listSystemNotifications |
| GET | /notifications/unread-count | getSystemNotificationUnreadCount |
| POST | /notifications/{id}/read | readSystemNotification |
| GET | /admin/message-reports | listPrivateReports |

## 3. 关键交互约定

| 场景 | 请求与返回 | 一致性和异常处理 |
| --- | --- | --- |
| 注册与登录 | getLoginOptions 查询能力。requestEmailCode 申请 REGISTER 码，registerEmailAccount 返回 201 User。loginWithEmail 返回 200 User | 认证写接口校验 CSRF。注册只消费一次验证码，注册及登录轮换会话和 CSRF。关闭验证码服务后已有账号仍可密码登录 |
| 找回密码 | requestEmailCode 申请 RESET_PASSWORD 码，resetEmailPassword 返回 204 | 未注册邮箱取码统一返回 202 且不发信。重置撤销所有旧会话，回登录页后用新密码登录 |
| 资料与头像 | PATCH /users/me/profile 提交 displayName、campus → PublicUser；PUT avatar 提交 file → 新头像地址 | JPEG/PNG ≤ 2 MiB，宽高各 ≤ 4096；头像与资料地址原子替换，旧版本地址失效 |
| 私聊发送 | POST messages 提交 clientRequestId、body → 200 Message | sender 来自会话；保存与 outbox 同事务；同键同内容返回原消息，异内容 409 |
| 推送与重连 | POST socket-tickets → ticket、expiresAt；GET events 升级 WSS | 按消息标识去重；断线用 afterSequence/throughSequence 获取连续历史，不用全局自增 ID 代替游标 |
| 充值与发放 | `POST /membership/orders` 提交 planId、channel、clientRequestId → 订单；checkout 返回渠道支付入口 | 本站核验支付通知或查单；一笔订单仅发放一次；成功支付与权益期限在本地同事务保存 |
| 举报处置 | POST /reports 创建举报。公开举报由 resolveReportedTarget 提交 action、reason 及全部待处理 reportIds，私信举报由 resolveReport 提交 action、reason | 版主仅处理授权板块的公开举报，正常管理员可核查私信举报中选定的证据。效果、处理结果与审计同事务 |

## 4. 内部与外部接口的设计落点

UserDirectory／AccountPolicy 统一提供身份与授权；MembershipReader 提供按服务端时钟计算的权益；ForumModeration／ChatEvidence 提供经过权限校验的最小内容证据；治理模块编排上述服务。提供方、调用方、参数与 DTO 的完整签名见[四人实施约定](../development/implementation-contracts.md)。

邮件使用 EmailCodeSender 投递；密码哈希、验证码校验与本站会话均在后端。支付下单、查单、关单和通知见[外部集成](../development/external-integrations.md)。只有支付存在外部通知，不能将 SMTP 成功当成邮箱已验证，不能将支付回跳当成交易成功。

## 5. 契约定稿与变更规则

本次评审覆盖以下维护入口；正文目录用于阅读，不另建一套独立字段定义。

| 契约 | 唯一维护入口／确认范围 | 调用方与核对重点 |
| --- | --- | --- |
| HTTP 与 WebSocket 握手 | OpenAPI 1.1.0 的 81 项操作及 components | 前后端按同一 Schema 生成类型；核对参数、响应、错误、权限及 CSRF |
| WebSocket 事件 | [chat-events.schema.json](../../contracts/chat-events.schema.json)与[协议说明](../../contracts/chat-events.md)；campus-chat.v1 | 私聊前后端核对事件字段、去重、序号缺口及断线补齐 |
| 模块间服务 | [四人实施约定第 3 节](../development/implementation-contracts.md#3-公共对象及调用边界) | 提供方与调用方共同核对签名、数据归属及事务边界 |
| 第三方渠道 | [外部集成约定](../development/external-integrations.md) | 认证负责人核对 SMTP 投递与失败回滚。支付负责人核对商户身份、验签、超时及可信结果。配置来自运行环境 |

HTTP 契约版本与 URL /api/v1 分别维护；当前 1.1.0 新增四个邮箱写接口并移除 OAuth 端点。info.version 不表示软件 Release，也不替代故事验收。

接口变更先通过 Issue 说明受影响 US、operationId 与调用者，再在 PR 中同步 YAML、生成类型、实现和验收说明。新增必填字段、收紧校验、修改枚举、权限或错误均需调用者参加评审；破坏兼容性的变更明确迁移方案，不能只提高版本号。涉及需求验收含义时另走需求变更。

在 frontend 中执行 `pnpm api:generate`、`pnpm api:check` 和 `pnpm typecheck`，校验结构及类型一致性；实际接口响应、权限与业务效果由对应功能的接口测试验证。评审单与合并提交固定本版材料，后续变更在版本记录中留痕。

| 版本 | 日期 | 内容 |
| --- | --- | --- |
| 0.3 | 2026-12-16 | 第 6 课课前接口目录，覆盖 67 项操作及四类接口边界 |
| 1.0 | 2026-12-21 | 配套 HLD-1.0 与 HTTP 契约 1.0.0；同步 31／36 实现标记，补齐共同评审范围及变更规则 |
| 1.1 | 2026-12-31 | 按 OpenAPI 1.1.0 更新邮箱接口、协议及评审范围 |
| 1.1 校订 | 2027-01-02 | 按方法、路径和 operationId 逐项核对，修复路径缺失和错配，补入遗漏的 8 个操作。契约和实现均未改变 |

接口说明由 OpenAI Codex 辅助整理，人工核对以 YAML、事件契约和对应业务规则为依据，签署记录见设计评审单。
