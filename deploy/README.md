# 部署配置

完整操作见 [Dokploy 部署与维护](../docs/deployment.md)。

本目录采用 Dokploy 的普通 Docker Compose 模式，由 GitHub 仓库构建并部署。Dokploy 自带的 Traefik 管理域名、HTTPS 和证书；域名只绑定 `web:80`。Nginx 提供 Vue 页面并转发 API／WebSocket，后端与 MySQL 不发布宿主机端口。

| 文件 | 用途 |
| --- | --- |
| [compose.yaml](compose.yaml) | MySQL、单实例 Spring Boot、Nginx，含健康检查、重启策略与日志轮转 |
| [.env.example](.env.example) | Dokploy Environment 填写模板，真实值不提交到 Git |
| [nginx.conf](nginx.conf) | 同源静态路由、API、WebSocket 与头像请求转发 |
| [backup.sh](backup.sh) | 按实际 Compose 项目标签选择数据库，导出至持久目录 |
| [tests/backup-test.sh](tests/backup-test.sh) | 不连接真实 Docker 的备份成功／失败回归检查 |

不再使用 Caddy 或额外的 HTTPS Compose 叠加文件。开发环境继续按根目录 README 启动；当前生产配置关闭开发登录和模拟支付，真实支付渠道默认关闭，注册与找回密码可按[邮箱认证配置](../docs/development/email-auth.md)启用，邮箱密码登录不依赖 QQ／微信网页应用。

## 邮箱注册与密码找回

依照[邮箱配置及验收](../docs/development/email-auth.md)在 Dokploy Environment 填写 SMTP_USERNAME、SMTP_PASSWORD、EMAIL_CODE_SECRET，并设 EMAIL_AUTH_ENABLED=true 后重新部署。默认关闭验证码服务；已有邮箱账号仍可用密码登录。不要在 Git 或前端配置授权码。注册只产生普通账号，首次管理员需由维护者受控授权，注册接口不提供角色自选。实际发件验证前，不将容器健康标记当作 SMTP 送达成功。

## 支付宝支付配置（沙箱／正式）

在 Dokploy Environment 中按 [.env.example](.env.example) 选择沙箱或正式 `ALIPAY_GATEWAY`，填写对应的 `ALIPAY_APP_ID`、`ALIPAY_SELLER_ID` 和 `ALIPAY_NOTIFY_URL`。`prod` 下 `APP_PUBLIC_ORIGIN` 必须为 HTTPS 站点地址（无尾斜杠），通知地址必须严格等于 `${APP_PUBLIC_ORIGIN}/api/v1/payments/alipay/notify`。

将应用私钥（PKCS#8）和支付宝公钥（X.509）分别以单行 Base64 填入 `ALIPAY_PRIVATE_KEY` 和 `ALIPAY_PUBLIC_KEY`，无需挂载文件。若已挂载 PEM 文件，`ALIPAY_PRIVATE_KEY_PATH` 和 `ALIPAY_PUBLIC_KEY_PATH` 分别优先，路径无效时不会回退到内联值。切勿将密钥提交到 Git。

配置完成后，按已开通的产品将 `ALIPAY_DESKTOP_ENABLED` 或 `ALIPAY_MOBILE_ENABLED` 设为 `true`，然后重新部署。沙箱验证不能替代正式商户资质审核和产品开通。微信支付默认关闭。
