# 邮箱注册、登录与密码重置

2026-12-31。当前认证方案依据 [CR-2026-12-31](../requirements/changes/CR-2026-12-31-email-auth.md)：邮箱验证码注册替代 QQ／微信 OAuth，继续使用既有 User.id、Cookie 会话、资料和权限服务。SMTP 发件邮箱可为 QQ 邮箱；注册者可以使用其他支持收信的邮箱。

## 使用与接口

所有写请求先 GET /api/v1/auth/csrf，携带 SESSION Cookie 和 X-CSRF-TOKEN。响应和字段以 [OpenAPI 1.1.0](../../contracts/openapi.yaml) 为准。

| 操作 | 路径（/api/v1 前缀） | 输入 | 成功行为 |
| --- | --- | --- | --- |
| 查看能力 | GET /auth/options | 无 | devLoginEnabled、emailVerificationEnabled；密码登录始终可用 |
| 获取验证码 | POST /auth/email/codes | email、purpose=REGISTER 或 RESET_PASSWORD | 202，retryAfterSeconds=60；注册用途的已注册邮箱返回 409 EMAIL_REGISTERED |
| 注册 | POST /auth/email/register | email、code、password、displayName | 201 User，自动登录；仅创建普通账号 |
| 登录 | POST /auth/email/login | email、password | 200 User，轮换会话与 CSRF |
| 重置 | POST /auth/email/password-reset | email、code、password | 204；全部旧会话失效，回登录页使用新密码 |

邮箱去除首尾空白、转小写，最长 254 字符，仅支持 ASCII 邮箱地址。不合并邮箱别名，不根据昵称合并账号。密码保持原文，8—64 个 UTF-16 代码单元且不能全为空白；昵称按项目统一规则 trim 后 2—40 个 Unicode 码点。邮箱和密码哈希不出现在 User/PublicUser 或管理员查询中。个人资料编辑不能改登录邮箱，当前不提供改绑功能。

已有开发账号和业务数据不被迁移改写，也不会自动生成密码。注册成功不会授予 VIP、版主或管理员。重复登录保留本站昵称、头像、校区和授权。受限账号即使重置密码也不会解除限制。

登录页顶部仅提供登录／注册切换。开启邮箱验证时，“忘记密码？”位于登录密码输入框下方，进入可直接访问和刷新的 /forgot-password 页面；该页仅提供邮箱验证、新密码及返回登录入口，不显示开发账号。重置成功后自动回到 /login 并提示使用新密码登录。

## 安全与数据

- V19 新增 email_credential（唯一规范化邮箱、user_id 外键、密码哈希和版本）、email_verification（邮箱＋用途联合主键）、auth_rate_limit。沿用 app_user、SPRING_SESSION。原 OAuth 目标表没有上线，不需要删除或改写旧身份数据。
- 密码使用 Spring Security PBKDF2-HMAC-SHA256（随机盐，310000 次迭代）。验证码使用 SecureRandom 产生六位数字，保存绑定邮箱和用途的 HMAC-SHA256；摘要密钥来自环境变量，与数据库分开保管。不输出密码、授权码、验证码或邮件提供方错误原文到日志。
- 验证码 10 分钟有效、只用一次；输错 5 次后失效。用途不可混用；重发成功使旧码失效。SMTP 失败回滚新验证码，旧验证码仍按原期限有效。验证记录锁和账号事务防止并发重复消费、孤儿账号。
- 每邮箱发码间隔 60 秒、每小时最多 5 次，两个用途共用额度；全站每小时 100 次。登录每邮箱 15 分钟最多 10 次、全站每分钟 300 次；注册与重置的验证提交合计每邮箱 15 分钟 20 次、全站每分钟 300 次。限流存 MySQL，失败也计数，超限 429 + Retry-After。全局限额适用于课程小规模部署，后续扩容应调整并加入可信网关的来源限流。
- 已注册邮箱申请注册码返回 409 EMAIL_REGISTERED，页面明确提示“此邮箱已注册，请登录或找回密码”，不发送邮件；限流仍然生效。未注册邮箱申请重置仍返回统一 202，不发送邮件。登录不存在和密码不匹配统一返回 INVALID_CREDENTIALS。验证错误、过期、用尽、重放统一 INVALID_VERIFICATION_CODE。
- 密码重置事务更新凭据版本并删除该用户 JDBC 会话；HTTP 和私聊连接核对版本，防止并发旧密码登录在重置后保存出有效旧会话。私聊连接在下次鉴权／心跳时关闭，后续收发前也校验。
- 每小时清理超过一天的验证码和限流记录。已使用验证码立即删除。过期判断始终按服务端 UTC；前端倒计时只用于提示。
- prod 保持开发登录关闭，邮箱验证默认关闭。SMTP 短时不可用不影响已有账号密码登录和正常会话；邮件失败返回 503。容器健康检查不依赖外部 SMTP，避免邮件故障触发论坛重启。

## QQ 邮箱配置

QQ 邮箱开启 SMTP 后，使用完整邮箱地址和 SMTP 授权码。授权码不是 QQ 登录密码，也不是用户在本站设置的密码。服务端默认 smtp.qq.com:465，SSL/TLS 并校验证书主机名，连接／读／写超时均为 5 秒。

在 Dokploy 的该 Compose 项目 Environment 中配置以下值；deploy/compose.yaml 已将它们显式传入 backend，修改后重新部署：

| 变量 | 填写 |
| --- | --- |
| EMAIL_AUTH_ENABLED | true |
| SMTP_USERNAME | 你的完整 QQ 邮箱地址，亦为实际发件地址 |
| SMTP_PASSWORD | 私下填写 QQ 邮箱 SMTP 授权码 |
| EMAIL_CODE_SECRET | 私下运行 openssl rand -hex 32 生成的随机值 |
| SMTP_HOST / SMTP_PORT | 默认 smtp.qq.com / 465，无需修改 |

其余 DB、APP_PUBLIC_ORIGIN 配置继续沿用 [部署指南](../../deploy/README.md)。不要将授权码提交到代码、Issue、PR 或前端 VITE_* 变量；不需要向协作者分享个人邮箱密码。轮换 EMAIL_CODE_SECRET 会使在途验证码失效，重新取码即可，不影响密码和现有账号。服务器需要能访问 smtp.qq.com:465。

本地后端也读取这些环境变量；仓库根目录 .env 仅供 Docker Compose 使用，Spring Boot 不会自动加载。macOS zsh 可在启动后端的同一终端交互输入（值不写命令历史）：

	read "SMTP_USERNAME?QQ 邮箱："
	read -s "SMTP_PASSWORD?SMTP 授权码："
	export SMTP_USERNAME SMTP_PASSWORD
	export EMAIL_AUTH_ENABLED=true
	export EMAIL_CODE_SECRET="$(openssl rand -hex 32)"
	cd backend
	./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

未配置 SMTP 时，成员继续用 dev 登录联调业务。代码没有公开固定验证码、免验证注册或生产 Mock 邮件入口。

## 验收

2027-01-02 校订。按[邮箱认证细化用例](../requirements/use-cases-and-scenarios.md#3-邮箱认证细化用例)核对各场景。已注册邮箱取注册码返回 409，原注册请求重放已消费的码则返回 400 `INVALID_VERIFICATION_CODE`。注意两种用途共用同一邮箱的发码限额，间隔不足 60 秒会先收到 429。

自动化邮件发送使用测试替身，不会给真实邮箱发信。EmailAuthIT 覆盖真实 MySQL/Flyway、验证码哈希与用途、过期、五次失败持久化、重发与 SMTP 失败回滚、邮箱唯一性、并发注册、限流、会话与 CSRF 轮换、普通权限、受限账号、密码重置及旧版本会话拒绝。SmtpEmailCodeSenderTest 覆盖邮件内容和错误脱敏；前端 LoginPage.test.ts 覆盖注册、登录、密码确认、重置、倒计时和功能关闭。

初版实际验证（2026-12-31）：

| 范围 | 命令与结果 |
| --- | --- |
| 后端 | backend 下 ./mvnw --batch-mode clean verify；102 项单元、283 项 MySQL 集成测试通过，打包成功 |
| 认证覆盖 | JaCoCo 中七个新增认证核心类合计 149/151 行，98.7%；不包含 DTO，非全仓库覆盖率 |
| 前端 | pnpm test：281 项通过；format:check、api:check、含类型检查的 build 通过；最终认证表单的 6 项单测另复测通过 |
| 浏览器 | 本机 Chrome 执行 email-auth.spec.ts、public-pages.spec.ts 共 5 项通过；bootstrap.spec.ts 连接隔离 MySQL 后端的 2 项通过；已查看桌面与手机截图 |
| 部署 | 使用虚构配置及 --env-file /dev/null 验证 deploy/compose.yaml config --quiet 通过，不读取真实部署凭据 |

后续交互调整复测（2026-12-31）：SmtpEmailCodeSenderTest 3 项、EmailAuthIT 15 项、LoginPage.test.ts 9 项，以及邮箱／公开页面浏览器测试 6 项通过；前端生产构建通过。覆盖已注册邮箱明确返回冲突、不发邮件、找回密码页面直接访问与刷新、返回登录及重置后的跳转。

按[部署验收要求](test-plan.md#deployment-tests)实测收码、注册、退出重登和重置。保留两个独立旧会话，在未登录窗口找回密码，核对旧密码、旧会话及私聊连接失效。已注册邮箱申请注册码应明确提示登录或找回密码。重复取码应倒计时，错误码连续五次后需重发。真实 SMTP 送达、邮箱风控额度及服务器网络必须在部署环境单独验证。

实现与文档由 OpenAI Codex 辅助；真实 SMTP 验收由配置邮箱的维护者执行，测试不接触个人授权码。
