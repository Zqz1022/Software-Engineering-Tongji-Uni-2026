# US-28 支付通知幂等、核验与恢复

李灏文负责 [Issue #39](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/39)，对应 [US-28](../requirements/user-stories.md#us-28)、FR-26、BR-15、[UC-26 与 SC-21-01～07](../requirements/use-cases-and-scenarios.md)。验收见[清单](acceptance-matrix.md)，事务约定见[数据设计 §7](data-design.md)。

本轮只实现通知、主动核对、关单和超时补偿。没有支付入口、订单列表或详情页面，没有真实商户 HTTP 查单或关单。创建订单本身不扣款、不发放权益。使用 Refs #39，真实渠道联调另行留证。

## 接口与事务

- 只有 `POST /api/v1/payments/alipay/notify` 和 `POST /api/v1/payments/wechat/notify` 免会话和 CSRF。支付宝对非空表单字段（除 sign、sign_type）排序后验 RSA2，拒绝重名参数，精确换算人民币分。微信先核对平台公钥 ID 和 ±300 秒时间窗，对原始请求字节验签，再用 AES-256-GCM 解密。每次重放也必须核验。
- 商户和应用来自服务端信任配置。通知与查单统一进入 PaymentResultService；先取购买者 ID，再依次锁 app_user、membership_entitlement、membership_order，复核归属、渠道、金额、币种与交易标识。不同订单不得复用同一渠道、商户下的交易号。复用 V11/V12 和 [US-26](us26-vip-renewal.md) 的强制事务，一次提交交易、发放、期限和订单；瞬态数据库错误最多尝试三次，每次新事务。时间统一为 UTC 毫秒。
- 提交后才应答：支付宝 200 文本 success，核验失败 200 failure，保存失败 500 failure；微信成功 204 空正文，失败 400 或 500，JSON code 为 FAIL。成功不会被旧关闭或等待结果覆盖，已关闭订单收到迟到的可信成功仍可恢复。
- 本人调用 `POST /api/v1/membership/orders/{orderId}/refresh` 或 `/close` 需有效会话、正常账号和 CSRF，不带查询参数。刷新按购买者和订单在单实例内每 5 秒一次，超限返回 429 RATE_LIMITED 和 Retry-After 秒数。未调用渠道的订单可在锁内关闭；若锁内发现已开始渠道请求，则退出事务后查单。渠道关单报告已支付时必须再次查到成功，否则返回 503 PROVIDER_UNAVAILABLE，保留原状态。
- 默认每 60 秒扫描过期 PENDING 订单，每批最多 50 单，按到期时间和订单号向后扫描，扫描到尾部后从头重试。逐单复用关闭流程；单笔异常不阻断后续处理。test 关闭后台触发，用例直接调用 reconcileExpiredOrders()。

## 配置边界

`app.payments.test-double.enabled` 默认及 prod 为 false，dev/test 为 true。启用时必须有 dev 或 test 且不能含 prod，否则启动失败。替身每次启动生成两对 RSA-2048 密钥和 32 字节 APIv3 密钥，只通过包内 Java 方法签名、加密和设置逐单响应；没有模拟付款 HTTP 入口。未设置的查询或关单始终不可用。

非替身模式按[外部集成](external-integrations.md)分别加载 ALIPAY_APP_ID、ALIPAY_SELLER_ID、ALIPAY_PUBLIC_KEY_PATH，以及 WECHAT_PAY_APP_ID、WECHAT_PAY_MCH_ID、WECHAT_PAY_PLATFORM_PUBLIC_KEY_ID、WECHAT_PAY_PLATFORM_PUBLIC_KEY_PATH、WECHAT_PAY_API_V3_KEY_PATH。公钥为 X.509 SubjectPublicKeyInfo PEM（PUBLIC KEY），APIv3 文件为恰好 32 个原始字节，不带换行。配置缺失或不可用时拒绝对应通知。即使配置齐全也不启用真实支付产品，远端查单和关单仍返回不可用。不要提交凭据、原始通知或解密内容。

## 复核步骤与证据边界

1. 静态检查范围：前端 api:generate、format、format:check、api:check、typecheck 及 git diff --check。生成的类型不一定因 OpenAPI 扩展字段变化而产生差异。这些检查不能证明 Java 编译、事务或并发行为。
2. 以下测试已编写，留给李灏文执行：AlipayNotificationVerifierTest、WechatNotificationVerifierTest、PaymentRefreshRateLimiterTest、PaymentGatewayPolicyTest。核对验签前后的篡改、时间边界、金额类型、限流和混合环境拒绝启动。
3. 按[开发指南](README.md)准备 JDK 21 与独立 MySQL 测试库，使用 test 配置和默认月度、季度套餐。MembershipPaymentIdempotencyIT 核对双渠道重放、权限、同单并发、不同订单累计 120 天、关闭竞态和补偿；MembershipPaymentFailureIT 在更新订单后注入故障，核对四表回滚、重试上限、渠道不可用与板块访问。测试使用临时购买者，finally 清理，不在共享库执行。
4. 本轮未执行 Maven、Vitest、Playwright 或真实支付宝／微信支付联调。后续由负责人分别记录结果，不能将受控替身结果作为真实商户验收证据。
