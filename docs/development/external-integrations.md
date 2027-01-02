# 邮件与支付接入约定

版本 1.1，2026-12-31。依据[邮箱认证变更](../requirements/changes/CR-2026-12-31-email-auth.md)，当前接入为 SMTP 邮件、支付宝和微信支付；QQ／微信 OAuth 已取消，旧协议可在 Git 历史中查看。

邮箱认证由张启政负责，支付由李灏文负责。平台权限、配置和真实投递／商户联调各自由负责人在对应 Issue 留证。测试替身与真实外部服务分别记录。

## 1. 采用的渠道产品

| 功能 | 选定产品／调用方式 | 官方入口 |
| --- | --- | --- |
| 验证邮件 | QQ 邮箱 SMTP，smtp.qq.com:465，TLS，授权码发件；收件者不限 QQ 邮箱 | [QQ 邮箱](https://mail.qq.com/)、[配置与验收](email-auth.md) |
| 支付宝 | 桌面电脑网站支付 alipay.trade.page.pay；移动手机网站支付 alipay.trade.wap.pay；统一 trade.query、trade.close 和异步通知 | [开放平台](https://open.alipay.com/)、[官方 Java SDK](https://github.com/alipay/alipay-sdk-java-all) |
| 微信支付 | 桌面 APIv3 Native，移动 APIv3 H5；统一按商户订单查询/关闭、通知验签解密 | [商户平台](https://pay.weixin.qq.com/)、[官方 Java SDK](https://github.com/wechatpay-apiv3/wechatpay-java) |

邮件使用邮箱 SMTP 权限，支付产品独立核验商户资质；不存在登录 AppID 或 OAuth 回调配置要求。

## 2. 配置清单

以下是分阶段接入的环境变量约定。密钥填入部署 Secret/受控本地环境，文档只记录变量名。根目录 .env 当前仅供 Compose，不能假设 Spring Boot 自动加载；本地通过 IDE 环境变量或安全的环境注入启动，部署把变量显式传入后端容器。

支付开关、密钥及真实适配器以 [US-23](us23-alipay-checkout.md)、[US-24](us24-wechat-pay-checkout.md) 和部署配置为准。仅 dev/test 提供本地订单演示，不模拟成功付款。

| 变量 | 内容与默认策略 |
| --- | --- |
| APP_PUBLIC_ORIGIN | 站点唯一入口，生产 https://固定域名；dev 为实际回环入口；用于 Origin 校验、安全回跳与代理配置 |
| EMAIL_AUTH_ENABLED | 默认 false；true 时需有效发件配置与摘要密钥；控制发码、注册和重置，已有密码登录仍可用 |
| SMTP_HOST / SMTP_PORT / SMTP_USERNAME / SMTP_PASSWORD | 默认 smtp.qq.com:465；完整发件邮箱及 SMTP 授权码，通过后端环境注入 |
| EMAIL_CODE_SECRET | 服务端随机摘要密钥；openssl rand -hex 32 生成，部署期间保持稳定 |
| ALIPAY_DESKTOP_ENABLED / ALIPAY_MOBILE_ENABLED | 两种产品独立，默认 false；只有已核验对应权限才启用 |
| ALIPAY_GATEWAY | 由部署环境固定的官方网关；正式环境为 https://openapi.alipay.com/gateway.do；官方测试环境使用该测试应用控制台给出的网关 |
| ALIPAY_APP_ID / ALIPAY_SELLER_ID | 验证通知/查询的应用和收款方 |
| ALIPAY_PRIVATE_KEY_PATH / ALIPAY_PUBLIC_KEY_PATH | 本项目选 RSA2 公钥模式，私钥和支付宝公钥挂载文件路径；若应用使用证书模式，须同步修改适配器配置和验证文档，不能混用 |
| ALIPAY_NOTIFY_URL | APP_PUBLIC_ORIGIN/api/v1/payments/alipay/notify，平台服务器可访问 |
| WECHAT_PAY_NATIVE_ENABLED / WECHAT_PAY_H5_ENABLED | 两种产品独立，默认 false；H5 的域名/场景按商户配置核验 |
| WECHAT_PAY_APP_ID / WECHAT_PAY_MCH_ID | 支付绑定应用和商户号；不复用网站扫码登录 Secret |
| WECHAT_PAY_API_V3_KEY_PATH / WECHAT_PAY_PRIVATE_KEY_PATH / WECHAT_PAY_MERCHANT_SERIAL | APIv3 解密密钥路径、商户私钥路径及商户证书序列号 |
| WECHAT_PAY_PLATFORM_PUBLIC_KEY_PATH / WECHAT_PAY_PLATFORM_PUBLIC_KEY_ID | 本设计选平台公钥模式，公钥 ID 与响应 Wechatpay-Serial 对应；若商户使用平台证书模式，需在适配器中明确证书更新和验证策略并同步配置，禁止跳过验签 |
| WECHAT_PAY_NOTIFY_URL | APP_PUBLIC_ORIGIN/api/v1/payments/wechat/notify |
| OUTBOUND_CONNECT_TIMEOUT_MS / OUTBOUND_READ_TIMEOUT_MS | 默认 3000 / 5000；限制外部调用时间，不无限等待；平台查询重试走下述恢复流程 |

回调 URI 由可信配置固定，不能用未经验证的 Host/X-Forwarded-Host 拼接。反向代理只信任部署中已知代理地址，代理保留原始 HTTPS 信息；不要开放任意 Forwarded 来源。前端 Cookie 同源，Secure 不为生产 HTTP 调试关闭。

## 3. 邮箱认证流程

1. 所有写操作先取得 CSRF；规范化邮箱后执行持久化限流。
2. 发码指定 REGISTER 或 RESET_PASSWORD。已注册邮箱申请注册码明确返回 409；不存在邮箱申请重置统一返回 202、不发邮件。
3. 发码事务保存 HMAC 摘要和期限、调用 SMTP；失败回滚原码。注册／重置锁定验证码校验用途、期限及错误次数，成功只消费一次。
4. 注册原子创建普通账号和唯一邮箱凭据，自动登录；密码登录校验加盐哈希后建立本站会话。重置更新凭据版本并撤销全部旧会话，回登录页。
5. SMTP 故障不影响已有账号密码登录或正常会话；禁用验证服务不提供免验证码注册入口。

完整字段、配额、错误与配置见[邮箱认证说明](email-auth.md)和 [OpenAPI](../../contracts/openapi.yaml)。

## 4. 支付与恢复

创建订单只接受套餐 ID、渠道和客户端幂等键。checkout 根据 clientType 选择本表产品，返回 REDIRECT URL 或 QR_CODE 内容 URL；前端展示 QR 或顶层跳转，不能渲染平台返回的任意 HTML。支付页面返回本站订单详情仅触发 refresh，不信任 URL 中的“成功”或金额。

| 适配器 | 调用与核验 |
| --- | --- |
| AlipayGateway | createCheckout(snapshot,clientType)、query(orderId)、close(orderId)、verifyNotification(form)；RSA2 验签，核对 app_id、seller_id、out_trade_no、渠道和精确 total_amount。使用人民币产品按订单快照固定 CNY；TRADE_SUCCESS/TRADE_FINISHED 才为成功，WAIT_BUYER_PAY 保持等待，TRADE_CLOSED 为关闭。 |
| WechatPayGateway | createCheckout(snapshot,clientType)、query(orderId)、close(orderId)、verifyNotification(rawBody,headers)；按原始请求字节验签，再 AES-GCM 解密 resource，核对 appid、mchid、out_trade_no、amount.total/currency、trade_state。SUCCESS 才发放，NOTPAY/USERPAYING 保持等待，CLOSED/REVOKED/PAYERROR 核对为未支付终止；未知状态不发放并记录诊断。 |

微信通知的时间戳按服务器当前时刻允许 ±5min，Nonce/签名由 SDK 验证；不能先 JSON 重序列化再验签。通知 event ID 的重复不是可以跳过验签的理由；平台通知不要求浏览器 Cookie/CSRF，仅对两条精确路径豁免，其他支付写接口仍需要本站鉴权和 CSRF。

所有渠道由服务器固定可信网关，请求参数不可改成任意 URL。适配器返回 VerifiedPayment 才能进入发放事务，商户、应用、订单、价格或币种任何不一致都拒绝。支付宝所有签名字段完整参与官方验签；微信公钥 ID/证书序列号必须匹配可用可信密钥。

通知在本地事务提交后确认：支付宝 200 text/plain success；处理失败 failure 或 500；微信 204，无正文；失败 400/500 与 code=FAIL。可信重复成功仍确认成功。用户关闭和超时关闭先查单，支付成功优先；本地未确认时显示待核对。日志不能把“收到通知”记成“已发放”。

checkout 超时仍沿用原商户订单号；查询确认后继续，不重建付费订单。refresh 每订单每购买者 5 秒一次，超限 429+Retry-After。定时补偿每 60 秒查询/关闭过期未决订单，第三方失败只记录失败与下次尝试，不影响已有会话浏览帖子。

## 5. 本地与真实集成验证步骤

1. 本地自动化使用测试邮件发送器及支付适配器替身，覆盖相同的验证码、密码、事务、幂等和权限逻辑；不得开放生产测试账号或万能验证码。
2. 部署负责人按[部署指南](../deployment.md)配置 SMTP，再以真实收件邮箱执行注册、退出重登、找回密码及旧会话撤销；记录部署提交、时间和脱敏结果。
3. 支付使用平台许可的商户及测试能力，分别核验成功、取消、超时、金额／商户不匹配、重复通知、查单并发和故障恢复；替身结果不冒充实际付款。
4. 认证追溯及关闭条件见[邮箱故事追溯](email-auth-traceability.md)。缺少实际投递证据时保留 #12、#13 开放；支付故事按各自标准判定。

本文件由 OpenAI Codex 辅助同步。SMTP 授权码、摘要密钥和商户密钥不出现在文档、Issue 或日志中。

## 头像与本站资料保留

按 [US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md)，邮箱注册只设置初始昵称，默认头像不来自外部账号。重登和重置不覆盖 app_user 的头像、昵称、校区或 user_avatar，也不修改 VIP／管理授权。
