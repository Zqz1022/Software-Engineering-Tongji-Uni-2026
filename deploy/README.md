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

不再使用 Caddy 或额外的 HTTPS Compose 叠加文件。开发环境继续按根目录 README 启动；当前生产配置关闭开发登录、模拟支付和真实支付渠道，真实 QQ／微信登录尚待接入。
