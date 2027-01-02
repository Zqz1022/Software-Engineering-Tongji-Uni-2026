# Dokploy 部署与维护

本文将本仓库部署到一台 Linux 服务器：Dokploy 从 GitHub 拉取代码，使用仓库内的 Dockerfile 构建镜像，通过自带 Traefik 提供 HTTPS。无需单独安装 Caddy、Java、Node 或 pnpm。以下服务器命令使用 Bash。

## 1. 部署结构与当前可用范围

```mermaid
flowchart LR
    B[浏览器] -->|HTTPS / WSS :443| T[Dokploy Traefik]
    T -->|dokploy-network / HTTP :80| W[web · Nginx / Vue]
    W -->|项目 default 网络 / API 与 WebSocket :8080| A[backend · Spring Boot]
    A -->|JDBC :3306| D[db · MySQL]
    D --> V[(mysql-data 持久卷)]
    G[GitHub main] -->|Push / Watch Paths| K[Dokploy 构建与发布]
```

`deploy/compose.yaml` 只定义 `db`、`backend`、`web`，均不发布宿主机端口。Dokploy 为绑定域名的 `web` 添加 Traefik 标签及共享代理网络，同时保留项目 `default` 网络；`backend` 和 `db` 只在项目网络内通信。不要为数据库或后端添加域名，也不要将它们接入 `dokploy-network`。

后端保持一个实例。当前私聊连接注册表位于进程内，不能直接水平扩容。数据库、会话、头像和审计数据保存在 MySQL 命名卷；容器重建保留数据，但改项目名会使用另一个卷。健康检查控制启动顺序，`unhealthy` 本身不会触发 Docker 自动重启，仍需关注 Dokploy 状态与日志。

生产环境始终关闭开发账号登录和模拟支付，模板也关闭全部真实支付渠道。当前可公开访问 `/about`、`/terms`、`/privacy`、`/login` 和 `/forgot-password`；按[邮箱配置](development/email-auth.md)启用 SMTP 验证后可注册，已有邮箱账号可密码登录。首次正式管理员使用邮箱账号执行一次性初始化，见第 10 节。

## 2. 准备服务器、DNS 与 Dokploy

1. 准备单台 Ubuntu 24.04 LTS 服务器、固定公网 IP 和可管理 DNS 的域名。本项目同时构建前后端并运行 MySQL，可从 2 vCPU、4 GB RAM、60 GB SSD 起步；这是课程演示的起点，实际容量看构建和运行监控，内存不足应扩容或使用独立构建服务器。
2. 云安全组开放网站的 TCP 80／443；SSH 22 和初次管理端口 3000 仅允许维护者来源。不要开放 3306、8080 或 8088。Docker 发布端口可能绕过宿主机部分防火墙规则，应同时检查云安全组。
3. 将网站域名的 A 记录指向服务器 IPv4。只有确实提供 IPv6 时才配置 AAAA。管理面板可使用另一个子域名，例如 `deploy.your-domain.com`；网站示例为 `forum.your-domain.com`。两者不要混用。
4. 按 [Dokploy 官方安装说明](https://docs.dokploy.com/docs/core/installation)在服务器安装，确保 80、443、3000 未被旧服务占用。已有业务的服务器先备份并安排切换，勿直接停止未知服务。首次安装可下载并检查脚本后执行：

   ```bash
   curl --fail --location https://dokploy.com/install.sh --output dokploy-install.sh
   less dokploy-install.sh
   sudo sh dokploy-install.sh
   ```

5. 访问 `http://服务器IP:3000` 创建管理账号，给面板配置独立 HTTPS 域名；验证管理域名可用后再限制 3000 入口。安装记录中保留 Dokploy 版本、Docker／Compose 版本和服务器架构。构建需要访问 GitHub、镜像仓库、Maven Central 和 npm。

本配置使用 Compose v2，需支持 up --wait，选择普通 Docker Compose 类型；Stack 不支持本项目的 build。域名、HTTPS 和备案按实际部署地域要求准备；邮箱认证不需要 QQ／微信 OAuth 网站应用审核。

## 3. 连接 GitHub 并创建服务

在 Dokploy 的 **Settings → Git** 添加 GitHub Provider，创建并安装 GitHub App，仅授权本仓库。仓库属于 `Zqz1022`，安装授权可能需要仓库所有者协助；普通协作者权限不一定足够。具体界面以 [GitHub 接入说明](https://docs.dokploy.com/docs/core/github)为准。

创建项目和生产 Environment，在其中新增 **Docker Compose** 服务，配置：

| 配置项 | 值 |
| --- | --- |
| Source | GitHub Provider |
| Repository | `Zqz1022/Software-Engineering-Tongji-Uni-2026` |
| Branch | `main`；本次改动合入后再部署 |
| Compose Path | `./deploy/compose.yaml` |
| 类型 | Docker Compose，单实例 |
| Trigger Type | On Push |
| Autodeploy | 首次配置和验证完成后开启 |

构建上下文在 Compose 中为 `..`，即仓库根目录；不要将构建上下文改成仅 `frontend` 或仅 `backend`，否则前端的契约文件与 Nginx 配置无法复制。不要开启生产 PR 预览共享同一数据卷。

**Watch Paths** 添加以下条目，避免只改课程文档也重建服务：

```text
frontend/**
backend/**
contracts/**
deploy/**
.dockerignore
```

路径相对仓库根目录。`docs/**` 不在监听范围，环境变量或域名修改后须手动 Redeploy。[Watch Paths](https://docs.dokploy.com/docs/core/watch-paths)适用于此处的 GitHub On Push；不要切换成忽略路径过滤的 On Tag。

GitHub App 自动发送事件，无需另加手工 Webhook。Dokploy 收到符合条件的 main Push 就会发布，**不会等待本次 Push 的 GitHub Actions**。应由仓库管理员保护 main，让 PR 在必需检查通过并经评审后合入；当前方案没有新增“等待 CI 再调用部署 Webhook”的流水线。

## 4. 填写环境变量

将 [deploy/.env.example](../deploy/.env.example) 的内容复制到服务 **Environment**，保持 **Create .env file** 开启，分别填写：

| 变量 | 填写方式 |
| --- | --- |
| `DB_PASSWORD` | 应用数据库密码，使用独立随机值 |
| `MYSQL_ROOT_PASSWORD` | MySQL root 密码，与应用密码不同 |
| `APP_PUBLIC_ORIGIN` | 例如 `https://forum.your-domain.com`，无路径、尾斜杠，必须与网站 HTTPS 来源完全一致 |
| `SITE_ICP_RECORD` | 有真实备案号才填写；没有则留空。属于公开构建参数，改变后需重建 web |

可在可信终端分别执行两次 `openssl rand -hex 32` 生成密码，私下保存，不把输出写入 PR、日志或截图。

Dokploy 将这些值写入 Compose 旁的 `.env`；仓库内 `${变量}` 显式引用才会注入相应容器，不依赖 Spring 自动读取 `.env`。数据库 root 密码只传入 `db`，前端构建仅接收公开备案文字。原 `WEB_PORT` 和 `TLS_EMAIL` 已移除，证书和端口改在 Dokploy 管理。

`prod` Profile、开发登录／支付替身关闭、真实支付渠道关闭已在 Compose 中固定。仅修改面板变量不能替代真实渠道接入。已有 MySQL 卷不会因修改环境变量自动改密；后续改密须先备份，按数据库流程修改账号并同步应用配置。

## 5. 配置域名、HTTPS 与发布命令

在服务 **Settings → Networking → Domains** 添加网站域名：

| 配置项 | 值 |
| --- | --- |
| Service | `web` |
| Host | `forum.your-domain.com`，不带协议 |
| Path | `/` |
| Container Port | `80`，不是宿主机 80／8088，也不是后端 8080 |
| HTTPS | 开启 |
| Certificate | Let's Encrypt，由 Dokploy 管理 |

保存后检查 HTTP 是否跳转 HTTPS；若当前版本有独立重定向选项，将其开启。`APP_PUBLIC_ORIGIN` 与该域名保持一致，不为 `/api` 单独配置另一域名。公网 DNS 和 80／443 必须可达，证书申请失败先核对这三项。

打开 **Preview Compose**，确认仅 `web` 获得 Traefik 路由标签及 `dokploy-network`，同时仍能通过项目网络访问 backend；其余两个服务没有宿主端口或共享代理网络。标签与网络由 [Dokploy Domains](https://docs.dokploy.com/docs/core/docker-compose/domains)生成，不需要写入仓库。预览可能含展开后的密码，勿截图公开。

在 **Settings → Deploy → Command** 复制面板默认命令，**保留实际项目名、Compose 路径及已有配置参数**，追加 `--force-recreate --wait --wait-timeout 240`。形如：

```text
compose -p 实际项目名 -f ./deploy/compose.yaml up -d --build --remove-orphans --force-recreate --wait --wait-timeout 240
```

不要原样粘贴“实际项目名”，也不要把面板生成的 Compose 文件路径替换成未经注入域名的文件。自定义 Command 完全替代默认命令，Dokploy 自动在前面加 `docker`，无需再写一次。规则见 [Compose 发布命令](https://docs.dokploy.com/docs/core/docker-compose)。

这里每次重建容器，确保后端地址变化后 Nginx 重新解析，避免旧上游地址导致 502；MySQL 也会重建容器，但保留命名卷。发布有短暂停机及 WebSocket 重连，不承诺零停机。不要改 Compose 项目名，也不要加入删除数据卷的参数。服务器构建资源不足时先调整资源，再考虑独立构建，不通过减少健康检查掩盖启动问题。

## 6. 首次部署与验收

点击 **Deploy**，按顺序确认 MySQL healthy → backend 完成 Flyway 并 healthy → web healthy。首次空库由 Flyway 自动建表，不手动逐个执行 SQL。Dockerfile 打包跳过业务测试，因此发布的提交必须另有 CI 通过记录。

从服务器以外的网络执行，替换真实域名：

```bash
curl -I http://forum.your-domain.com/login
curl --fail https://forum.your-domain.com/healthz
curl --fail https://forum.your-domain.com/api/v1/auth/options
curl -i https://forum.your-domain.com/api/v1/auth/me
```

预期分别为：HTTP 跳转同域 HTTPS；证书受信且 `healthz` 返回 `ok`；登录选项 `devLoginEnabled=false` 且 `emailVerificationEnabled` 和服务器配置一致。未登录身份查询返回 401。浏览器打开 `/about`、`/terms`、`/privacy`、`/login` 和 `/forgot-password` 并刷新深层路由，不能出现开发账号选择器。

`/healthz` 只说明 Nginx 可用，不代表后端、数据库或公网证书都正常；同时查看三个容器健康状态、后端迁移日志和 API 响应。记录实际 Git SHA、镜像 ID／digest、域名、脱敏网络配置和检查结果。固定版本镜像标签仍可能被重新发布，应保留实际 digest。

按[部署验收用例](development/test-plan.md#deployment-tests)验证邮箱账号。启用验证码服务时，实际收取注册码，注册后退出并用密码重登。用两个独立浏览器保持同一账号的会话，再从未登录窗口打开 `/forgot-password` 完成重置。核对返回登录页、旧密码和全部旧会话失效、新密码进入原账号。若未启用验证码服务，可用已有邮箱账号验证密码登录，注册和找回单列阻塞原因。

另用两个不同的正常账号核验登录及退出、Secure／HttpOnly／SameSite=Lax 会话 Cookie、CSRF、头像上传、WSS 握手／消息／重连和重启后数据保留。Nginx 已透传 Host、HTTPS 来源、原始 Origin 和 WebSocket Upgrade；不要用重写 Origin 绕过校验。

## 7. 自动更新与排障

首次验收后开启 Autodeploy。后续流程为：PR 评审及 CI 通过 → 合入 main → 匹配 Watch Paths → Dokploy 拉取、构建、重建 → 检查健康与公网响应。文档修改不触发发布；修改环境变量、域名或构建参数后，保存并手动 Redeploy。

每次更新前做第 8 节备份并记录旧 SHA／镜像；涉及迁移时安排维护窗口，避免备份与 DDL 同时进行。需要人工确认的升级可暂关 Autodeploy，检查完再手动部署，之后恢复。

| 现象 | 检查顺序 |
| --- | --- |
| 拉不到仓库 | GitHub App 是否安装到仓库所有者账号、选中该仓库，Provider 连接及服务器网络是否正常 |
| 没有自动部署 | Branch 是否 main、Autodeploy 是否开启、是否 On Push、文件是否匹配 Watch Paths；提交包含 `[skip ci]` 等跳过标记也可能跳过部署 |
| 构建失败或进程被杀 | 构建日志、内存与磁盘、镜像／Maven／npm 可达性；不要把打包失败当作容器启动问题 |
| Traefik 404／证书失败 | DNS／AAAA、80／443、域名是否绑定 web:80、HTTPS 与路由标签；保存后是否 Redeploy |
| 502／API 不通 | backend 与 db 健康及日志、web 是否保留 default 网络、发布是否重建 web；不要暴露后端端口规避代理问题 |
| WebSocket 被拒绝 | 实际浏览器 Origin 是否与 APP_PUBLIC_ORIGIN 完全一致、会话与票据、HTTPS 和 Upgrade 转发 |
| 数据库连接失败 | 密码与已有卷实际账号是否一致、迁移错误、磁盘空间；不要删除卷解决连接问题 |

Nginx 访问日志已排除查询串及 Referer，防止泄露私聊票据。排障时分享脱敏日志；若另开 Traefik 访问日志，也应避免记录带票据的查询参数。健康检查失败应及时处理；重启策略不能替代告警。

## 8. 数据库备份与定时执行

备份在运行数据库的 Docker 主机上执行。脚本按 `com.docker.compose.project` 与 `com.docker.compose.service=db` 标签查找**唯一运行中**的数据库容器；项目名缺失、找不到或找到多个数据库都失败退出。凭据在容器内部读取，不依赖 Dokploy checkout 或 `.env` 路径。

从面板实际部署命令的 `-p` 参数记录项目名，也可在容器详情 Labels 查看，勿根据展示名称猜测。以 root 维护示例，先把当前仓库脚本复制到持久维护目录：

```bash
# 在服务器上包含本次改动的仓库根目录执行。
sudo install -d -m 700 /srv/campus-forum-maintenance /var/backups/campus-forum
sudo install -m 700 deploy/backup.sh /srv/campus-forum-maintenance/backup.sh
sudo env COMPOSE_PROJECT_NAME=替换为实际项目名 \
  DEPLOY_BACKUP_DIR=/var/backups/campus-forum \
  bash /srv/campus-forum-maintenance/backup.sh
```

首次执行后用 `gzip -t /var/backups/campus-forum/实际文件名.sql.gz` 校验。文件名包含项目名、UTC 时间及随机后缀；新目录／文件默认仅当前用户可访问。导出采用单事务及二进制十六进制格式，成功且 gzip 校验通过才发布 `.sql.gz`，失败不留下成功文件或 `.partial`。压缩校验不等于可恢复，仍须做恢复演练。

通过 `sudo crontab -e` 安排每天备份，例如：

```cron
15 3 * * * COMPOSE_PROJECT_NAME=替换为实际项目名 DEPLOY_BACKUP_DIR=/var/backups/campus-forum /bin/bash /srv/campus-forum-maintenance/backup.sh >> /var/log/campus-forum-backup.log 2>&1
```

先手工确认项目名和成功结果，再保存定时任务。cron 按服务器时区运行；保持系统任务 PATH 含 Docker 与 gzip。日志只需成功文件位置或错误，不记录凭据；为日志设置访问权限与轮转，并检查定时任务确实执行。脚本更新后同步维护目录副本。

备份存储在 checkout 之外，避免重新拉取代码丢失。安排多代保留及异机／受控存储复制，定期检查恢复；脚本不会自动删除旧备份，需监控磁盘并自行设置保留策略。同机备份不能抵御整机丢失。Dokploy 环境变量、GitHub App 配置及 Traefik 证书属于平台配置，另按 Dokploy 的备份机制保管，SQL 导出不包含它们。

## 9. 回退、恢复与旧部署迁移

### 9.1 应用回退

暂关 Autodeploy，保留故障日志、当前 SHA 和数据库备份，选择已验证的兼容版本重新部署。可以通过常规 PR revert 恢复代码；直接恢复历史 Deployment 时核对平台是否保留对应代码与镜像。**Git 回退不会撤销数据库迁移**，旧代码不一定兼容新库，不能只点一次 Redeploy 就认定恢复完成。

### 9.2 在独立空库演练恢复

以下模板在服务器 Bash 执行，使用独立 Compose 项目和新数据卷。替换恢复项目名及备份路径；不要使用生产项目名。恢复环境不配置公网域名，也不开启 Autodeploy。

```bash
set -euo pipefail
export COMPOSE_PROJECT_NAME=campus-restore-drill
# 凭据文件放在 checkout 外，私下填好第 4 节的值并 chmod 600。
export RESTORE_ENV_FILE=/srv/campus-forum-maintenance/restore.env
export RESTORE_SQL=/var/backups/campus-forum/替换为选定备份.sql.gz
gzip -t "$RESTORE_SQL"
docker compose --env-file "$RESTORE_ENV_FILE" -p "$COMPOSE_PROJECT_NAME" \
  -f deploy/compose.yaml up -d --wait --wait-timeout 240 db
mapfile -t restore_ids < <(docker compose --env-file "$RESTORE_ENV_FILE" \
  -p "$COMPOSE_PROJECT_NAME" -f deploy/compose.yaml ps -q db)
[[ ${#restore_ids[@]} -eq 1 && -n "${restore_ids[0]}" ]]
gzip -dc "$RESTORE_SQL" | docker exec -i "${restore_ids[0]}" sh -c \
  'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --user="$MYSQL_USER" "$MYSQL_DATABASE"'
docker exec "${restore_ids[0]}" sh -c \
  'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --user="$MYSQL_USER" "$MYSQL_DATABASE" -e "SELECT COUNT(*) FROM flyway_schema_history; SHOW TABLES;"'
```

首次演练前确认 `campus-restore-drill` 没有旧容器／数据卷，防止把导出导入已有库。随后按业务表核对记录数、头像或其他二进制样本和 Flyway 历史；以兼容应用版本在隔离网络启动，核对健康和业务数据。演练完成停止该独立环境，保留记录与恢复结果。

生产恢复应先关闭 Autodeploy、停止写入、备份故障现场，确认目标是**独立空库及其数据卷**，恢复并验证后在维护窗口切换，再重建 web／backend 并执行第 6 节检查。导入已有库不会清除备份外的新表，不提供直接覆盖生产库的一键命令。不要执行 `down -v` 清理生产，也不要用 Flyway repair 掩盖迁移冲突。

### 9.3 从原独立 Compose／Caddy 切换

没有实际部署过可跳过此节。已经运行旧配置的，先记录旧项目名、数据库卷、版本、环境值并用备份脚本指定**旧项目名**导出，保持旧环境可恢复。现有配置的旧默认项目名是 `see2026-deploy`，以容器标签核实，不凭默认值操作。

若同一台服务器原 Caddy 占用 80／443，先安排维护窗口并停止原 HTTPS 入口，再安装或启用 Dokploy Traefik；不要停止或删除数据库来腾端口。旧配置从 Git 历史取回至独立目录保存，勿与当前配置混用。

新 Dokploy 项目默认使用新数据卷，不会自动继承旧数据。按独立空库恢复流程，在新项目**仅启动 db、尚未启动 backend 迁移前**导入备份，再由 Dokploy 用已核对兼容版本完整部署。只启动 db 的人工命令必须使用面板真实 `-p`、环境文件和 Compose 路径；新项目保持 Autodeploy 关闭直到迁移和验收完成。核对健康、数据及公网入口后再开放访问、开启自动部署；旧数据卷和备份保留到确认可回退。不要同时让两套后端写同一数据库，也不要直接重命名或删除旧卷。

## 10. 登录、支付与正式使用

公开页面用于介绍项目。确定实际主体、联系渠道、域名及数据存储地域后，核对[公开页面维护说明](development/public-site.md)、协议与隐私披露；现行邮箱认证不需要 QQ／微信网页应用审核。

正式账号按[邮箱认证说明](development/email-auth.md)注册，部署时配置 EMAIL_AUTH_ENABLED、SMTP_USERNAME、SMTP_PASSWORD、EMAIL_CODE_SECRET，并留存真实投递和账号流程验收。首次管理员按 [US-17 初始化步骤](development/us17-administration.md#首次正式管理员)设置：目标必须为已完成邮箱验证注册且 ACTIVE 的账号，数据库中不能已有正常管理员；命令检查 email_credential，授权和初始化审计同事务完成，不再依赖第三方身份表，也不预置开发管理员。

真实支付保持关闭，待各产品取得相应资格、配置受控凭据并完成通知验签、查单、权益发放及失败补偿验证后逐项启用。微信 H5 的真实客户端 IP 与可信代理链仍需商户联调，不能仅因采用 Traefik 就认定已完成。外部接入约束见[外部集成说明](development/external-integrations.md)。

## 11. 配置检查与验证边界

本地或 CI 可执行以下检查，使用临时校验值，不连接生产数据库，也不打印完整展开配置：

```bash
DB_PASSWORD=config-check-only MYSQL_ROOT_PASSWORD=config-check-root-only \
APP_PUBLIC_ORIGIN=https://forum.example.com \
docker compose --env-file /dev/null -p config-check -f deploy/compose.yaml config --quiet
bash -n deploy/backup.sh
bash deploy/tests/backup-test.sh
```

备份回归测试使用替身 Docker，覆盖成功导出、项目／目录参数错误、缺失或多个数据库、Docker 查询失败和导出中断，不能代替真实 MySQL 备份恢复。仓库配置校验也不能证明 Dokploy 已安装、GitHub App 已授权、Traefik 已正确注入域名、DNS／公共证书可用或公网 WSS 已通过；这些须在取得服务器后按本文验收并记录。
