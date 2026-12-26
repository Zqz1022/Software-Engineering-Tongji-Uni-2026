# US-27 查看本人的充值订单和会员期限

李灏文负责 [Issue #38](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/38)，对应 [US-27](../requirements/user-stories.md#us-27)、FR-25、[UC-25](../requirements/use-cases-and-scenarios.md)。验收见[清单](acceptance-matrix.md)。使用 Refs #38；真实支付宝、微信支付商户查单依赖 US-23／24，不以本地替身代替渠道验收。

## 查询与核对

- 在 /vip 的“我的充值订单”中每页显示 10 笔，创建成功后重读第一页。回执和列表都可进入 /vip/orders/:orderId。账号切换后清空旧数据，忽略过期响应。
- `GET /api/v1/membership/orders` 仅接受各一次的十进制数字 page（1～9007199254740991，默认 1）、size（1～100，默认 20）。按会话买家计数，先用除法判断是否超过末页，再计算偏移量。空页仍返回原 page、size 和 total。使用 V11 的 ix_order_buyer，按创建时间、订单号依次降序。
- `GET /api/v1/membership/orders/{orderId}` 不接受查询参数，编号为 32 位小写十六进制。无会话返回 401，受限账号返回 403 ACCOUNT_RESTRICTED，非法参数返回 400 INVALID_REQUEST。他人订单和不存在的订单统一返回 404 NOT_FOUND。两个 GET 均不查渠道、不关单、不发放。
- 详情按北京时间显示。订单 expiresAt 是支付截止时间；grantedUntil 是本笔发放时的权益截止时间。若首次在 T 发放 30 天，随后续费 90 天，第一单仍显示 T + 30 天，第二单显示 T + 120 天。“当前会员总期限”取自 [US-26](us26-vip-renewal.md) 的 GET /api/v1/membership/me，反映续费和人工调整。
- “刷新支付结果”调用 [US-28](us28-payment-idempotency.md) 的 POST /api/v1/membership/orders/{orderId}/refresh（需要 CSRF），成功后重读会员状态。429 按 Retry-After 倒计时，缺失时用 5 秒；503 或网络错误仅提示，不改已显示的快照。浏览器地址中的 paid、status 不作为支付凭据。

## 验证边界

静态检查：前端 api:generate、format、format:check、api:check、typecheck 及 git diff --check。静态检查不代表以下测试已通过。

以下用例已编写，本轮未执行，留给李灏文验证：

- MembershipOrderQueryTest：数字边界、非法参数和末页判断。MembershipOrderQueryIT 复用 MembershipPaymentSupport 的上下文、临时账号和固定时钟，验证排序、隔离、延迟支付续期、503 与 429。
- Vitest：VipPage、VipOrderList、VipOrderDetailPage 的回执跳转、翻页、账号切换、期限区分、失败保留及倒计时。
- Playwright：启动 dev 后端，1001 创建待支付订单，检查列表、详情、刷新、限流和窄屏布局；1004 验证越权拒绝。用例不修改会员期限。预期截图为 us27-vip-orders.png、us27-order-detail-desktop.png、us27-order-detail-mobile.png，本轮未生成。
- 真实渠道：待商户接入后验证通知延迟时的主动查单与实际发放。
