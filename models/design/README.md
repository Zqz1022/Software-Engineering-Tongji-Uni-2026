# 设计图件

第 6 课的架构图、ER 图和 SQL 快照配套[概要设计规约 HLD-1.1](../../docs/design/outline-design-specification.md)。第 7 课的部署图配套[详细设计规约 DDD-1.1](../../docs/design/detailed-design-specification.md)。接口设计见[接口说明](../../docs/design/interface-design.md)。

**查看方式：** GitHub／Markdown 中阅读 SVG 预览；将仓库克隆到本地后，用浏览器打开 HTML，可按原尺寸阅读图及下方说明。HTML 含可编辑的内联 SVG，不依赖 PlantUML 或 Graphviz。

## 部署图

[HTML 图源与大图](deployment.html) · [SVG 预览](deployment.svg) · [节点、制品与通信](../../docs/design/detailed-design-specification.md#deployment) · [部署验收](../../docs/development/test-plan.md#deployment-tests)

![电脑和手机经 HTTPS 入口访问单台服务器上的 Nginx、Spring Boot 和 MySQL，数据库使用持久卷](deployment.svg)

实线表示本站通信或挂载，虚线箭头表示与外部平台的交互。图中区分 Dokploy 自带 Traefik 与 [Compose](../../deploy/compose.yaml) 内的三个服务；仅 web 接入共享代理网络，三个服务均不发布宿主端口。完整操作见[部署说明](../../docs/deployment.md)。邮箱认证已实现，SMTP 真实投递需单独验收，支付尚需商户联调。

编辑时修改 deployment.html 中的内联 SVG，将完整的 `<svg>…</svg>` 原样保存为 deployment.svg。运行下方验证脚本，再检查中文、箭头、端口和窄屏滚动。以下 HLD 图件与 SQL 同步邮箱认证，其余业务域保留概要设计范围，当前迁移范围见详细设计第 6 节。

## 架构图

**先读应用分层主图，再按需查看系统边界补充图。** 选型结论是“B/S、前后端分离、后端模块化单体，模块内部按职责分层”。分层描述内部职责，单体描述后端部署方式；两者同时采用。

| 图件 | 表达内容 | 浏览器阅读版／可编辑图源 | 预览 |
| --- | --- | --- | --- |
| HLD-01 应用分层架构（主图） | 表示、接入、业务服务、数据访问与渠道适配；五个业务分区同属一个 Spring Boot 进程；图内附选型依据 | [HTML](application-architecture.html) | [SVG](application-architecture.svg) |
| HLD-02 系统边界（补充图） | 浏览器、Web 入口、单个后端应用、数据库与外部平台；主要通信关系 | [HTML](architecture.html) | [SVG](architecture.svg) |

使用 architecture-diagram skill 的 HTML＋SVG 模板，保留暗色语义配色和右上角导出菜单。主图按自上而下的职责层次阅读，业务模块集中列示于服务层；每个模块在代码中仍可拥有自己的 Controller、Service 和数据访问对象。外框明确后端进程边界，模块间调用为进程内 Java 调用。

两张图表达目标架构，不表示全部功能或外部渠道已完成。主图箭头概括业务调用方向，会话存取和进程内投递任务在正文说明。补充图的 Web 入口合并表示服务器 TLS 终止和 Nginx，完整端口、容器与持久化配置见 [Compose](../../deploy/compose.yaml)和[部署说明](../../deploy/README.md)。

[概要设计第 2 节](../../docs/design/outline-design-specification.md#application-architecture)说明四人协作、事务一致性与部署成本的选型依据，对比微服务与不划分业务模块的单体，并列明共同发布、故障隔离和扩容方面的代价。第 3 节将图件对应到现有代码与外部适配约定。

架构 HTML 右上角的 ⋯ 菜单提供复制图片、PNG 和 PDF；导出需联网加载模板的 html2canvas／jsPDF。图本身为内联 SVG，离线仍可阅读；网页字体不可用时使用系统字体。SVG 预览包含图名、关键边界和选型结论，可直接用于概要设计讲解。

## 业务 ER

使用 diagram-design skill 的 **ER / data model** 模式及 **Blueprint** 样式。实体框列出关键属性，连线连接实体框；图幅为 1280 × 832，图下直接注明业务约束，SVG 预览也保留这些说明。

| 业务图 | 关系与约束 | 图源 | 预览 |
| --- | --- | --- | --- |
| 账号与授权 | 用户—邮箱凭据／本站头像；用户—版主授权—板块；凭据与个人资料独立 | [HTML](er-account.html) | [SVG](er-account.svg) |
| 论坛 | 板块—帖子—评论；分别标出帖子作者和评论作者 | [HTML](er-forum.html) | [SVG](er-forum.svg) |
| 私聊核心 | 恰好两名会话成员；发送者与阅读者均须属于会话；每会话两条已读记录 | [HTML](er-chat.html) | [SVG](er-chat.svg) |
| 有向拉黑 | 发起者—拉黑记录—目标用户；不依赖已有会话、不自动生成反向记录 | [HTML](er-chat-block.html) | [SVG](er-chat-block.svg) |
| 会员与支付 | 用户／套餐—订单—成功交易／发放；用户—权益—装扮；明确支付状态及有效期条件 | [HTML](er-membership.html) | [SVG](er-membership.svg) |
| 举报与审计 | 四种用户角色、板块、证据与审计；每份举报至少一份证据 | [HTML](er-governance.html) | [SVG](er-governance.svg) |
| 举报对象 | 帖子／评论／消息三选一，应用核验 target_type 与 target_id | [HTML](er-report-targets.html) | [SVG](er-report-targets.svg) |

记法：# 为主键；→ 为外键属性；1 为恰一，0..1 为零或一，0..* 为零至多，1..* 为至少一，2 为恰二。同名实体是同一张表的不同角色或跨图引用。蓝色强调中心实体，V1～V6／DESIGN 标识建表迁移／目标设计，新增字段另标 [DESIGN]。

**图上的基数表达业务规则，不只取数据库允许的范围。** 实线关系由 SQL 外键支撑，但“会话有两条已读记录”和“举报至少一份证据”的数量由事务进一步保证。虚线表示没有 SQL 外键、由应用维护的联系。举报对象三条虚线具有明确的 XOR 约束，必须恰好选择一个分支。

## 技术辅助数据附录

这些图解释会话、安全校验、并发协调与投递机制，另放 appendix 目录；辅助框标为 AUXILIARY，正文实体的引用标为 REFERENCE。它们保留在完整数据库设计中，不作为业务 ER 的核心实体。

| 辅助图 | 内容 | 图源 | 预览 |
| --- | --- | --- | --- |
| 认证与并发控制 | Session—属性；验证码、认证限流；独立的管理互斥行 | [HTML](appendix/er-infrastructure.html) | [SVG](appendix/er-infrastructure.svg) |
| 私聊投递与连接票据 | outbox、一次性票据与用户／会话／消息引用 | [HTML](appendix/er-chat-delivery.html) | [SVG](appendix/er-chat-delivery.svg) |

[技术辅助数据说明](../../docs/design/database-support-tables.md)解释为什么保存这些记录、独立表的原因，以及初始化、校验与清理方式。管理互斥行不表达用户归属；验证码与限流没有账号外键，原因见附录。

七张业务图涉及 20 张业务表；附录补全七张技术辅助表，合计 **27 张目标表、36 条由外键支撑的关系**，另明确展示 **三条应用关联**。本次以 V19 的邮箱凭据、验证码及限流替换旧认证目标表。其他业务图沿用 HLD 范围，不充当生产数据库全量快照；当前部署结构由 V1～V19 迁移定义。

完整字段、类型、可空性、唯一键、索引和 CHECK 保留在 [SQL 设计快照](database-schema.sql)；[数据设计](../../docs/development/data-design.md)说明业务规则和范式。快照不由 Flyway 自动执行。

## 编辑与验证

1. 直接修改 HTML 的内联 SVG，并同步实体 data-entity／data-fields 与关系的语义属性。外键关系用 data-fk；应用关联用 data-association，并注明 data-enforcement；业务数量约束标注 data-business-rule。
2. 更新同名 SVG 预览。diagram-design skill 的 scripts/export_svg.py 输入.html 输出.svg 可保留样式并处理 SVG 命名空间。
3. 运行 `python -X utf8 models/design/verify-diagrams.py` 和 `git diff --check`。脚本分别核对 SQL 外键、应用关联、业务基数及可见标签，验证 12 组图源与预览的一致性。
4. 使用 skill 的 scripts/self_check.py 与 scripts/verify_geometry.py 检查 ER HTML，并在浏览器查看完整图件及窄屏滚动效果。

图件与说明由 OpenAI Codex 辅助整理，项目组负责设计确认。SQL 与应用约束共同支撑 ER 模型，技术辅助数据另以附录说明。
