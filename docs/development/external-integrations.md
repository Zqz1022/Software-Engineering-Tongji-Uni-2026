# 邮件与支付接入约定

2026-12-31 变更：当前登录改为[邮箱验证码注册与密码登录](email-auth.md)，QQ／微信 OAuth 不再实施。下文第 3 节与 OAuth 配置仅保留历史设计背景，不能作为当前开发要求；支付相关配置和流程继续适用。参见[认证变更记录](../requirements/changes/CR-2026-12-31-email-auth.md)。

版本 1.0，2026-11-30。QQ/微信登录由张启政负责，支付宝/微信支付由李灏文负责。本文确定服务端协议、配置命名和验证步骤；当前仓库没有这四项集成的真实接入通过记录。应用资格、平台审核结果和凭据由各自负责人核验并在对应 Issue 留证，不能把代码 Mock 通过当作平台已接入。

## 1. 采用的渠道产品

| 功能 | 选定产品／调用方式 | 官方入口 |
| --- | --- | --- |
| QQ 登录 | QQ 互联网站应用，OAuth 授权码模式，服务端换取 token、OpenID 并核验 client_id | [QQ 互联](https://connect.qq.com/)、[开发文档](https://wiki.connect.qq.com/) |
| 微信登录 | 微信开放平台网站应用扫码登录，scope=snsapi_login；不使用公众号 openid 或微信支付凭据替代 | [微信开放平台](https://open.weixin.qq.com/)、[网站应用登录文档](https://developers.weixin.qq.com/doc/oplatform/Website_App/WeChat_Login/Wechat_Login.html) |
| 支付宝 | 桌面电脑网站支付 alipay.trade.page.pay；移动手机网站支付 alipay.trade.wap.pay；统一 trade.query、trade.close 和异步通知 | [开放平台](https://open.alipay.com/)、[官方 Java SDK](https://github.com/alipay/alipay-sdk-java-all) |
| 微信支付 | 桌面 APIv3 Native，移动 APIv3 H5；统一按商户订单查询/关闭、通知验签解密 | [商户平台](https://pay.weixin.qq.com/)、[官方 Java SDK](https://github.com/wechatpay-apiv3/wechatpay-java) |

各产品的审核与权限独立核验，不能假设取得 QQ AppID 就能支付、取得微信登录资格就能 H5 支付。上表为本项目选择的实现方式；平台当前资格要求和字段规则以负责人实际申请时的官方文档为准，本文不声称完成了外部网站实时核验。

## 2. 配置清单

以下是分阶段接入的环境变量约定。密钥填入部署 Secret/受控本地环境，文档只记录变量名。根目录 .env 当前仅供 Compose，不能假设 Spring Boot 自动加载；本地通过 IDE 环境变量或安全的环境注入启动，部署把变量显式传入后端容器。

[US-22](us22-vip-orders.md) 已读取下表四个支付模式开关。仅在 dev/test 中默认启用本地下单演示，可显式设置任一开关为 false。其他环境默认全部关闭，在真实适配器交付前显式启用会拒绝启动。本轮不读取商户密钥、不调用渠道、不模拟支付结果。

| 变量 | 内容与默认策略 |
| --- | --- |
| APP_PUBLIC_ORIGIN | 站点唯一入口，生产 https://固定域名；dev 为实际回环入口；用于 Origin 校验、安全回跳与代理配置 |
| QQ_LOGIN_ENABLED / WECHAT_LOGIN_ENABLED | 默认 false；独立启用，true 时缺少必需配置应启动失败，不能静默改为模拟登录 |
| QQ_APP_ID / QQ_APP_SECRET / QQ_REDIRECT_URI | QQ 网站应用和密钥；回调必须为 APP_PUBLIC_ORIGIN/api/v1/auth/QQ/callback，并与控制台登记一致 |
| WECHAT_LOGIN_APP_ID / WECHAT_LOGIN_APP_SECRET / WECHAT_LOGIN_REDIRECT_URI | 网站应用凭据；回调为 APP_PUBLIC_ORIGIN/api/v1/auth/WECHAT/callback；和支付 AppID 分开配置 |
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

## 3. QQ／微信授权流程

1. 前端读取可用渠道，取得 CSRF 后 POST /auth/{provider}/start，默认 returnTo=/，其他只允许 /chat、/vip、/account。
2. 服务端随机生成 state，保存其 hash、绑定浏览器会话 hash、provider、appId、returnTo 和 5 分钟到期。新发起使同浏览器旧上下文失效；返回授权 URL，前端顶层跳转。QQ scope 固定 get_user_info；微信固定 snsapi_login。
3. GET 回调只能接受登记渠道。先原子校验/消费上下文（含浏览器、渠道、应用、有效期），再处理取消、code 或错误；无效上下文不得换取身份。平台返回的错误描述不原样回显。
4. QQ 使用 https://graph.qq.com/oauth2.0/token 交换 code，再使用 https://graph.qq.com/oauth2.0/me 获取 OpenID 并核对返回的 client_id 与配置一致；获取昵称头像可使用 https://graph.qq.com/user/get_user_info。按官方协议解析表单/JSON/包装响应，不能把错误正文当 token，不执行平台返回的 JavaScript。
5. 微信网站应用通过 https://api.weixin.qq.com/sns/oauth2/access_token 取得受信 openid，再按 sns/userinfo 获取资料；授权码和返回结果必须来自配置应用。openid 按 provider+appId 命名空间保存，不用 unionid 自动合并跨渠道账号。
6. 信任外部身份之前核对 HTTP 结果、平台业务错误和必要字段；请求不能使用客户端传来的 openid/client_id/token 代替服务端换取。网络错误视为未成功，重新发起授权，不对未知已消费 code 无限重试。
7. 按数据设计创建或读取账号；检查限制，保留既有角色/会员；轮换本站会话和 CSRF，303 跳转已保存 returnTo。失败 303 回 /login?error=固定代码。

成功取得身份但资料接口失败时，可以使用默认昵称/头像建号；身份核验失败则绝不建号。仅获取登录必要资料；token 不持久化，不收集 QQ/微信密码。有效本站会话不因第三方短时不可用被全部注销。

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

1. 负责人在相应 US Issue 记录应用/商户类型、已开通产品、回调域名、测试环境类型及脱敏审核结果；不上传 Secret。没有权限的产品保持 disabled。
2. 本地自动化使用 dev/test 的服务端适配器替身；替身必须走同一 state、映射、事务和发放逻辑，测试不能把浏览器提交的 openid/paid=true 直接变成可信结果。prod 禁止 Mock，启动时检查隔离策略。
3. 使用官方可用测试能力时，记录该产品确实支持的测试渠道；不假设 QQ/微信登录或每种支付都有沙箱。真实联调使用平台允许的应用与账号。
4. 配置固定 HTTPS 测试域名、代理和已登记回调；平台允许本地回调时严格按控制台配置，否则使用固定受控 HTTPS 测试入口。不建议依赖会变动的回调域名，不能把 dev 登录端点暴露到公共入口。
5. 验证成功、用户取消、错误 state、重放、超时、平台不可达。支付还验证金额/商户不匹配、重复通知、通知与查单并发、不同订单续费及中断恢复；篡改类用受控替身注入，不攻击平台。
6. 在 Issue/PR 记录环境、脱敏结果、对应测试与演示链接。尚无真实权限时可以合入明确的实现切片，使用 Refs 保留父故事开放；不得关闭要求真实登录/支付的故事，认证范围已由上述 2026-12-31 变更改为邮箱密码登录。

登录开始每匿名会话每分钟最多 10 次；socket-ticket 每账号每分钟最多 60 次；超限采用统一 429。这些为实现时要覆盖的资源限制，不能影响 US-20 的 20 用户、5msg/s 消息负载。时间使用测试 Clock，外部调用采用显式 mock，不在 CI 中调用真实支付。

本文件由 OpenAI Codex 辅助编写，平台实时申请状态与真实联调由负责人留证，配置信息不等同应用已具备资格。

## 头像与本站资料保留

按 [US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md)，QQ／微信只在首次建号时提供默认头像。命中已有 external_identity 后不能刷新 app_user.avatar_url、昵称或校区，也不能更新 user_avatar；用户上传的头像始终保留。真实渠道联调需要补充“上传本站头像后重新授权仍保持”的用例。
