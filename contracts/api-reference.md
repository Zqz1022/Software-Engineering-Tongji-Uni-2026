# 同济校园论坛 API 接口说明

本页对应 OpenAPI 3.0.3 契约版本 `1.0.0` 和 SRS 1.0。表中的接口路径均相对于 `/api/v1`，括号内为 `operationId`。各操作的最新实现状态见 [OpenAPI](openapi.yaml) 的 `x-implementation`，用户故事的验收依据见[用户故事与接口覆盖](story-coverage.md)。

[认证与会话](#认证与会话) · [用户资料](#用户资料) · [论坛](#论坛) · [私聊](#私聊) · [会员与支付](#会员与支付) · [举报与治理](#举报与治理) · [开发环境](#开发环境)

## 通用约定

| 项目          | 调用约定                                                                                                                                                                                                                             |
| ------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 会话与授权    | 业务接口默认要求有效的 `SESSION` Cookie 和正常账号，服务端另查资源归属或管理授权。Cookie 使用 HttpOnly，生产环境使用 Secure、SameSite=Lax。登录公开入口、开发登录和支付通知的访问条件见各模块。                                      |
| 写请求与 CSRF | 先调用 `GET /auth/csrf`，再在 `POST`、`PUT`、`PATCH`、`DELETE` 请求中携带 Cookie 和 `X-CSRF-TOKEN`。匿名发起授权也需要 CSRF。登录或注销后重新获取。两条支付通知路径按平台协议验签，豁免 CSRF。                                       |
| 参数与正文    | `{…}` 表示必填路径参数。表中标为查询的参数均可省略，另有明确标注的除外。正文通常使用 `application/json`，字段默认必填，标注可选的可省略。本站 JSON 请求拒绝未知字段，作者、购买人等身份由服务端确定。                                |
| 文本          | 纯文本按 Unicode 码点计数并在页面转义。昵称和标题先去除首尾空白再校验。正文和消息保留原文，纯空白会被拒绝。                                                                                                                          |
| 编号与时间    | 资源数字 ID 和已保存消息的 `sequence` 使用 `1–9007199254740991` 的安全整数。部分游标和计数允许 `0`。请求去重键用 UUID 字符串，订单 ID 用 32 位小写十六进制字符串。API 时间为 UTC 的 RFC3339 字符串，保留毫秒精度，页面使用北京时间。 |
| 分页          | 表中“分页”指查询参数 `page`（默认 `1`，从 `1` 开始）和 `size`（默认 `20`，范围 `1–100`）。返回 `items`、`page`、`size`、`total`，超出尾页时 `items` 为空。消息历史使用专用游标。                                                     |
| 响应          | 表中列出 YAML 声明的响应状态。`204` 无正文，`303` 按 `Location` 跳转，`101` 为 WebSocket 升级。常规列表或资源直接返回 JSON。                                                                                                         |

普通接口错误使用 `ApiError`，含 `code`、`message`、`status`，客户端按 `code` 分支。支付通知使用各渠道自己的应答格式。既有框架还可能返回兼容错误码 `REQUEST_REJECTED`。完整说明见[接口维护说明](README.md)。

| HTTP | 常见业务码及含义                                                                                               |
| ---- | -------------------------------------------------------------------------------------------------------------- |
| 400  | `INVALID_REQUEST`，字段、长度、枚举或游标非法。                                                                |
| 401  | `UNAUTHENTICATED`，未登录或会话失效。                                                                          |
| 403  | `FORBIDDEN`，CSRF 校验失败或权限不足。`ACCOUNT_RESTRICTED` 表示账号受限，`VIP_REQUIRED` 表示操作要求有效会员。 |
| 404  | `NOT_FOUND`，资源不存在或调用者无权读取该资源，例如他人的订单、会话、举报。                                    |
| 409  | 业务冲突，具体错误码见对应模块。                                                                               |
| 429  | `RATE_LIMITED`，按响应头 `Retry-After` 指定的秒数重试。                                                        |
| 500  | `INTERNAL_ERROR`，内部失败。写入结果待确认时，通过查询或接口约定的幂等键恢复。                                 |
| 503  | `PROVIDER_UNAVAILABLE` 或 `FEATURE_UNAVAILABLE`，第三方暂时不可用或渠道／模式未启用。                          |

## 认证与会话

| 接口                            | 用途（operationId）                                                  | 请求                                                               | 正常响应                                      | 其他状态                |
| ------------------------------- | -------------------------------------------------------------------- | ------------------------------------------------------------------ | --------------------------------------------- | ----------------------- |
| `GET /auth/options`             | **已实现**。获取开发登录能力（`getLoginOptions`）                    | 公开                                                               | `200 LoginOptions`                            | —                       |
| `GET /auth/csrf`                | **已实现**。获取当前会话的 CSRF 请求头名称与 token（`getCsrfToken`） | 公开                                                               | `200 Csrf`                                    | —                       |
| `GET /auth/me`                  | **已实现**。读取当前账号（`getCurrentUser`）                         | 当前会话                                                           | `200 User`                                    | 401、403                |
| `POST /auth/logout`             | **已实现**。注销当前会话（`logout`）                                 | 当前会话和 CSRF                                                    | `204`                                         | 403                     |
| `GET /auth/providers`           | 查询 QQ、微信的可用性（`listLoginProviders`）                        | 公开                                                               | `200 LoginProviders`                          | 400、500                |
| `POST /auth/{provider}/start`   | 发起第三方登录（`startSocialLogin`）                                 | 公开，携带 CSRF。正文可选字段 `returnTo`                           | `200 LoginRedirect`                           | 400、403、429、500、503 |
| `GET /auth/{provider}/callback` | 处理授权回调（`completeSocialLogin`）                                | 浏览器顶层访问。查询 `code`、`state`、`error`、`error_description` | `303`，返回 `Location`，成功时轮换会话 Cookie | 500                     |
| `GET /auth/permissions`         | 读取本人实时管理授权（`getPermissions`）                             | 当前会话                                                           | `200 PermissionSet`                           | 400、401、403、500      |

- `LoginOptions` 含布尔值 `devLoginEnabled`。`Csrf` 含 `headerName`（固定为 `X-CSRF-TOKEN`）和 `token`。框架返回的 `User` 含 `id`、`displayName`、`status`（`ACTIVE` 或 `RESTRICTED`）。
- `LoginProviders.items` 固定包含 `QQ`、`WECHAT` 各一项，每项含 `provider` 和 `enabled`。`{provider}` 也使用这两个枚举值。登录发起接口接收 JSON 对象，`returnTo` 默认 `/`，还可选 `/chat`、`/vip` 或 `/account`。
- `LoginRedirect` 含 `authorizationUrl` 和 `expiresAt`。浏览器将当前页面跳转至 `authorizationUrl`。服务端把一次性 `state` 绑定到浏览器会话、渠道和应用，有效期 5 分钟。同一浏览器再次发起授权会使旧上下文失效。
- 回调成功后轮换会话和 CSRF，跳到已保存的站内路径。取消或校验失败时跳到 `/login?error=…`，错误码为 `AUTH_CANCELLED`、`AUTH_CONTEXT_INVALID`、`AUTH_CODE_INVALID`、`ACCOUNT_RESTRICTED`、`PROVIDER_UNAVAILABLE`、`FEATURE_UNAVAILABLE` 或 `LOGIN_FAILED`。
- `PermissionSet` 含 `administrator` 和 `moderatedBoardIds`。会员状态由会员模块独立返回，各模块在服务端重新检查管理授权。

## 用户资料

| 接口                          | 用途（operationId）                                      | 请求                                     | 正常响应             | 其他状态                |
| ----------------------------- | -------------------------------------------------------- | ---------------------------------------- | -------------------- | ----------------------- |
| `GET /users/me/profile`       | **已实现**。读取本人资料与展示权益（`getMyProfile`）     | —                                        | `200 PublicUser`     | 400、401、403、500      |
| `PATCH /users/me/profile`     | **已实现**。一次更新本人昵称与校区（`updateMyProfile`）  | `displayName`、`campus`                  | `200 PublicUser`     | 400、401、403、500      |
| `GET /users/{userId}/profile` | **已实现**。查看指定用户的公开主页（`getPublicProfile`） | —                                        | `200 PublicUser`     | 400、401、403、404、500 |
| `PUT /users/me/avatar`        | **已实现**。保存本人头像（`updateMyAvatar`）             | multipart/form-data，仅一个 `file`；CSRF | `200 AvatarResponse` | 400、401、403、413、500 |
| `GET /users/{userId}/avatar`  | **已实现**。读取指定版本头像（`getUserAvatar`）          | 必填查询 `v`（小写 UUID），有效会话      | `200 image/png`      | 400、401、403、404、500 |

- `PublicUser` 含 `id`、`displayName`、`avatarUrl`、`campus` 和 `membership`（`MembershipView`）。头像或校区未设置时，对应字段可为 `null`。受限账号仍可保留公开作者身份，私聊资格由私聊模块判断。
- 昵称去除首尾空白后须有 2–40 个码点，校区通过统一的 `GET /campuses` 取值。首次登录可以没有校区，编辑资料时必须同时提交昵称和校区。头像与昵称／校区分别保存，上传头像无需先填写校区。首次登录可使用可信渠道头像；后续 QQ／微信授权不覆盖本站已保存的头像、昵称和校区。

- 头像上传只接受真实内容与 MIME 一致的 JPEG／PNG，文件至多 2 MiB，宽高各至多 4096 像素。服务端居中裁剪并缩小至不超过 512×512，重编码 PNG 后保存；不保留原始文件名、元数据或附加内容。
- 上传成功返回 `AvatarResponse`，其中 `avatarUrl` 为服务端生成的同源相对地址；选择和取消只改变本地预览，合法保存后才同步顶部与资料页。非法文件返回 `400 INVALID_AVATAR`，超限返回 `413 AVATAR_TOO_LARGE`，失败保持原头像。
- 图片读取仍要求正常登录账号，返回 `Cache-Control: no-store`；图片不存在或版本已被替换时返回 404。头像缺失或加载失败显示默认图标。资料 JSON 更新不接受 `avatarUrl`，客户端不能指定其他人的图片地址。

## 论坛

| 接口                            | 用途（operationId）                             | 请求                                     | 正常响应          | 其他状态                     |
| ------------------------------- | ----------------------------------------------- | ---------------------------------------- | ----------------- | ---------------------------- |
| `GET /boards`                   | **已实现**。读取启用的板块（`listBoards`）      | —                                        | `200 BoardList`   | 401、403                     |
| `GET /campuses`                 | **已实现**。读取固定校区列表（`listCampuses`）  | —                                        | `200 CampusList`  | 400、401、403、500           |
| `GET /posts`                    | **已实现**。浏览、搜索及筛选帖子（`listPosts`） | 查询分页、`boardId`、`campus`、`keyword` | `200 PostPage`    | 400、401、403、404、500      |
| `POST /posts`                   | **已实现**。发布帖子（`createPost`）            | `title`、`body`、`boardId`、`campus`     | `201 Post`        | 400、401、403、404、500      |
| `GET /posts/{postId}`           | **已实现**。读取帖子详情（`getPost`）           | —                                        | `200 Post`        | 400、401、403、404、500      |
| `PUT /posts/{postId}`           | **已实现**。编辑本人帖子（`updatePost`）        | `title`、`body`、`boardId`、`campus`     | `200 Post`        | 400、401、403、404、500      |
| `DELETE /posts/{postId}`        | **已实现**。软删除本人帖子（`deletePost`）      | —                                        | `204`             | 400、401、403、404、500      |
| `GET /posts/{postId}/comments`  | **已实现**。可见评论分页（`listComments`）      | 查询分页                                 | `200 CommentPage` | 400、401、403、404、500      |
| `POST /posts/{postId}/comments` | **已实现**。发表评论（`createComment`）         | `body`                                   | `201 Comment`     | 400、401、403、404、409、500 |
| `DELETE /comments/{commentId}`  | **已实现**。软删除本人评论（`deleteComment`）   | —                                        | `204`             | 400、401、403、404、500      |

- `BoardList.items` 为板块数组，每项含 `id`、`code`、`name`、`description`，按排序值及 ID 升序。`CampusList.items` 每项含 `code`、`name`，固定顺序为 `SIPING`（四平路）、`JIADING`（嘉定）、`HUXI`（沪西）、`HUBEI`（沪北）。
- 列表按 `createdAt`、`id` 降序。关键词去除首尾空白后须有 1–100 个字符，在标题或正文中做字面子串匹配，与板块、校区筛选取交集。例如 `GET /api/v1/posts?boardId=1&campus=JIADING&keyword=组队`。指定停用或不存在的板块返回 `404`，合法的空结果返回空列表。
- `PostPage.items` 返回 `PostSummary`，含 `id`、`title`、`excerpt`、`boardId`、`campus`、`author`、`commentCount`、`createdAt`、`updatedAt` 和 `commentsEnabled`。摘要取正文前 200 个 Unicode 码点，评论数仅统计可见评论。详情 `Post` 另含正文 `body` 和 `permissions`，其中 `canEdit`、`canDelete`、`canComment`、`canReport`、`canChatWithAuthor` 供界面展示。
- 发帖和编辑提交完整字段，标题去除首尾空白后为 1–120 个码点，正文保留原文，限 1–20000 个码点且不能全为空白。编辑可见帖子时非作者返回 `403 FORBIDDEN`。帖子不存在、已隐藏、已删除或原板块、目标板块无效时返回 `404 NOT_FOUND`。
- 编辑保留作者、发布时间、评论开关和原有评论。并发编辑以最后成功保存的内容为准。跨板块移动在事务中同步发布 `PostMoved`，治理模块需在同一事务更新帖子和评论的举报范围，接入状态见 [US-07](../docs/development/us07-edit.md)。
- `CommentPage.items` 返回 `Comment`，每项含 `id`、`postId`、`body`、`author`、`createdAt`、`canDelete`、`canReport`，按 `createdAt`、`id` 升序。仅统计并返回该帖的公开评论。读取评论时，父帖不存在、隐藏、删除或所属板块停用均返回 404。关闭评论后仍可读取已有公开评论。
- `deletePost` 和 `deleteComment` 使用会话与 CSRF，无请求正文。作者首次和重复删除均返回 `204`，非作者返回 `403`，对象不存在返回 `404`。删除保留原记录和举报证据。帖子删除后，其评论对普通浏览不可见。即使父帖已不可见，评论作者仍可按已知 ID 删除本人评论，响应不含正文。
- `createComment` 只接收 `body`，正文限 1–2000 个 Unicode 码点，保留换行和首尾空白，拒绝纯空白。作者取自当前会话，时间由服务端记录。写入时重新检查板块和父帖，帖子不可见返回 `404 NOT_FOUND`，关闭评论返回 `409 COMMENTS_CLOSED`。

## 私聊

会话和历史仅供参与者读取。发起会话要求双方账号正常、双方均未拉黑。对方离线时也可发起。拉黑后双方无法发送新消息，历史仍可读取。解除只影响本人发起的拉黑关系。

| 接口                                                 | 用途（operationId）                                              | 请求                                                                                       | 正常响应               | 其他状态                     |
| ---------------------------------------------------- | ---------------------------------------------------------------- | ------------------------------------------------------------------------------------------ | ---------------------- | ---------------------------- |
| `POST /chat/conversations`                           | **已实现**。创建或打开双方唯一会话（`openConversation`）         | `targetUserId`                                                                             | `200 Conversation`     | 400、401、403、404、409、500 |
| `GET /chat/conversations`                            | **已实现**。读取本人会话列表，按 ID 升序（`listConversations`）  | 查询分页                                                                                   | `200 ConversationPage` | 400、401、403、500           |
| `GET /chat/conversations/{conversationId}`           | **已实现**。读取本人会话与未读状态（`getConversation`）          | —                                                                                          | `200 Conversation`     | 400、401、403、404、500      |
| `GET /chat/conversations/{conversationId}/messages`  | **已实现**。读取历史或断线补齐（`listMessages`）                 | 查询 `beforeSequence`、`afterSequence`、`throughSequence`、`limit`                         | `200 MessageWindow`    | 400、401、403、404、500      |
| `POST /chat/conversations/{conversationId}/messages` | **已实现**。保存并确认一条消息（`sendMessage`）                  | `clientRequestId`、`body`                                                                  | `200 Message`          | 400、401、403、404、409、500 |
| `PUT /chat/conversations/{conversationId}/read`      | **已实现**。推进本人已读位置（`markConversationRead`）           | `readUpToSequence`                                                                         | `200 Conversation`     | 400、401、403、404、500      |
| `GET /chat/blocks`                                   | **已实现**。读取本人拉黑列表，按目标用户 ID 升序（`listBlocks`） | 查询分页                                                                                   | `200 BlockPage`        | 400、401、403、500           |
| `PUT /chat/blocks/{userId}`                          | **已实现**。拉黑另一账号，可重复提交（`blockUser`）              | —                                                                                          | `204`                  | 400、401、403、404、409、500 |
| `DELETE /chat/blocks/{userId}`                       | **已实现**。解除本人发起的拉黑，可重复提交（`unblockUser`）      | —                                                                                          | `204`                  | 400、401、403、404、500      |
| `POST /chat/socket-tickets`                          | **已实现**。获取一次性握手票据（`createSocketTicket`）           | 当前会话和 CSRF                                                                            | `201 SocketTicket`     | 400、401、403、429、500      |
| `GET /chat/events`                                   | **已实现**。升级为私聊事件 WebSocket（`connectChatEvents`）      | 必填查询 `ticket`，会话 Cookie、同源 `Origin` 和 WebSocket 握手头，子协议 `campus-chat.v1` | `101`                  | 400、401、403、500           |

### 消息、历史与已读

- `Conversation` 含 `id`、`peer`（`PublicUser`）、`lastMessage`（空会话为 `null`）、`lastSequence`、`readUpToSequence`、`unreadCount`、`canSend`、`blockedByMe`、`createdAt`。`ConversationPage.items` 返回会话数组。`BlockPage.items` 的每项含被拉黑的 `user` 和 `createdAt`。
- `Message` 含 `id`、`conversationId`、`sequence`、`senderId`、`clientRequestId`、`body`、`createdAt`。正文 1–2000 个码点。首次保存和有效重试均返回 `200`。服务端先检查当前发送资格，再按发送者和 `clientRequestId` 去重。同键、同会话、同原文返回原消息，同键换会话或换正文返回 `409 IDEMPOTENCY_CONFLICT`。拒绝自聊和拉黑场景分别用 `SELF_CHAT`、`CHAT_BLOCKED`，向受限账号发送可收到 `TARGET_RESTRICTED`。
- `MessageWindow` 含 `items`、`highWatermark`（本轮的序号上界）、`hasMore`、`nextBeforeSequence`、`nextAfterSequence`，消息始终按 `sequence` 升序。`limit` 默认 `50`、范围 `1–100`。无游标时取最新一批。`beforeSequence` 取严格小于游标的最近一批，`afterSequence` 取游标之后最早的一批，两者互斥。补齐后续页时带上首次返回的 `highWatermark` 作为 `throughSequence`，取值须介于 `afterSequence` 与当前 `lastSequence` 之间。对应方向仍有下一页时才返回非空的下一游标。
- 已读位置可从 `0` 开始，最大为会话的 `lastSequence`，服务端保存旧值与请求值中的较大值。仅对方消息计入未读，序号超过已读位置的消息继续计数。

### 实时事件

`SocketTicket` 含 `ticket`、`expiresAt`、`webSocketPath`（`/api/v1/chat/events`）。票据绑定当前用户和 `SESSION`，有效 30 秒且只能消费一次。浏览器使用子协议 `campus-chat.v1` 建连，发出 `Upgrade`、`Connection`、`Sec-WebSocket-Key`、`Sec-WebSocket-Version`、`Sec-WebSocket-Protocol` 等握手头。

握手成功后，服务端推送 `message.created`、`read.updated`、`conversation.changed` 和 `heartbeat`。发送消息和确认已读走 HTTP。断线重连时重新申请票据，以最后连续收到的序号为游标补齐，再与缓冲的实时事件合并去重。事件载荷、关闭码和恢复流程见[私聊事件协议](chat-events.md)。

## 会员与支付

### 套餐、订单与装扮

[US-26](../docs/development/us26-vip-renewal.md) 已实现 `GET /membership/me`。按会话返回本人会员状态，到期时保留历史期限，停止金名和生效装扮。真实商户查单联调待验证。

[US-25](../docs/development/us25-vip-decoration.md) 已实现 `GET /membership/decorations` 与 `PUT /membership/me/decoration`。仅提供平台内置装扮目录，普通账号可查看目录或传 `null` 清除，设置非空装扮要求有效 VIP（否则返回 `403 VIP_REQUIRED`）。

[US-22](../docs/development/us22-vip-orders.md) 已实现下表前三个操作。下单仅接受表中列出的 JSON 字段，查询参数、购买人、价格或权益字段均返回 `400 INVALID_REQUEST`。新订单只允许在售套餐（否则返回 `404 NOT_FOUND`），所选渠道至少有一种模式启用。服务端在校验当前账号后先核对请求编号，套餐改价或下架不影响原单重试。开发环境可演示下单，不发起真实扣款。

[US-23](../docs/development/us23-alipay-checkout.md) 与 [US-24](../docs/development/us24-wechat-pay-checkout.md) 已实现双渠道 `checkoutOrder`，要求会话和 CSRF，仅接受 `clientType`，拒绝查询参数。重试沿用原订单，回跳只触发服务端刷新，不依据浏览器参数发放。真实商户联调待验证。

[US-28](../docs/development/us28-payment-idempotency.md) 已实现本人刷新与关闭，要求会话和 CSRF，拒绝查询参数。刷新超限返回 `429 RATE_LIMITED` 和 `Retry-After` 秒数；渠道不可用返回 `503 PROVIDER_UNAVAILABLE`。

[US-27](../docs/development/us27-vip-orders-query.md) 已实现 `listOrders` 与 `getOrder`。列表只接受各一次的 `page`（1～9007199254740991，默认 1）和 `size`（1～100，默认 20），越界页保留总数并返回空数组。详情只接受 32 位小写十六进制订单号，不接受查询参数。参数错误返回 `400 INVALID_REQUEST`，他人订单与不存在的订单均返回 `404 NOT_FOUND`。两者只读本地快照，`grantedUntil` 不代替 `GET /membership/me` 的当前 `expiresAt`。

| 接口                                         | 用途（operationId）                                        | 请求                                   | 正常响应             | 其他状态                          |
| -------------------------------------------- | ---------------------------------------------------------- | -------------------------------------- | -------------------- | --------------------------------- |
| `GET /membership/plans`                      | 获取在售 VIP 套餐，按 ID 升序（`listPlans`）               | —                                      | `200 PlanList`       | 400、401、403、500                |
| `GET /membership/payment-options`            | 查询各渠道在桌面端、移动端的可用性（`listPaymentOptions`） | —                                      | `200 PaymentOptions` | 400、401、403、500                |
| `POST /membership/orders`                    | 创建本人订单并保存套餐快照（`createOrder`）                | `planId`、`channel`、`clientRequestId` | `201 Order`          | 400、401、403、404、409、500、503 |
| `GET /membership/orders`                     | 分页列出本人订单，按创建时间及 ID 降序（`listOrders`）     | 查询分页                               | `200 OrderPage`      | 400、401、403、500                |
| `GET /membership/orders/{orderId}`           | 查询本人订单的已保存结果（`getOrder`）                     | —                                      | `200 Order`          | 400、401、403、404、500           |
| `POST /membership/orders/{orderId}/checkout` | 获取本人订单的支付入口（`checkoutOrder`）                  | `clientType`（`DESKTOP` 或 `MOBILE`）  | `200 Checkout`       | 400、401、403、404、409、500、503 |
| `POST /membership/orders/{orderId}/refresh`  | 向支付平台查单并恢复一致结果（`refreshOrder`）             | —                                      | `200 Order`          | 400、401、403、404、429、500、503 |
| `POST /membership/orders/{orderId}/close`    | 核对渠道状态后关闭未支付订单（`closeOrder`）               | —                                      | `200 Order`          | 400、401、403、404、500、503      |
| `GET /membership/me`                         | **已实现**。读取本人实时会员状态（`getMyMembership`）      | —                                      | `200 MembershipView` | 400、401、403、500                |
| `GET /membership/decorations`                | **已实现**。读取平台内置装扮目录（`listDecorations`）      | —                                      | `200 DecorationList` | 400、401、403、500                |
| `PUT /membership/me/decoration`              | **已实现**。设置或清除本人装扮（`setMyDecoration`）        | `decorationCode`，传 `null` 表示清除   | `200 MembershipView` | 400、401、403、404、500           |

- `PlanList.items` 返回 `Plan`，含 `id`、`name`、`priceFen`、`currency`、`durationDays`、`enabled`。金额以人民币分计（1–100000000），`currency` 固定 `CNY`，购买时长 1–3650 天，每天按 24 小时计算。`PaymentOptions.items` 固定包含 `ALIPAY`、`WECHAT_PAY` 两个 `channel`，各自提供 `desktopEnabled`、`mobileEnabled`。
- `Order` 含 `id`、`channel`、`plan` 快照（`planId`、`name`、`priceFen`、`currency`、`durationDays`）、`paymentStatus`、`grantStatus`、`createdAt`、`expiresAt`、`paidAt`、`grantedAt`、`grantedUntil`。支付状态为 `PENDING`、`SUCCEEDED` 或 `CLOSED`，权益状态为 `NOT_GRANTED` 或 `GRANTED`，支付与发放时间及发放后有效期可为空。`OrderPage.items` 返回订单数组。
- 订单有效期为 30 分钟。下单按购买人和 `clientRequestId` 去重，相同请求仍返回原订单及 `201`，换套餐或渠道返回 `409 IDEMPOTENCY_CONFLICT`。未启用的渠道或支付模式返回 `503 FEATURE_UNAVAILABLE`。结账只接受本人未过期的待支付订单，状态不符时返回 `409 ORDER_NOT_PAYABLE`。
- `Checkout` 含 `orderId`、`mode`、`url`、`expiresAt`。支付宝桌面与移动端均返回 `REDIRECT`。[US-24 微信支付](../docs/development/us24-wechat-pay-checkout.md) 已实现桌面 Native `QR_CODE` 与移动 H5 `REDIRECT`，未启用的模式返回 `503 FEATURE_UNAVAILABLE`。
- 普通详情读取数据库中已有的状态。主动查单按购买人和订单每 5 秒最多一次，第三方失败保留原状态。关闭时以渠道核验结果为准，若支付已成功，则返回成功订单并发放权益。未调用过支付平台的订单可以在本站直接关闭。
- `MembershipView` 含 `active`、`expiresAt`、`goldName`、`decorationCode`，其中到期时间和装扮代码可为空。服务器当前时间早于 `expiresAt` 时会员有效，续费从原到期时间与发放时刻的较晚者累加。到期后停用金色昵称和专属装扮。`DecorationList.items` 的每项含 `code`、`name`、`previewPath`、`vipOnly`。普通账号可查看目录或清除选择，设置装扮要求有效 VIP，否则返回 `403 VIP_REQUIRED`。

### 支付平台通知

以下两条 POST 通知接口已实现，按平台协议独立验签，dev/test 使用受控签名和加密样本。服务端核验签名、商户或应用、订单、渠道、金额、币种及交易状态，微信通知还需解密。通知和可信查单进入同一发放流程，事务提交后才确认处理成功，同一订单只发放一次。

| 接口                           | 用途（operationId）                                | 请求                                                                 | 正常响应                                            | 其他状态 |
| ------------------------------ | -------------------------------------------------- | -------------------------------------------------------------------- | --------------------------------------------------- | -------- |
| `POST /payments/alipay/notify` | 接收支付宝通知（`receiveAlipayNotification`）      | `application/x-www-form-urlencoded`，正文为 `AlipayNotification`     | `200 text/plain`，正文为小写 `success` 或 `failure` | 500      |
| `POST /payments/wechat/notify` | 接收微信支付通知（`receiveWechatPayNotification`） | `application/json`，正文为 `WechatNotification`，另需 4 个微信签名头 | `204`，已处理或已幂等处理                           | 400、500 |

- 支付宝必填表单字段为 `sign`、`sign_type`、`app_id`、`out_trade_no`、`trade_no`、`trade_status`、`total_amount`、`seller_id`，可选 `notify_id`、`notify_time`。事务成功或重复可信成功返回 `success`，校验失败或暂时无法处理时返回 `failure`。
- 微信必填请求头为 `Wechatpay-Timestamp`、`Wechatpay-Nonce`、`Wechatpay-Serial`、`Wechatpay-Signature`。JSON 必填 `id`、`create_time`、`event_type`、`resource_type`、`resource`，可选 `summary`。`resource` 必填 `algorithm`（`AEAD_AES_256_GCM`）、`ciphertext`、`nonce`，可选 `associated_data`、`original_type`。`400` 用于签名、解密或业务校验失败，`500` 用于保存失败，两者均返回 `code: FAIL` 和 `message`。详见[外部集成说明](../docs/development/external-integrations.md)。

## 举报与治理

### 提交和查询本人举报

以下六个接口已实现（US-15），页面入口、证据与验证说明见[举报开发说明](../docs/development/us15-reports.md)。

| 接口                                | 用途（operationId）                                       | 请求                                                          | 正常响应             | 其他状态                     |
| ----------------------------------- | --------------------------------------------------------- | ------------------------------------------------------------- | -------------------- | ---------------------------- |
| `POST /reports`                     | 举报可见公开内容或本人收到的私聊消息（`createReport`）    | `targetType`、`targetId`、`reason`，私聊举报还需 `messageIds` | `201 Report`         | 400、401、403、404、409、500 |
| `GET /reports`                      | 查看本人举报列表，按创建时间及 ID 降序（`listMyReports`） | 查询分页                                                      | `200 ReportPage`     | 400、401、403、500           |
| `GET /reports/{reportId}`           | 查看本人举报状态（`getMyReport`）                         | —                                                             | `200 Report`         | 400、401、403、404、500      |
| GET /reports/{reportId}/messages    | 本人私信举报的全部所选消息（getMyReportMessages）         | —                                                             | 200 ReportedMessages | 400、401、403、404、500      |
| POST /reports/{reportId}/withdrawal | 撤回本人待处理举报（withdrawMyReport）                    | CSRF；无正文                                                  | 200 Report           | 400、401、403、404、409、500 |
| DELETE /reports/{reportId}          | 从本人历史删除已撤回或结案记录（deleteMyReport）          | CSRF；无正文                                                  | 204                  | 400、401、403、404、409、500 |

- `targetType` 可为 `POST`、`COMMENT`、`MESSAGE`。私聊证据从同一会话、同一被举报发送者发来的消息中选择 1–20 条，ID 互不重复且必须包含 `targetId`，举报人须为接收者。服务端保存所选证据快照。帖子和评论举报禁止提交 `messageIds`。
- `Report` 含 `id`、`targetType`、`targetId`、`reason`、`status`、`createdAt`、`resolvedAt`、`outcome`、`resolutionReason`。`status` 为 `OPEN`、`RESOLVED`、`REJECTED` 或 `WITHDRAWN`，处理时间、结果与处置理由可为空。`ReportPage.items` 返回举报数组。提交的举报和处置理由长度为 1–1000。

- 同一举报人对同类型同编号的帖子／评论已有 OPEN 举报，或本次任意私信与本人任一 OPEN 举报的证据重叠时，createReport 返回 409 REPORT_ALREADY_PENDING，整个请求不写入。更换原因或 targetId、调整消息顺序不能绕过；不同用户互不影响，撤回或结案后可重新举报。并发请求在举报人账号锁内检查和写入。
- Report 包含 withdrawnAt（未撤回为 null）、targetAuthorName（被举报人的当前显示名）、targetLabel（详情的可访问内容标题／摘要）、targetUrl（站内链接，不可访问时为 null）。标题为「对<用户名>的<类型>的举报」；总览仅链接举报详情，不展示内容摘要或原因。
- 私信 targetLabel 为按发送顺序的首条消息前 80 码点加「等N条私信」。targetUrl 携带 reportId，目的页通过 getMyReportMessages 读取完整选择集，按 sequence 升序展示全部所选消息。ReportedMessages 含 conversationId、senderId、messages（id、sequence、body、createdAt），不包含未选上下文；他人、非私信、已个人删除的举报统一 404。撤回后仍可查阅；读取仍校验账号与接收者权限。
- 仅本人 OPEN 可撤回，重复撤回返回原结果；已结案返回 REPORT_ALREADY_RESOLVED。OPEN 删除返回 REPORT_STILL_OPEN，其他结束状态删除仅隐藏本人记录，保留后台证据；重复删除本人记录仍返回 204。并发处置与撤回不能同时成功。

### 举报队列、证据与处置

公开举报按对象合并，版主只处理授权板块，管理员可处理全站公开内容。用户撤回的举报从所有管理响应中排除，不计入数量；本人删除已结案记录仍保留治理历史。

| 接口                                                        | 用途（operationId）                           | 请求                                           | 正常响应             |
| ----------------------------------------------------------- | --------------------------------------------- | ---------------------------------------------- | -------------------- |
| GET /moderation/reports                                     | 合并对象队列（listModerationReports）         | page、size、status（OPEN／RESOLVED／REJECTED） | ReportTargetQueue    |
| GET /moderation/reports/{targetType}/{targetId}/evidence    | 展开对象的有效原因与证据（getReportedTarget） | POST／COMMENT、对象 ID                         | ReportTargetEvidence |
| POST /moderation/reports/{targetType}/{targetId}/resolution | 统一处理待处理举报（resolveReportedTarget）   | action、reason、reportIds                      | ReportTargetEvidence |
| POST /moderation/content-actions                            | 直接管理公开内容（moderateContent）           | targetType、targetId、action、reason           | 201 Audit            |

GET /moderation/content-actions（listContentActions）按当前板块权限分页读取公开处理记录，targetType／targetId 须同时提供；GET /moderation/contents/{targetType}/{targetId}（getManagedContent）读取当前内容与恢复条件。旧版 REPORT／举报编号引用在读取时通过原举报映射为公开对象，与新版记录共同参与历史与恢复版本判断，原审计不回写；历史 NO_ACTION 仅展示。直接操作和举报处置共用审计来源；历史标题与作者名按当前内容显示，理由、操作人 ID 与时间保留原记录。RESTORE 只适用于 HIDDEN，且板块启用、父帖可见；不恢复 DELETED，不联动恢复单独隐藏的评论。

队列每个 targetType＋targetId 仅一条，total 为对象数，按 firstReportedAt、targetType、targetId 升序。状态优先 OPEN，否则曾有成立为 RESOLVED，其余为 REJECTED。详情 reports 数组包含各条有效原因、时间、原始快照及处置结果，不包含举报者身份。全部撤回时详情返回 404。

处置只接受 HIDE_CONTENT／DISMISS，reportIds 必须精确等于当前待处理集合，否则 `409 REPORT_SET_CHANGED`。相同批次的 action＋reason＋完整 reportIds 重试幂等。成立时统一隐藏、结案，并给作者发送一条系统消息；驳回不发送成立通知。内容、批量状态、审计、通知同事务回滚。直接 HIDE／CLOSE_COMMENTS／OPEN_COMMENTS 不代替举报结案。RESTORE 携带 expectedHideAuditId 恢复展示，保留原审计与举报结论；状态或最近隐藏记录变化返回 CONTENT_STATE_CHANGED。

US-17 已实现 GET /admin/message-reports（page、size、status；PrivateReportPage）、GET /moderation/reports/{reportId}/evidence（PrivateReportEvidence）和 POST /moderation/reports/{reportId}/resolution（ReportResolution → PrivateReportEvidence）。正常管理员可直接读取指定举报的选中消息快照及处理，不需要分派；队列排除撤回记录及敏感文本。分派端点、筛选和响应字段已移除；旧数据库分派列保留但不参与授权。处置仅 RESTRICT_ACCOUNT／DISMISS，相同处理者及 action＋reason 重放幂等；其他管理员抢先结案返回 409 REPORT_ALREADY_RESOLVED。成立时原子限制账号并通知作者，审计和通知不复制私信或自由文本核查理由。

### 系统消息

| 接口                            | 用途                    | 响应                     |
| ------------------------------- | ----------------------- | ------------------------ |
| GET /notifications              | 本人消息倒序分页        | SystemNotificationPage   |
| GET /notifications/unread-count | 本人未读数              | SystemNotificationUnread |
| POST /notifications/{id}/read   | 幂等标记已读，要求 CSRF | SystemNotification       |

消息包含被处理内容标识及处理理由，不含举报者身份或原因；其他人的消息与不存在均返回 404。未登录 401、受限 403；无客户端创建系统消息的接口。数据库提交成立结果时自动持久化通知，页面按 30 秒轮询更新未读数。

### 管理员后台

以下接口均要求管理员授权。账号、板块、审计查询、账号 VIP 改期、套餐维护和订单只读查询已实现。管理写操作提交理由，并记录操作者、对象和时间。

| 接口                                      | 用途（operationId）                                     | 请求                                                                 | 正常响应             | 其他状态                     |
| ----------------------------------------- | ------------------------------------------------------- | -------------------------------------------------------------------- | -------------------- | ---------------------------- |
| `GET /admin/boards`                       | 读取全部板块，含停用板块（`listAdminBoards`）           | —                                                                    | `200 BoardAdminList` | 400、401、403、500           |
| `POST /admin/boards`                      | 创建板块（`createBoard`）                               | `code`、`name`、`description`、`sortOrder`、`enabled`、`reason`      | `201 BoardAdmin`     | 400、401、403、409、500      |
| `PUT /admin/boards/{boardId}`             | 修改、停用或重新启用板块（`updateBoard`）               | `name`、`description`、`sortOrder`、`enabled`、`reason`              | `200 BoardAdmin`     | 400、401、403、404、500      |
| `GET /admin/users`                        | 查询账号及授权，按 ID 升序（`listAdminUsers`）          | 查询分页、`keyword`（昵称字面子串）                                  | `200 AdminUserPage`  | 400、401、403、500           |
| `PUT /admin/users/{userId}/restriction`   | 限制或恢复账号（`updateRestriction`）                   | `restricted`、`reason`                                               | `200 AdminUser`      | 400、401、403、404、409、500 |
| `PUT /admin/users/{userId}/roles`         | 替换账号的管理授权（`updateRoles`）                     | `administrator`、`moderatedBoardIds`（去重的板块 ID 数组）、`reason` | `200 AdminUser`      | 400、401、403、404、409、500 |
| `GET /admin/membership/plans`             | 读取全部套餐，含下架项，按 ID 升序（`listAdminPlans`）  | —                                                                    | `200 PlanList`       | 400、401、403、500           |
| `POST /admin/membership/plans`            | 创建套餐（`createPlan`）                                | `name`、`priceFen`、`currency`、`durationDays`、`enabled`、`reason`  | `201 Plan`           | 400、401、403、500           |
| `PUT /admin/membership/plans/{planId}`    | 修改或下架套餐（`updatePlan`）                          | `name`、`priceFen`、`currency`、`durationDays`、`enabled`、`reason`  | `200 Plan`           | 400、401、403、404、500      |
| `DELETE /admin/membership/plans/{planId}` | 删除已下架套餐（`deletePlan`）                          | `reason`                                                             | `204`                | 400、401、403、404、409、500 |
| `GET /admin/membership/orders`            | 查询订单，按创建时间及 ID 降序（`listAdminOrders`）     | 查询分页、`buyerId`、`orderId`                                       | `200 AdminOrderPage` | 400、401、403、500           |
| `GET /admin/audit-events`                 | 查询治理审计，按创建时间及 ID 降序（`listAuditEvents`） | 分页、actorRole、actorName、targetType、reportRelated                | `200 AuditPage`      | 400、401、403、500           |

- `BoardAdmin` 由普通板块字段加 `sortOrder` 和 `enabled` 组成。`BoardAdminList.items` 按 `sortOrder`、`id` 升序。创建时的 `code` 限 1–40 字符，以小写字母开头，其余可为小写字母、数字或连字符，创建后固定。重复代码返回 `409 BOARD_CODE_CONFLICT`。停用后该板块的内容从普通列表、搜索和详情中隐藏，重新启用时只恢复未删除、未隐藏的内容。
- `AdminUser` 含 `id`、`displayName`、`status`、`permissions`（`PermissionSet`），`AdminUserPage.items` 返回账号数组。限制账号会关闭该账号的 WebSocket 并拒绝新的业务访问。禁止限制本人或限制、撤权最后一个正常管理员，冲突码为 `LAST_ADMIN_PROTECTED`。替换管理授权时校验板块均存在。
- 套餐变更只影响新订单。`AdminOrderPage.items` 中的 `AdminOrder` 比普通 `Order` 多 `buyerId` 和 `buyerDisplayName`（当前昵称），查询只读。`AuditPage.items` 返回审计记录数组。

套餐名称去首尾空白后为 1—60 字，金额 1—100000000 分，时长 1—3650 天，币种仅 CNY；enabled 及 reason 必填。套餐写操作同事务保存 CREATE_MEMBERSHIP_PLAN / UPDATE_MEMBERSHIP_PLAN 审计（targetType=PLAN），平台审计可按 VIP 套餐筛选。下架不影响已创建订单继续按原快照支付，已下架套餐可删除：从列表移除且不能再编辑或上架，历史引用保留；在售套餐返回 409 PLAN_NOT_DISABLED。删除与 DELETE_MEMBERSHIP_PLAN 审计同事务，重复请求返回 204 且不重复写审计。套餐修改与新订单快照读取互斥，完整更新按锁顺序提交。订单查询不调用支付渠道、不关闭超时订单、不发放会员；buyerId / orderId 精确匹配并取交集，未知或重复参数返回 400，越界页返回空 items 和实际 total。

## 开发环境

| 接口                | 用途（operationId）                                                      | 请求                                  | 正常响应                 | 其他状态      |
| ------------------- | ------------------------------------------------------------------------ | ------------------------------------- | ------------------------ | ------------- |
| `POST /dev/session` | **已实现**。用固定开发身份建立普通用户会话（`createDevelopmentSession`） | `userId`，范围 `1001–1006`，另需 CSRF | `200 User`，会话标识轮换 | 400、403、404 |

开发登录公开给 `dev`／`test` 环境的调用者，生产环境不注册该路由。流程为先请求 `GET /auth/csrf`，再带上 Cookie 和 CSRF 请求头建立会话。登录后重新获取 CSRF，可用 `GET /auth/me` 确认当前用户。

接口字段、长度、枚举及各状态的精确定义以 [OpenAPI 契约](openapi.yaml)为准。

## US-16 实施范围

公开举报按对象合并的队列、证据与处置，以及本人系统消息均已实现。联调账号、事务规则和验收步骤见 [US-16](../docs/development/us16-moderation.md)。需求增量见 [举报合并与作者通知](../docs/requirements/changes/CR-2026-12-21-us16-report-groups.md)。

## US-17 第一阶段

账号与角色、板块、私信治理和平台审计的联调与初始化步骤见 [US-17](../docs/development/us17-administration.md)。V13 新增管理互斥行、私信队列索引和分派理由，系统通知增加 MESSAGE 类型。

### 管理员调整会员期限（US-17）

PUT /admin/users/{id}/membership，正常管理员 + CSRF，仅本人或非管理员目标，其他管理员返回 409 ADMIN_PEER_PROTECTED；请求 {expectedExpiresAt, expiresAt, reason}，返回 200 MembershipView。两个时间字段均须显式提交，支持带时区的 RFC3339 字符串，最多毫秒，范围 1970—9999 年。expectedExpiresAt=null 表示账号原来无期限；expiresAt=null 表示按服务端当前时间立即终止。旧期限不符为 409 MEMBERSHIP_STATE_CHANGED，客户端重新读取 GET /admin/users 的 membership 并再次确认。未认证 401、越权/受限/CSRF 403、账号不存在 404、输入不合法 400。

审计 ADJUST_MEMBERSHIP_EXPIRY 的 previousExpiresAt/newExpiresAt 保存调整前后时间，其他审计两字段为空。更新与审计原子提交，不改动订单或支付发放历史，保留装扮选择和管理权限；与新支付发放按账号 → 权益锁顺序串行。

US-17 管理交互调整：DELETE /admin/boards/{boardId} 接收 {reason}，CSRF 必需；成功 204，启用中 409 BOARD_NOT_DISABLED。以 V15 的 deleted_at 移除已停用板块，禁止重新启用、授权及复用代码，保留历史内容与审计；重复删除不重复审计。删除、清理该板块版主范围和审计同事务。

审计筛选按当前操作人角色（ADMINISTRATOR／MODERATOR）及昵称字面子串，兼任者归管理员，失去管理授权者可用“全部”与昵称查询。对象类型 USER／BOARD／POST／COMMENT／MESSAGE 与 reportRelated=true／false 独立取交集，各参数省略表示全部。移除 actorId、targetId 搜索；响应保留原始引用，新增 actorName、actorRole、objectType、reportRelated。历史 REPORT 引用解析为实际被举报对象；公开举报核查/处置亦归为举报类，直接隐藏/恢复等归非举报。不改写旧审计。

管理员保护补充：GET /admin/users 的 activeAdministratorCount 为全站 ACTIVE 管理员总数，不受搜索及分页影响。PUT /admin/users/{userId}/roles 和 /restriction 均拒绝修改其他管理员（含受限管理员），与 VIP 改期共用 ADMIN_PEER_PROTECTED。限制本人或撤销最后一名正常管理员仍为 LAST_ADMIN_PROTECTED。本人成功撤销授权后，前端更新权限并返回广场，不继续读取管理员列表；冲突则重新读取计数。权限必须在账号锁内实时核验，前端按钮及计数仅用于交互提示。
