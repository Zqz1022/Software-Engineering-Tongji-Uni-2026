# 首次部署与运行维护

本目录用于单台 Linux 服务器部署。先准备可供 QQ／微信审核的 HTTPS 站点，再接入真实登录。当前 prod 没有真实登录入口；部署成功不代表已能登录或已符合平台全部审核要求。

## 1. 服务器和域名选择

| 项目 | 建议 |
| --- | --- |
| 服务器 | 2 vCPU、4 GB RAM、60 GB SSD，Ubuntu 24.04 LTS，固定公网 IP；供四人联调和课程演示，公开运营前按实测调整 |
| 地域 | 面向校内用户优先中国大陆，安排 ICP 备案；香港／境外主机仍须确认登录平台的主体、域名与备案材料要求 |
| 域名 | 自有域名，使用 forum 子域名，能管理 DNS，并与申请主体及资料对应；示例 .edu.cn 不是可直接申请的域名 |
| HTTPS | Caddy 自动申请／续期证书，无需另购证书 |
| 数据库 | 同机 MySQL 8.4.8，仅容器内部访问，安排异机备份 |

购买前在 [QQ 互联](https://connect.qq.com/)及[微信开放平台](https://open.weixin.qq.com/)确认实际主体、类目及申请材料。网站上线只是申请条件之一；不将个人课程项目描述为学校官方服务。价格与资格以当次控制台要求为准。

## 2. 部署结构

```text
浏览器 ── HTTPS :443 ── Caddy ── Nginx（Vue 静态文件）
                                 └─ /api/、WebSocket ── Spring Boot ── MySQL
```

基础 compose.yaml 提供数据库、后端、Web；Web 仅绑定 127.0.0.1:8088，后端和数据库不发布宿主机端口。叠加 compose.https.yaml 后，Caddy 对外开放 80/443 并管理证书。已有可信 HTTPS 入口可只用基础配置；入口须覆盖客户端转发头、保留 Host/Origin 及 WebSocket Upgrade。

APP_PUBLIC_ORIGIN 是唯一站点来源，为实际 https://域名，无路径或尾斜杠，供 Caddy 和 WebSocket 校验共用。prod Cookie 固定 Secure、HttpOnly、SameSite=Lax。Java 堆上限 768 MiB，不等于进程总内存。采用单后端实例；当前连接注册表不能直接水平扩容。

各服务设置重启策略及日志轮转，健康检查控制初次启动顺序；unhealthy 本身不会触发 Docker 自动重启，仍需监控。生产仅加载版本迁移，不加载开发账号／帖子；数据库、头像、会话及审计保存在 MySQL 数据卷。开发登录、模拟支付及真实支付渠道在本配置中关闭。

## 3. 服务器准备

1. 安装 [Docker Engine 和 Compose 插件](https://docs.docker.com/engine/install/ubuntu/)，使用支持 up --wait 的 Compose v2，启用 Docker 开机启动。无需安装 Java、Node 或 pnpm。依赖使用公共 Maven Central、npm 和官方镜像。
2. 配置 SSH 密钥；云安全组的 22 端口仅允许维护者来源，80/443 对外开放，不开放 3306、8080、8088。Docker 发布端口可能绕过宿主机部分防火墙规则，同时使用云安全组与 Compose 绑定控制。
3. 域名 A 记录指向公网 IPv4。只有实际提供 IPv6 时才添加 AAAA；错误的 AAAA 会影响访问和证书签发。按主机地域完成所需备案。
4. 克隆仓库并检出经过评审、CI 通过的具体提交，记录 SHA。服务器只需仓库读取权限。

初次可在服务器构建。Mac 生成的 arm64 镜像不能直接用于 x86_64 云服务器；后续 CI 镜像发布须明确目标平台。当前 CI 验证代码并产出 JAR，尚未自动发布到服务器。

## 4. 配置与启动

在仓库根目录执行：

```sh
cp deploy/.env.example deploy/.env
chmod 600 deploy/.env
openssl rand -hex 32
openssl rand -hex 32
```

两个不同随机值分别填入 DB_PASSWORD、MYSQL_ROOT_PASSWORD。填写 APP_PUBLIC_ORIGIN=https://forum.你的域名 和证书联系邮箱 TLS_EMAIL，保留 WEB_PORT=8088。填写后的文件不进 Git 或镜像；Compose 显式注入环境变量，不依赖 Spring 自动读取 .env。

```sh
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml config --quiet
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml build --pull
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml up -d --wait --wait-timeout 240
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml ps
```

config --quiet 不打印密码。不要分享完整展开配置。首次启动由 Flyway 建表并迁移，不手动逐个执行 SQL。镜像打包跳过测试，发布前必须有该提交 CI 通过记录。Caddy 申请证书需要 DNS、80/443 可达；up --wait 不验证公网证书签发。

## 5. 验证和排障

从另一网络执行，替换实际域名：

```sh
curl -I http://forum.your-domain.com/login
curl --fail https://forum.your-domain.com/healthz
curl --fail https://forum.your-domain.com/api/v1/auth/options
curl -i https://forum.your-domain.com/api/v1/auth/me
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml logs --tail=100 backend edge
```

预期 HTTP 跳转 HTTPS、证书受信、healthz 返回 ok、options 中 devLoginEnabled=false、未登录访问 me 为 401。页面不能出现开发账号选择器。当前真实登录未接入，不能进入论坛。healthz 只检查 Nginx；后端容器通过 /actuator/health 检查。真实登录接入后补测会话、CSRF、WebSocket、头像及重启数据保留。

后端连库失败先看 ps 和 db 日志。已有卷不会因修改 .env 自动改数据库密码，须按数据库改密流程同步，不得删卷解决生产连接问题。证书失败检查 DNS、端口和 edge 日志。常规访问日志排除查询串和 Referer；排障日志仍须脱敏后分享。

## 6. 备份、更新和恢复

```sh
bash deploy/backup.sh
```

脚本读取运行中数据库凭据，以单事务导出并检查 gzip，完整成功才保存 .backups/*.sql.gz。新建目录和备份仅当前用户可读；不包含 .env。可用 DEPLOY_ENV_FILE、DEPLOY_BACKUP_DIR 指定绝对路径；COMPOSE_PROJECT_NAME 如有设置须与启动项目名一致。导出期间不要执行迁移或 DDL。

上线后安排每日及升级前备份，保留多代并复制到另一主机或受控存储，同机备份不能抵御整机丢失。生产 .env／密钥另行加密保存；证书由 caddy-data 持久化。

更新前备份，记录旧提交与镜像 ID，检出新提交、构建新镜像并执行第 4 节 up。随后重建 web 与 edge，刷新其上游容器地址：

```sh
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml up -d --wait --wait-timeout 240 --force-recreate web edge
```

这是单实例短暂停机发布。Nginx 启动时解析后端地址，后端重建后须同步重建 web。记录实际镜像 ID／拉取镜像 digest；固定版本标签也可能被重新发布。

恢复先在独立数据库演练。以下模板会改写目标库，必须先确认备份和目标，停止业务写入；不要在日常联调库试验：

```sh
docker compose --env-file deploy/.env -f deploy/compose.yaml -f deploy/compose.https.yaml stop edge web backend
gzip -t .backups/选定备份.sql.gz
# 在 bash 中执行，检查解压与导入的返回状态。
set -o pipefail
gzip -dc .backups/选定备份.sql.gz | docker compose --env-file deploy/.env -f deploy/compose.yaml exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --user="$MYSQL_USER" "$MYSQL_DATABASE"'
```

版本回退优先将备份导入独立空库，以兼容的应用版本验证后切换；导入已有库不会清除备份外的新表。Git 回退不会撤销数据库迁移。不要运行 down -v 清理生产，也不要用 Flyway repair 掩盖冲突。

## 7. 申请前仍需完成的工作

| 工作 | 当前状态与后续步骤 |
| --- | --- |
| 服务器、DNS、HTTPS | 本目录准备配置，尚需实际资源和公网证书验证 |
| 公开介绍页 | /about 已展示实际功能与示例截图，使用项目 GitHub Issues 联系；论坛业务仍需登录 |
| 用户协议、隐私说明与备案展示 | /terms 与 /privacy 已加入；实际主体及服务器确定后核对披露，取得真实备案号后配置 SITE_ICP_RECORD 并重建 Web |
| 平台审核 | QQ 与微信分别申请，记录脱敏结果、实际回调域名 |
| 真实登录和身份映射 | US-01／US-21 待交付；约定回调 /api/v1/auth/QQ/callback 和 /api/v1/auth/WECHAT/callback 当前尚未实现 |
| 首个正式管理员 | 真实登录建号后按 [US-17 初始化说明](../docs/development/us17-administration.md#首次正式管理员)执行一次性初始化，不预置开发管理员替代 |
| 支付 | 保持渠道关闭，取得许可后分别配置并验证真实通知、查单及权益发放 |

本轮是部署准备。公开页面的源码、截图来源及上线前核对见[公开项目页面维护](../docs/development/public-site.md)。取得域名、主体与服务器后核对实际资料，再提交平台审核；不能为了审核启用 dev 登录。

## 8. 本轮验证记录

2026-12-28，在 main 的 7d2156a 基础上使用独立 see2026-deploy-prep 项目、新数据库卷和本机端口验证：

- Compose 展开校验、备份脚本语法、Caddy 配置校验通过；前后端 Dockerfile 构建通过，包含前端类型与 API 契约检查。
- prod 从空库迁移至 V18，app_user 为 0 条；数据库、后端、Nginx 健康检查通过。
- 使用 forum.localhost 和 Caddy 本地 CA，curl 显式信任测试 CA 后验证 HTTPS、HTTP 跳转、前端页面及 API 代理；生产会话 Cookie 带 Secure／HttpOnly／SameSite=Lax，开发登录请求被拒绝。未向系统安装测试 CA。
- 真实执行 backup.sh，验证备份目录 700、文件 600，恢复至独立空库后核对二进制样本与 Flyway 历史。模拟数据库服务缺失时非零退出，未留下成功文件或 partial 文件。

本轮没有重跑后端业务测试或浏览器全量测试；公开页面增加后的前端测试与截图验证见[公开页面维护说明](../docs/development/public-site.md#验证)。尚未验证公网 DNS、公共 CA 签发、渠道资格、真实登录与支付。Docker Hub 连接失败时，本地 Caddy 验证使用 AWS 公开的 Docker Official Images 同版本镜像；仓库仍引用官方 caddy:2.10.2-alpine。
