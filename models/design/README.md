# 第 6 课课前：概要设计图件

配套[概要设计草稿 HLD-0.3](../../docs/design/outline-design-specification.md)。本目录提交架构图和数据库 ER；接口设计见[接口说明](../../docs/design/interface-design.md)。

**查看方式：** GitHub／Markdown 中阅读 SVG 预览；将仓库克隆到本地后，用浏览器打开 HTML，可按原尺寸阅读图及下方说明。HTML 含可编辑的内联 SVG，不依赖 PlantUML 或 Graphviz。

## 架构图

| 图件 | 表达内容 | 浏览器阅读版／可编辑图源 | 预览 |
| --- | --- | --- | --- |
| 系统总体架构 | 浏览器、HTTPS 入口、Nginx、Spring Boot、MySQL、持久卷和外部平台；通信方向、协议及端口 | [HTML](architecture.html) | [SVG](architecture.svg) |
| 应用分层与模块架构 | 表示层、接入层、业务模块、持久化设施、数据库及进程内的外部适配器 | [HTML](application-architecture.html) | [SVG](application-architecture.svg) |

使用 architecture-diagram skill 的 HTML＋SVG 模板，保留暗色语义配色和右上角导出菜单。web/backend/db 与端口对应 [Compose](../../deploy/compose.yaml)和 [Nginx](../../deploy/nginx.conf)；HTTPS 入口是服务器 TLS 配置。业务模块和渠道适配器同属一个后端进程。

架构 HTML 右上角的 ⋯ 菜单提供复制图片、PNG 和 PDF；导出需联网加载模板的 html2canvas／jsPDF。图本身为内联 SVG，离线仍可阅读；网页字体不可用时使用系统字体。

## 数据库 ER

使用 diagram-design skill 的 **ER / data model** 模式及 **Blueprint** 样式，画布 1280 × 720。实体框列出关键属性，关系连接实体框，两端直接标注基数。

| 图件 | 主要实体与关系 | 图源 | 预览 |
| --- | --- | --- | --- |
| 账号与授权 | 用户—外部身份／头像；用户—版主授权—板块 | [HTML](er-account.html) | [SVG](er-account.svg) |
| 论坛 | 板块—帖子—评论；帖子作者与评论作者 | [HTML](er-forum.html) | [SVG](er-forum.svg) |
| 私聊核心 | 会话双方、消息发送者、会话消息、用户已读位置 | [HTML](er-chat.html) | [SVG](er-chat.svg) |
| 私聊投递 | 接收用户—outbox—会话／消息；用户—票据；有向拉黑 | [HTML](er-chat-delivery.html) | [SVG](er-chat-delivery.svg) |
| 会员与支付 | 用户／套餐—订单—交易／发放；用户—权益—装扮 | [HTML](er-membership.html) | [SVG](er-membership.svg) |
| 举报与审计 | 举报四种用户角色、所属板块、证据及操作审计 | [HTML](er-governance.html) | [SVG](er-governance.svg) |
| 认证与会话基础 | Session—属性；独立授权上下文和管理互斥记录 | [HTML](er-infrastructure.html) | [SVG](er-infrastructure.svg) |

记法：# 为主键；→ 为外键属性；1 为恰一，0..1 为零或一，0..* 为零至多。关系线没有方向箭头。复合主键的多个字段均标 #。

七图覆盖 **26 张目标表、36 条外键**，每条外键只画一次；同名实体跨图或按角色重复展示时仍代表同一张表。表头 V1～V6 是创建迁移版本，DESIGN 表示目标设计；新增字段另标 [DESIGN]。蓝色仅强调中心实体，不表示表已实现。

当前迁移已有 15 张表，另有 11 张目标表及 app_user.administrator。完整字段、类型、可空性、唯一键、索引和 CHECK 保留在 [SQL 设计快照](database-schema.sql)；[数据设计](../../docs/development/data-design.md)说明业务规则和范式。快照供设计核对，不由 Flyway 执行。

图不把 session_hash、管理互斥或多态 target_id 画成虚构外键。数据库外键无法单独保证的规则（例如一份举报至少一份证据）在各 HTML 的图下注明，由业务事务保证。

## 编辑与验证

1. 直接修改 HTML 中的内联 SVG；实体的 data-entity、data-fields 与关系的 data-child、data-parent、data-fk 同步更新。
2. 更新同名 SVG 预览。安装 diagram-design skill 的环境可用其 scripts/export_svg.py 输入.html 输出.svg；该导出器保留样式和字体回退，并处理 SVG 定义的命名空间。
3. 运行 python3 models/design/verify-diagrams.py 和 git diff --check。校验脚本仅用 Python 标准库，检查实体、字段、主外键、基数、关系覆盖及 HTML／SVG 的图形和文字同步。
4. 使用 skill 的 scripts/self_check.py 与 scripts/verify_geometry.py 检查 ER HTML，并在浏览器中查看完整图件及窄屏滚动效果。

HTML 是可编辑图源，SQL 是完整结构定义。架构图与 ER 图由 OpenAI Codex 按上述 skills 辅助绘制，项目组负责设计确认。
