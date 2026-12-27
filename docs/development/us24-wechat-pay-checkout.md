# US-24 使用微信支付完成 VIP 充值

Refs #35 · FR-22 · UC-22。实现范围为支付入口、可信查单与关单；真实商户验收尚未完成。

## 下单与核对

已有会话和 CSRF 的购买者向 `POST /api/v1/membership/orders/{id}/checkout` 只提交 `clientType`。服务端锁定用户、权益、订单，检查归属、待支付状态、截止时间和设备开关。禁用模式返回 `503 FEATURE_UNAVAILABLE`，不标记请求。可支付时先提交 `provider_request_started`，再在事务外请求渠道。失败返回 `503 PROVIDER_UNAVAILABLE`，重试沿用原订单号；已支付、已关闭或过期返回 `409 ORDER_NOT_PAYABLE`。

- DESKTOP：Native 返回 QR_CODE。浏览器本地将原始链接编码为 M 级二维码（字节模式，版本 1–10，最多 213 个 UTF-8 字节），以带四模块留白的 SVG 展示。更长链接仅展示文本与手机支付提示。关闭二维码不关单。
- MOBILE：H5 返回 REDIRECT。服务端为微信 HTTPS 链接追加编码后的本站订单详情回跳地址。当前按需求使用固定 payer_client_ip 127.0.0.1，真实上线前需核验渠道对真实客户端 IP、可信代理、域名及支付场景的要求。
- 桌面核对按钮进入详情或原地刷新；微信待支付订单带 from=wechat 返回时自动刷新一次。普通访问只读已保存结果；paid、status、total_amount 不作为支付凭证。刷新限流或渠道不可用时保留当前状态。

## 商户配置与信任边界

按[外部集成约定](external-integrations.md)通过受控环境注入。支付宝和微信可分别配置，关闭入口不应移除仍有未决订单的渠道凭据。

| 配置 | 要求 |
| --- | --- |
| WECHAT_PAY_NATIVE_ENABLED / WECHAT_PAY_H5_ENABLED | 非演示环境默认关闭；任一开启都要求完整配置，否则拒绝启动 |
| APP_PUBLIC_ORIGIN / WECHAT_PAY_NOTIFY_URL | 生产固定 HTTPS 源；通知地址严格为该源加 /api/v1/payments/wechat/notify，不读取请求 Host |
| WECHAT_PAY_APP_ID / WECHAT_PAY_MCH_ID | 支付应用及商户号，非微信登录凭据 |
| WECHAT_PAY_MERCHANT_SERIAL / WECHAT_PAY_PRIVATE_KEY_PATH | 商户证书序列号及 RSA PKCS#8 PRIVATE KEY PEM |
| WECHAT_PAY_PLATFORM_PUBLIC_KEY_ID / WECHAT_PAY_PLATFORM_PUBLIC_KEY_PATH | 微信平台公钥 ID 及 RSA X.509 PUBLIC KEY PEM |
| WECHAT_PAY_API_V3_KEY_PATH | 恰好 32 原始字节，不带尾部换行 |
| OUTBOUND_CONNECT_TIMEOUT_MS / OUTBOUND_READ_TIMEOUT_MS | 正整数，默认 3000 / 5000；异步等待设硬超时 |

仅向 https://api.mch.weixin.qq.com 发送请求。WECHATPAY2-SHA256-RSA2048 对方法、含查询的路径、秒时间戳、随机串和 UTF-8 正文逐行签名，末尾保留换行。响应按 Wechatpay-Timestamp（±300 秒）、Wechatpay-Nonce、Wechatpay-Serial、Wechatpay-Signature 核验原始字节后解析。仅关单空 204 可省略全部签名头；已支付错误需重新查单。通知另经 AES-256-GCM 解密。应用、商户、渠道、订单、整数分和 CNY 均匹配后，只有 SUCCESS 进入[统一幂等发放](us28-payment-idempotency.md)。超时先查再关，不确定时不新增权益。不得记录密钥、完整链接或敏感报文。

## 验证边界

- 静态与契约检查：api:generate、format、format:check、api:check、typecheck、git diff --check。它们不能证明支付成功或二维码可扫。
- 本次未执行：JUnit 签名与模式测试、共享 MembershipPaymentSupport 上下文的 MySQL IT、Vitest、Playwright。浏览器用例设计为截图并核对待支付和未发放，不修改 1001 的会员期限。
- dev/test 替身仅返回演示链接；签名、加密样本和查单结果由服务端测试注入，没有浏览器置成功入口。prod 禁用替身，包括混合 profile。
- 商户验收另行进行：确认两种产品权限、回调可达与时钟同步，用授权设备验证扫码、H5 回跳、通知重放、延迟查单、未支付关闭及权益仅延长一次。在 Issue 记录脱敏证据后再评估关闭。
