# 第 6 课课后：接口设计说明

版本 1.1，2026-12-31；配套[概要设计规约 HLD-1.1](outline-design-specification.md)。HTTP 契约版本为 **1.1.0**，使用 OpenAPI **3.0.3** 格式；完整参数、必填字段、请求／响应 Schema、错误与权限以 [OpenAPI](../../contracts/openapi.yaml) 为维护入口。本文汇编 HTTP、事件、模块间服务及外部渠道边界，历史签字见[第 6 课评审单](../reviews/lesson06-design-review.md)，本次邮箱修订由当前 PR 评审。

## 1. 接口边界与公共协议

| 接口边界 | 协议与文档 | 调用约束 |
| --- | --- | --- |
| 浏览器 → 后端 | HTTPS /api/v1；[OpenAPI](../../contracts/openapi.yaml) | SESSION Cookie；账号、资源和角色由服务端校验；写请求携带 X-CSRF-TOKEN |
| 后端 → 浏览器事件 | WSS /api/v1/chat/events；[事件契约](../../contracts/chat-events.md)、[JSON Schema](../../contracts/chat-events.schema.json) | 会话、Origin、30 秒单次票据；子协议 campus-chat.v1；仅推送，写消息走 HTTP |
| 模块 → 模块 | 同进程 Java api 服务；[签名与调用者](../development/implementation-contracts.md#3-公共对象及调用边界) | 不访问其他模块 Mapper；写服务参与调用方事务 |
| 后端 → 邮件／支付平台 | SMTP/TLS 发件、HTTPS 支付；[外部集成](../development/external-integrations.md) | 邮件仅投递，本站核验验证码和密码；支付结果由服务端核验 |

本站 JSON 拒绝未知字段；不能接受客户端指定的作者、购买者、角色或支付结果。普通错误为 code/message/status，未登录 401，明确无权限 403，不可见私有资源 404，业务或幂等冲突 409。头像使用 multipart/form-data，GET 图片返回 image/png。邮箱注册／登录返回 User，找回返回 204，支付通知按平台协议应答，WebSocket 成功握手为 101。完整错误与字段限制见[契约公共约定](../../contracts/README.md)。

## 2. HTTP 与握手接口目录

路径相对 /api/v1；对应 OpenAPI 1.1.0、main c6dd621。共 73 个操作；具体字段、错误和实现状态以契约为准。

| 方法 | 路径 | operationId |
| --- | --- | --- |
| POST | None | requestEmailCode |
| POST | None | registerEmailAccount |
| POST | None | loginWithEmail |
| POST | None | resetEmailPassword |
| GET | None | getLoginOptions |
| GET | None | getCsrfToken |
| GET | None | getCurrentUser |
| POST | None | logout |
| POST | None | createDevelopmentSession |
| GET | None | listBoards |
| GET | None | getPermissions |
| GET | None | getMyProfile |
| PATCH | None | updateMyProfile |
| GET | None | getPublicProfile |
| PUT | None | updateMyAvatar |
| GET | None | getUserAvatar |
| GET | None | listCampuses |
| GET | None | listPosts |
| POST | None | createPost |
| GET | None | getPost |
| PUT | None | updatePost |
| DELETE | None | deletePost |
| GET | None | listComments |
| POST | None | createComment |
| DELETE | None | deleteComment |
| POST | None | openConversation |
| GET | None | listConversations |
| GET | None | getConversation |
| GET | None | listMessages |
| POST | None | sendMessage |
| PUT | None | markConversationRead |
| GET | None | listBlocks |
| PUT | None | blockUser |
| DELETE | None | unblockUser |
| POST | None | createSocketTicket |
| GET | None | connectChatEvents |
| GET | None | listPlans |
| GET | None | listPaymentOptions |
| POST | None | createOrder |
| GET | None | listOrders |
| GET | None | getOrder |
| POST | None | checkoutOrder |
| POST | None | refreshOrder |
| POST | None | closeOrder |
| GET | None | getMyMembership |
| GET | None | listDecorations |
| PUT | None | setMyDecoration |
| POST | None | createReport |
| GET | None | listMyReports |
| GET | None | getMyReport |
| DELETE | None | deleteMyReport |
| GET | None | getMyReportMessages |
| POST | None | withdrawMyReport |
| GET | /moderation/reports/{reportId}/evidence | getReportEvidence |
| POST | /moderation/reports/{reportId}/resolution | resolveReport |
| POST | /moderation/reports/{reportId}/resolution | moderateContent |
| GET | /moderation/reports/{reportId}/resolution | listAdminBoards |
| POST | /moderation/reports/{reportId}/resolution | createBoard |
| PUT | /admin/boards/{boardId} | updateBoard |
| DELETE | /admin/boards/{boardId} | deleteBoard |
| GET | /admin/boards/{boardId} | listAdminUsers |
| PUT | /admin/boards/{boardId} | updateRestriction |
| PUT | /admin/boards/{boardId} | updateRoles |
| PUT | /admin/boards/{boardId} | adjustMembershipExpiry |
| GET | /admin/boards/{boardId} | listAdminPlans |
| POST | /admin/boards/{boardId} | createPlan |
| PUT | /admin/boards/{boardId} | updatePlan |
| DELETE | /admin/boards/{boardId} | deletePlan |
| GET | /admin/boards/{boardId} | listAdminOrders |
| GET | /admin/audit-events | listAuditEvents |
| POST | /admin/audit-events | receiveAlipayNotification |
| POST | /admin/audit-events | receiveWechatPayNotification |
| GET | /admin/message-reports | listPrivateReports |

## 3. 关键交互约定

| 场景 | 请求与返回 | 一致性和异常处理 |
| --- | --- | --- |
| 邮箱认证 | requestEmailCode → registerEmailAccount／resetEmailPassword；loginWithEmail 密码登录 | 写接口均校验 CSRF；注册／重置只消费一次验证码；登录轮换会话，重置撤销旧会话 |
| 资料与头像 | PATCH /users/me/profile 提交 displayName、campus → PublicUser；PUT avatar 提交 file → 新头像地址 | JPEG/PNG ≤ 2 MiB，宽高各 ≤ 4096；头像与资料地址原子替换，旧版本地址失效 |
| 私聊发送 | POST messages 提交 clientRequestId、body → 200 Message | sender 来自会话；保存与 outbox 同事务；同键同内容返回原消息，异内容 409 |
| 推送与重连 | POST socket-tickets → ticket、expiresAt；GET events 升级 WSS | 按消息标识去重；断线用 afterSequence/throughSequence 获取连续历史，不用全局自增 ID 代替游标 |
| 充值与发放 | `POST /membership/orders` 提交 planId、channel、clientRequestId → 订单；checkout 返回渠道支付入口 | 本站核验支付通知或查单；一笔订单仅发放一次；成功支付与权益期限在本地同事务保存 |
| 举报处置 | POST /reports 创建举报；POST /moderation/reports/{reportId}/resolution 提交 action、reason | 普通版主限板块；私聊证据仅受派管理员读取；效果、处理结果与审计同事务 |

## 4. 内部与外部接口的设计落点

UserDirectory／AccountPolicy 统一提供身份与授权；MembershipReader 提供按服务端时钟计算的权益；ForumModeration／ChatEvidence 提供经过权限校验的最小内容证据；治理模块编排上述服务。提供方、调用方、参数与 DTO 的完整签名见[四人实施约定](../development/implementation-contracts.md)。

邮件使用 EmailCodeSender 投递；密码哈希、验证码校验与本站会话均在后端。支付下单、查单、关单和通知见[外部集成](../development/external-integrations.md)。只有支付存在外部通知，不能将 SMTP 成功当成邮箱已验证，不能将支付回跳当成交易成功。

## 5. 契约定稿与变更规则

本次评审覆盖以下维护入口；正文目录用于阅读，不另建一套独立字段定义。

| 契约 | 唯一维护入口／确认范围 | 调用方与核对重点 |
| --- | --- | --- |
| HTTP 与 WebSocket 握手 | OpenAPI 1.1.0；73 项操作及 components | 前后端按同一 Schema 生成类型；核对参数、响应、错误、权限及 CSRF |
| WebSocket 事件 | [chat-events.schema.json](../../contracts/chat-events.schema.json)与[协议说明](../../contracts/chat-events.md)；campus-chat.v1 | 私聊前后端核对事件字段、去重、序号缺口及断线补齐 |
| 模块间服务 | [四人实施约定第 3 节](../development/implementation-contracts.md#3-公共对象及调用边界) | 提供方与调用方共同核对签名、数据归属及事务边界 |
| 第三方渠道 | [外部集成约定](../development/external-integrations.md) | 登录与支付负责人核对应用／商户身份、验签、超时及可信结果；配置来自运行环境 |

HTTP 契约版本与 URL /api/v1 分别维护；当前 1.1.0 新增四个邮箱写接口并移除 OAuth 端点。info.version 不表示软件 Release，也不替代故事验收。

接口变更先通过 Issue 说明受影响 US、operationId 与调用者，再在 PR 中同步 YAML、生成类型、实现和验收说明。新增必填字段、收紧校验、修改枚举、权限或错误均需调用者参加评审；破坏兼容性的变更明确迁移方案，不能只提高版本号。涉及需求验收含义时另走需求变更。

在 frontend 中执行 `pnpm api:generate`、`pnpm api:check` 和 `pnpm typecheck`，校验结构及类型一致性；实际接口响应、权限与业务效果由对应功能的接口测试验证。评审单与合并提交固定本版材料，后续变更在版本记录中留痕。

| 版本 | 日期 | 内容 |
| --- | --- | --- |
| 0.3 | 2026-12-16 | 第 6 课课前接口目录，覆盖 67 项操作及四类接口边界 |
| 1.0 | 2026-12-21 | 配套 HLD-1.0 与 HTTP 契约 1.0.0；同步 31／36 实现标记，补齐共同评审范围及变更规则 |
| 1.1 | 2026-12-31 | 与 OpenAPI 1.1.0 同步 73 项操作，更新邮箱接口、协议及评审范围 |

接口说明由 OpenAI Codex 辅助整理，人工核对以 YAML、事件契约和对应业务规则为依据，签署记录见设计评审单。
