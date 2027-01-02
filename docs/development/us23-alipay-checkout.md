# US-23 使用支付宝完成 VIP 充值

Refs #34 · FR-21 · UC-21（SC-21-01～07）。本次交付代码及测试用例，不代表真实商户验收通过。

## 发起、返回与取消

1. 本人登录并携带 CSRF，向 `POST /api/v1/membership/orders/{orderId}/checkout` 仅提交 `clientType`。桌面 `DESKTOP` 使用 `alipay.trade.page.pay`，移动 `MOBILE` 使用 `alipay.trade.wap.pay`，均返回 `REDIRECT`。微信订单仍可在开发环境创建，但支付入口待 US-24，返回 `503 FEATURE_UNAVAILABLE`。
2. 复用 US-28 短事务，依次锁账号、权益和订单。非本人返回 404；非待支付或到达截止时间返回 `409 ORDER_NOT_PAYABLE`。模式不可用不写标记。先提交 `provider_request_started=true`，再在事务外签名。失败返回 `503 PROVIDER_UNAVAILABLE`，保留标记，重试使用原订单号、金额及截止时间。
3. 浏览器仅跳转 HTTP(S) URL，不插入平台 HTML。返回 `/vip/orders/{id}?from=alipay` 或携带上述支付宝 `method` 时，先读取本人快照，对待支付支付宝订单自动刷新一次。`paid`、`status`、金额等参数都不是支付凭据。普通详情访问只读；刷新限流遵循 `Retry-After`。
4. 未发起的订单可本地关闭。已发起则先 `alipay.trade.query`，等待支付才调用 `alipay.trade.close`。关单遇到状态冲突再次查单，可信成功优先。签名错误、渠道不可达或结果不确定时保留原状态，不凭取消操作扣减会员期限。成功通知和查单共用 [US-28 发放事务](us28-payment-idempotency.md)，单笔发放截止时间与当前总期限分别展示。

## 配置边界

- `app.payments.test-double.enabled=true` 仅限 dev/test 且不能包含 prod。替身使用临时 RSA-2048 密钥、`dev-alipay-app` 和同一签名器，跳往 `app.chat.public-origin` 下的订单详情（默认 `http://127.0.0.1:5173`）。没有模拟付款 HTTP 接口。未注入查单结果时刷新返回 503，订单仍待支付；短时间再次刷新可能返回 429。
- 真实适配器关闭替身。设置 `APP_PUBLIC_ORIGIN` 为固定 HTTPS 站点（无尾斜杠），`ALIPAY_NOTIFY_URL` 必须严格等于该值加 `/api/v1/payments/alipay/notify`。不使用请求 Host。`ALIPAY_GATEWAY` 仅允许 `https://openapi.alipay.com/gateway.do` 或 `https://openapi-sandbox.dl.alipaydev.com/gateway.do`。
- 设置 `ALIPAY_APP_ID`、`ALIPAY_SELLER_ID`。优先通过 `ALIPAY_PRIVATE_KEY_PATH`（商户 PKCS#8 PRIVATE KEY PEM）和 `ALIPAY_PUBLIC_KEY_PATH`（支付宝 X.509 PUBLIC KEY PEM）读取只读挂载的文件。容器或 Dokploy 也可通过 `ALIPAY_PRIVATE_KEY`、`ALIPAY_PUBLIC_KEY` 注入单行 Base64；仅在对应的 `*_KEY_PATH` 未设置或为空白时读取，文件无效时不回退。
- 配置输出保持脱敏，密钥不得提交到 Git，不记录完整签名 URL 或报文。出站请求签名包含 `sign_type=RSA2`，异步通知按原通知规则验签；查单与关单验证原始响应对象字节，不重排 JSON。
- `OUTBOUND_CONNECT_TIMEOUT_MS` / `OUTBOUND_READ_TIMEOUT_MS` 默认 3000 / 5000。按已开通产品分别启用 `ALIPAY_DESKTOP_ENABLED`、`ALIPAY_MOBILE_ENABLED`；非演示环境缺少完整配置却启用时拒绝启动。配置不全时不能发起、查单或关单。已有通知验签配置独立保留。

## 验证范围

静态与契约检查：前端 `api:generate`、`format`、`format:check`、`api:check`、`typecheck` 及 `git diff --check`。这些检查不验证支付结果。

本次未运行：JUnit（`CheckoutInputTest`、`AlipayCheckoutSignerTest`）、MySQL `MembershipAlipayCheckoutIT`、Vitest 两个 VIP 页面用例、Playwright `membership.spec.ts`。端到端场景仅使用 1001 创建待支付订单及取消未发起订单，不模拟成功。真实商户需按[外部集成 §5](external-integrations.md)分别核验产品权限、回调、查单、取消、超时与竞态，脱敏留证后再验收。
