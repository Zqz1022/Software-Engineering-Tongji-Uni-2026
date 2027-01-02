# 开发接口契约

[openapi.yaml](openapi.yaml) 是 HTTP 接口的唯一维护入口，当前版本为 `1.1.0`，对应现行 SRS 1.1。前端 `src/api/schema.d.ts` 由它生成，不手工维护。契约描述目标行为；`x-implementation: planned` 表示尚未实现，不能因为出现在类型文件中就直接调用或宣称验收完成。

原契约 1.0.0 的评审记录见[第 6 课设计评审单](../docs/reviews/lesson06-design-review.md)；现行 1.1.0 的认证实现随 PR #90 合入，本次文档同步另经 PR 评审。[接口设计说明](../docs/design/interface-design.md)记录版本变更，`/api/v1` 路径与现有 Schema 保持一致。后续变更记录见接口设计说明。

## 阅读入口与当前状态

2026-12-31：按[认证变更](../docs/requirements/changes/CR-2026-12-31-email-auth.md)实现四个邮箱认证端点，移除原 planned OAuth 接口与类型。使用方法见[邮箱认证](../docs/development/email-auth.md)，其余资源模型和 /api/v1 前缀保持。

- [按模块阅读 API](api-reference.md)：各操作的请求、响应、权限和业务规则。
- [故事与接口覆盖](story-coverage.md)：28 条 US 的负责人和 operationId。
- [四人实施约定](../docs/development/implementation-contracts.md)：模块依赖、跨模块服务、页面及联调顺序。
- [数据设计](../docs/development/data-design.md)：表、字段、唯一约束、事务与状态。
- [私聊事件说明](chat-events.md)及[事件 JSON Schema](chat-events.schema.json)：WebSocket 与重连。
- [外部集成](../docs/development/external-integrations.md)：邮件、两种支付的协议与配置。
- [开发验收清单](../docs/development/acceptance-matrix.md)：每个人要交付的正常、失败、权限和并发证据。

原框架的 6 个 HTTP 操作标记为 `implemented`：GET /auth/options、/auth/csrf、/auth/me、/boards，POST /auth/logout、/dev/session；这仅指已有代码，不代表用户故事完成。US-02 另实现 GET/PATCH /users/me/profile、GET /users/{userId}/profile 、GET /campuses，以及 PUT /users/me/avatar、GET /users/{userId}/avatar；会员展示读取基础不代表 US-25 完成。私聊模块另实现会话、历史、发送、已读、拉黑、一次性票据及只读 WebSocket 共 11 个操作。实现不代表故事已完成跨模块验收，完整操作说明见 [私聊实现与验收](../docs/development/chat.md)。开发登录不作为邮箱注册验收。

US-03 广场使用 `GET /boards`、`GET /campuses` 和 `GET /posts`。[US-09 搜索与校区筛选](../docs/development/us09-search.md) 复用列表的 `keyword`、`campus` 和 `boardId` 可选参数。[US-04](../docs/development/us04-publish.md) 已实现 `POST /posts` 和发布后刷新所需的 `GET /posts/{postId}`。[US-05](../docs/development/us05-detail.md) 新增 `GET /posts/{postId}/comments`，详情页已接入公开评论和楼主私聊。[US-06](../docs/development/us06-comment.md) 已实现 `POST /posts/{postId}/comments`。[US-08](../docs/development/us08-delete.md) 已实现 `DELETE /posts/{postId}` 和 `DELETE /comments/{commentId}`。

[US-07 编辑本人帖子](../docs/development/us07-edit.md) 使用 `PUT /posts/{postId}` 提交完整的 `PostInput`，成功返回更新后的 `Post`。跨板块移动的治理联调见该故事的验收说明。

[US-15 提交举报](../docs/development/us15-reports.md) 已实现 POST /reports、GET /reports、GET /reports/{reportId}、GET /reports/{reportId}/messages、POST /reports/{reportId}/withdrawal、DELETE /reports/{reportId}，接入帖子、评论和私聊选定消息，并提供本人举报记录页面、原内容定位、完整私信选择集及撤回／删除；删除只影响本人历史，保留后台证据。公开举报处理与当前板块处理记录由 US-16 提供；直接隐藏／评论开关会写审计，RESTORE 校验最近隐藏记录并追加审计；私信及账号／板块／审计由 [US-17 第一阶段](../docs/development/us17-administration.md)提供，另提供按账号调整 VIP 到期时间，套餐维护及订单只读查询见 [US-17 会员运营](../docs/development/us17-membership-operations.md)。

[US-22 套餐与下单](../docs/development/us22-vip-orders.md) 已实现 `GET /membership/plans`、`GET /membership/payment-options` 和 `POST /membership/orders`。dev/test 可验证两种渠道的待支付订单与幂等重试。

[US-23 支付宝充值](../docs/development/us23-alipay-checkout.md) 已实现 `checkoutOrder` 的支付宝桌面与移动跳转。[US-24 微信支付](../docs/development/us24-wechat-pay-checkout.md) 已实现桌面 Native `QR_CODE` 与移动 H5 `REDIRECT`，未启用的模式返回 `503 FEATURE_UNAVAILABLE`；真实商户联调尚未验证。

[US-27 本人订单与会员期限](../docs/development/us27-vip-orders-query.md) 已实现 `listOrders` 和 `getOrder`。两个 GET 仅返回会话本人已保存的订单，不调用支付渠道。

[US-28 支付核验与恢复](../docs/development/us28-payment-idempotency.md) 已实现 `refreshOrder`、`closeOrder`、`receiveAlipayNotification`、`receiveWechatPayNotification`。dev/test 使用受控替身和真实验签流程，不代表真实商户联调通过。

会员状态读取和到期规则见 [US-26](../docs/development/us26-vip-renewal.md)。

[US-25 金色昵称与主页装扮](../docs/development/us25-vip-decoration.md) 已实现 `GET /membership/decorations` 和 `PUT /membership/me/decoration`，提供平台内置静态装扮目录、VIP 专属设置与清除、以及帖子／评论／个人主页统一的金色昵称和主页装扮展示。

在 frontend 目录执行：

```sh
pnpm api:generate
pnpm api:check
pnpm typecheck
```

`api:check` 校验 OpenAPI 结构、生成类型是否同步；不验证后端实际响应。后端接口测试必须核对状态、响应字段和业务效果。禁止把计划接口自动当作 Mock 成功响应接入 prod。

## 公共约定

| 项目       | 约定                                                                                                                                                                                             |
| ---------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 路径与格式 | `/api/v1`；通常 application/json；成功为资源或列表，204 无正文。支付通知和 WebSocket 握手按各自协议。                                                                                            |
| 认证       | HttpOnly 的 SESSION Cookie，生产 Secure、SameSite=Lax；前后端同源。客户端不持久保存密码或验证码。除标明 public 的登录入口及签名通知外均需有效会话、正常账号。                                    |
| CSRF       | GET /auth/csrf 后，POST/PUT/PATCH/DELETE 携带 Cookie 和 X-CSRF-TOKEN；匿名登录发起也要求 token。登录／注销后重新获取。只对两条精确支付通知路径豁免；注册、登录、发码、重置均需要 CSRF。          |
| 参数       | 自有 JSON 请求拒绝未知字段；不得接受客户端作者、购买者、角色或支付结果。外部通知允许平台附加字段并按平台协议验签。                                                                               |
| ID         | 已有 User.id 保持整数兼容；所有数字 ID 和 sequence 在 1…9007199254740991 内；请求 UUID 为标准 UUID 字符串；订单 ID 是 32 位小写十六进制。                                                        |
| 文本       | 纯文本，页面转义输出；昵称 trim 后 2—40、标题 trim 后 1—120、帖子正文 1—20000、评论/消息 1—2000 个 Unicode 码点。正文保留原文，拒绝纯空白；使用 codePointCount／Array.from，而非 UTF-16 length。 |
| 时间       | 数据库存 UTC，API RFC3339、UTC Z、毫秒精度，页面北京时间；每次事务使用注入 Clock 取得一次 now；到期判断是 now < expiresAt。                                                                      |
| 分页       | page 从 1 开始，size 默认 20、最大 100；响应 items/page/size/total；超出尾页为空。动态列表不承诺快照，客户端按 ID 去重。消息历史使用专用 sequence 游标，规则见事件说明。                         |
| 金额和时长 | CNY，priceFen 为整数分，禁止浮点；durationDays 表示 N×24 小时，不是日历月。套餐范围见 schema。                                                                                                   |
| 错误       | 自有 API 返回 code/message/status；前端按 code 处理，不匹配中文文案。不得在 message 返回凭据、SQL、他人正文。                                                                                    |
| 幂等       | 消息由发送者+clientRequestId、订单创建由购买者+clientRequestId 去重。同键不同内容 409。支付结果按订单去重。一般 POST 不承诺自动去重，结果未知时先查询；按钮 pending 时禁用。                     |
| 权限       | permission/canX 字段只用于界面提示；服务端每次查询账号、资源归属及授权。未登录 401；受限及明确权限不足 403；他人会话/订单/举报与不存在对象统一 404。                                             |

普通账号首次登录校区为空；编辑本人资料时必须选择一个校区；发帖校区始终必填。邮箱注册只设置初始昵称，未上传头像时显示默认图标。US-02 支持本人 JPEG/PNG 上传，2 MiB、宽高各 4096 像素上限，详情见[需求变更](../docs/requirements/changes/CR-2026-12-11-us02-avatar.md)。图片加载失败时也显示默认图标。邮箱重登和密码重置都保留本站头像、昵称及校区，编辑资料不能修改登录邮箱或凭据。

## 错误码与前端处理

| HTTP | code                                                                                                          | 处理                                                                               |
| ---- | ------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- |
| 400  | INVALID_REQUEST                                                                                               | 显示输入错误；不写入；包括长度、纯空白、未知字段、非法游标及枚举。                 |
| 401  | UNAUTHENTICATED                                                                                               | 清除本地会话视图，回登录页；不自动重发写请求。                                     |
| 403  | FORBIDDEN / ACCOUNT_RESTRICTED / VIP_REQUIRED                                                                 | 分别表示权限或 CSRF 拒绝、本人受限、专属装扮要求有效 VIP；刷新状态，不显示为成功。 |
| 404  | NOT_FOUND                                                                                                     | 资源不存在或对当前用户不可见，不区分他人私有资源。                                 |
| 409  | SELF_CHAT / CHAT_BLOCKED / TARGET_RESTRICTED                                                                  | 不能自聊、任一方向拉黑、接收方受限；保留输入，不发送。                             |
| 409  | IDEMPOTENCY_CONFLICT                                                                                          | 请求键复用但业务内容不同；拒绝覆盖原结果，用户新操作才换新键。                     |
| 409  | COMMENTS_CLOSED / ORDER_NOT_PAYABLE                                                                           | 刷新帖子或订单；不能强行提交。                                                     |
| 409  | REPORT_ALREADY_RESOLVED / REPORT_SET_CHANGED / REPORT_STILL_OPEN / BOARD_CODE_CONFLICT / LAST_ADMIN_PROTECTED | 刷新治理数据或修正请求；不改写已处理结果，不移除最后正常管理员。                   |
| 429  | RATE_LIMITED                                                                                                  | 按 Retry-After 秒数重试，不丢弃消息原请求标识。                                    |
| 503  | PROVIDER_UNAVAILABLE / MAIL_UNAVAILABLE / FEATURE_UNAVAILABLE                                                 | 邮件发送失败或未启用验证时提示稍后重试，密码登录可用。支付异常按原单查验。         |
| 500  | INTERNAL_ERROR                                                                                                | 提示失败或结果待确认；利用幂等键及查询恢复，不能直接当作未写入。                   |

US-02 已将 requireActive 的受限错误改为 ACCOUNT_RESTRICTED，并补充接口测试；其余使用 ResponseStatusException 的兼容错误仍为 REQUEST_REJECTED。所有新业务操作要求通用 500 错误处理；原有 6 条契约保留其兼容定义。

US-17 私信举报由正常管理员直接核查与处置，不再提供分派接口或分派筛选；撤回返回 404，另一管理员抢先结案返回 409 REPORT_ALREADY_RESOLVED。删除板块必须先停用，否则返回 409 BOARD_NOT_DISABLED；删除保留历史内容和审计。部署初始化的 ADMIN_BOOTSTRAP_UNAVAILABLE 仅用于拒绝已有正常管理员或目标缺少真实身份的初始化命令，不提供对应 HTTP 入口。

邮箱认证错误码为 INVALID_CREDENTIALS、INVALID_VERIFICATION_CODE、EMAIL_REGISTERED、MAIL_UNAVAILABLE、FEATURE_UNAVAILABLE、ACCOUNT_RESTRICTED、RATE_LIMITED。邮件提供方原始错误不返回给客户端。支付通知应答不采用本表，按 OpenAPI 中的渠道定义执行。

## 示例

GET /posts?page=1&size=20&boardId=1&campus=JIADING&keyword=组队；三个筛选条件取交集。客户端不拼接 SQL。

```json
{
  "clientRequestId": "3698d026-6a50-4e5e-9293-cbaf124a5c42",
  "body": "一起讨论课程设计吗？"
}
```

这是 sendMessage 的请求体，conversationId 来自 URL，senderId 来自会话。超时重试保留相同请求体；服务端持久化后才以 Message 响应确认。

## 变更规则

先在 Issue 记录受影响 US、operationId 和协作者，再同步改契约、类型、实现与测试；不要在 Java DTO、前端和文档中分别发明字段。新增必填字段、枚举或权限变化必须让调用者参与评审。本契约的接口选择、长度和状态是开发设计决定；改变 SRS 验收语义时另走需求变更，不能只改契约。

本次文档与契约由 OpenAI Codex 辅助编写，PR 人工评审和实际实现测试各自留证。设计版本不等同软件 Release。

头像上传使用 multipart/form-data，仅 file 一项，浏览器自动设置 boundary；仍需当前会话的 X-CSRF-TOKEN。400 INVALID_AVATAR 表示图片格式/内容/尺寸不合法，413 AVATAR_TOO_LARGE 表示超出文件或请求上限。保存成功返回版本化同源相对 URL，PublicUser.avatarUrl 可为可信外部 HTTPS 或本站相对地址。图像 GET 仍需正常账号，返回 PNG 与 Cache-Control: no-store。

US-17 管理员保护新增 409 ADMIN_PEER_PROTECTED：角色授权、账号限制/恢复、VIP 改期均不能操作其他管理员；这是目标保护冲突，不应清除操作者仍有效的管理员身份。用户列表额外返回全站 activeAdministratorCount；最后一名正常管理员的身份复选框禁用，自我撤权成功返回广场。

US-17 人工改期新增 409 MEMBERSHIP_STATE_CHANGED，表示表单中的旧期限与数据库不符，应刷新后重新确认。PUT /admin/users/{id}/membership 只调整权益并记录前后值，不改写订单支付状态；详见 [接口说明](api-reference.md)。

US-17 支持 DELETE /admin/membership/plans/{planId}（reason + CSRF）：仅已下架套餐可删除，在售返回 409 PLAN_NOT_DISABLED；删除后列表不可见且不能重新上架，历史订单与会员权益保留，重复删除不重复写审计。
