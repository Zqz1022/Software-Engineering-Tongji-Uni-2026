# 同济大学校园论坛与站内私聊系统概要设计草稿

| 项目 | 内容 |
| --- | --- |
| 文档版本 | HLD-0.4，2026-12-16 |
| 课程阶段 | 第 6 次课课前：概要设计草稿 |
| 项目组 | 张启政、刘笑云、周禹佟、李灏文 |
| 需求依据 | [SRS 1.0](../requirements/software-requirements-specification.md)与 [US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md) |
| 分析输入 | [需求分析规约](../requirements/requirements-analysis-specification.md)、[追溯矩阵 v1](../../models/analysis/traceability.md) |

## 1. 课前提交范围

《第06课-项目设计建模讨论》第 1 页“三、课前准备”要求：**概要设计草稿（架构图＋数据库 ER＋接口文档）**。本稿按这三项组织，用于课堂讲解体系结构、数据关系及内外接口。

| 提交项 | 本次材料 |
| --- | --- |
| 架构图 | 第 2 节系统总体架构、第 3 节应用分层架构；包含可编辑图源 |
| 数据库 ER | 第 4 节七张业务 ER、技术辅助数据附录、SQL 设计快照与范式说明 |
| 接口文档 | [接口设计说明](interface-design.md)、[OpenAPI](../../contracts/openapi.yaml)、私聊事件及内外服务约定 |

同页“四、课后任务与提交物”列出的签字版概要设计规约、API 契约定稿和 ADR 在课堂讨论后提交。本稿不设置评审结论或签字页。第 7 课的详细设计、部署图和迭代计划按后续阶段提交。

## 2. HLD-01：系统总体架构

![系统总体架构图](../../models/design/architecture.svg)

[浏览器阅读版与可编辑图源](../../models/design/architecture.html)。

系统采用 **B/S、前后端分离、后端模块化单体**。Vue 页面运行于浏览器；Nginx 提供构建后的静态资源并代理 API 和 WebSocket；所有后端业务模块运行于同一个 Spring Boot 进程；MySQL 保存业务数据、头像、会话与消息 outbox。QQ／微信登录和支付宝／微信支付位于系统边界外。

四人团队使用一个后端部署单元，便于联调和故障定位；消息与 outbox、支付与会员发放、举报处置与审计可以利用同库事务保持一致。按业务模块分工，模块内部再分层，满足现有规模下的协作与隔离需求。

图中节点、协议与运行配置对应如下。HTTPS 入口表示服务器上需配置的 TLS 终止服务，图中不填写尚未确定的服务器 IP 或域名。

| 节点或连接 | 设计与配置依据 |
| --- | --- |
| 浏览器 → HTTPS 入口 | HTTPS/WSS 443；普通请求携带本站 SESSION，写请求附 CSRF；WebSocket 使用一次性票据 |
| HTTPS 入口 → web | 服务器回环地址 127.0.0.1:8088，映射 Nginx 容器 80；同站点提供页面与 API |
| web → backend | HTTP 8080；/api/ 反向代理，私聊事件连接转发 Upgrade/Connection 头 |
| backend → db | MySQL 协议／JDBC 3306；数据库名 campus_forum；MyBatis 与 Spring Session 各自访问相应表 |
| db → mysql-data | 数据文件挂载至 /var/lib/mysql，容器重建保留数据 |
| backend → 外部平台 | HTTPS 请求；登录身份与支付结果均在服务端核验 |
| 外部回调 → 本站 | 登录由浏览器回跳；支付平台通知直接访问 HTTPS 入口并按平台协议验签 |

端口与容器依据：[Compose](../../deploy/compose.yaml)、[Nginx](../../deploy/nginx.conf)、[部署说明](../../deploy/README.md)。backend 与 db 没有发布宿主机端口。当前方案为单后端实例，在线连接注册表保存在该进程内；多实例部署需增加连接路由和工作器协调设计。

## 3. HLD-02：应用分层与模块职责

![应用分层架构图](../../models/design/application-architecture.svg)

[浏览器阅读版与可编辑图源](../../models/design/application-architecture.html)。外部渠道适配器位于同一 Spring Boot 进程内，第三方平台位于进程外。

| 层次 | 职责与约束 |
| --- | --- |
| 表示层 | Vue 页面、路由、会话状态及 API client；使用统一导航与头像组件；权限字段仅控制展示 |
| 接入层 | Spring Security 验证会话、CSRF 和账号状态；Controller 校验 DTO 并转换响应；WebSocket 处理握手和事件 |
| 业务服务层 | 核验资源归属与角色权限，执行状态转换、幂等和事务；管理操作调用对应领域服务 |
| 基础设施层 | MyBatis 执行 SQL，Spring Session JDBC 存取会话，渠道适配器访问外部平台 |
| 数据层 | MySQL InnoDB 承担事务、约束和持久化；结构随 Flyway 迁移版本演进 |

| 模块 | 负责人 | 主要职责 | 对其他模块提供的能力 |
| --- | --- | --- | --- |
| auth / user | 张启政 | 外部登录、本站会话、资料、头像与账号权限 | UserDirectory、AccountPolicy、AccountAdministration |
| forum | 刘笑云 | 板块、帖子、评论、搜索和内容可见性 | ForumModeration、BoardAdministration |
| chat | 周禹佟 | 双人会话、消息、已读、拉黑和事件推送 | ChatAccess、ChatEvidence |
| membership | 李灏文 | 套餐、订单、支付、权益和装扮 | MembershipReader、MembershipAdministration |
| moderation | 张启政 | 举报分派、处置、管理入口和审计 | ReportScopeUpdater、AuditWriter |

跨模块使用提供方 api 服务，不访问其他模块的 Mapper。同步写操作参与同一事务；网络调用在数据库事务外执行。公共用户查询不依赖会员查询，展示层组合 UserDirectory 与 MembershipReader，避免核心服务循环依赖。签名及调用者见[实施约定第 3 节](../development/implementation-contracts.md#3-公共对象及调用边界)。

三条主要处理路径：

1. 论坛读写：页面 → REST → forum 服务 → 用户／板块权限核验 → MyBatis → MySQL。
2. 私聊发送：HTTP → chat 事务 → 消息及 outbox 同次提交 → HTTP 确认；后台任务通过既有 WebSocket 推送，断线后按 sequence 补取历史。
3. 会员充值：服务生成订单快照 → 适配器请求支付平台 → 可信通知或查单结果 → 交易、发放、订单状态与权益期限同次提交。

## 4. HLD-03：数据库设计

### 4.1 业务实体、属性与关系

数据库 ER 使用实体框、关键属性和双端基数：# 标识主键，→ 标识外键属性，1／0..1／0..*／1..*／2 分别表示恰一、零或一、零至多、至少一、恰二。同名实体在不同位置展示时仍代表同一张表。实线关系具有 SQL 外键支撑，虚线表示由应用维护、没有 SQL 外键的联系；图下说明数量和条件约束的保证方式。

![论坛实体关系图](../../models/design/er-forum.svg)

七张业务图采用 Blueprint 样式，每图至多七个实体框，展示用户、论坛、私聊、会员和治理关系。浏览器会话、认证、投递和事务锁等技术辅助数据见第 4.4 节附录。

| 业务图 | 关键关系与条件 | 图源／阅读版 | 文档预览 |
| --- | --- | --- | --- |
| 账号与授权 | 渠道身份、本站上传头像和板块授权；管理员与 VIP 不另建用户实体 | [HTML](../../models/design/er-account.html) | [SVG](../../models/design/er-account.svg) |
| 论坛 | 板块—帖子—评论；各自的作者 | [HTML](../../models/design/er-forum.html) | [SVG](../../models/design/er-forum.svg) |
| 私聊核心 | 双方成员、消息、已读位置；每个会话恰好两条已读记录 | [HTML](../../models/design/er-chat.html) | [SVG](../../models/design/er-chat.svg) |
| 有向拉黑 | 拉黑发起者与目标；不要求事先建立会话 | [HTML](../../models/design/er-chat-block.html) | [SVG](../../models/design/er-chat-block.svg) |
| 会员与支付 | 套餐、订单、成功交易、发放、权益和装扮；有效期与状态条件 | [HTML](../../models/design/er-membership.html) | [SVG](../../models/design/er-membership.svg) |
| 举报与审计 | 举报四种用户角色、板块、至少一份证据、操作审计 | [HTML](../../models/design/er-governance.html) | [SVG](../../models/design/er-governance.svg) |
| 举报对象 | 帖子、评论、私聊消息三选一；应用核验多态对象引用 | [HTML](../../models/design/er-report-targets.html) | [SVG](../../models/design/er-report-targets.svg) |

基数表达业务有效状态，不局限于外键单独允许的范围。例如会话—已读位置在图中为 1:2，举报—证据为 1:1..*；SQL 外键确保子记录归属，业务事务确保数量。举报对象图的三条分支为互斥且完备的选择：每份举报恰好关联一类中的一个对象，不能解释为三项互相独立的可选引用。

### 4.2 数据库结构与迁移对应

正文涉及 **20 张业务表**，技术附录补全 **六张辅助表**，合计覆盖 **26 张目标表、36 条由外键支撑的关系**。另外明确展示举报对象的三条应用关联和授权上下文的会话绑定；这些虚线不增加 SQL 外键。完整结构见 [database-schema.sql](../../models/design/database-schema.sql)。

图中 V1 至 V6 标明创建该表的迁移，DESIGN 表示目标设计，已有表中的目标新增字段另标 [DESIGN]。蓝色只强调中心实体。ER 列出关键属性；SQL 保存全部字段类型、可空性、默认值、唯一键、索引、CHECK 和字符排序规则。

当前 [V1～V6 迁移](../../backend/src/main/resources/db/migration)已创建 **15 张表**；其中 V6 创建 forum_post、forum_comment，帖子正文为 MEDIUMTEXT，评论正文为 TEXT。其余 **11 张表**和 app_user.administrator 为目标设计，对应[数据设计第 9.3 节](../development/data-design.md#93-实际迁移与目标关系)。

SQL 快照不由 Flyway 自动执行；新表通过对应功能 PR 的增量迁移交付。[verify-diagrams.py](../../models/design/verify-diagrams.py)分别核对 SQL 外键、应用关联、业务基数及 HTML／SVG 一致性，不把业务规则等同于数据库约束。

### 4.3 关系约束与事务约束

| 规则 | 数据库与服务各自承担的保证 |
| --- | --- |
| 身份唯一 | UNIQUE(provider, app_id, subject) 与 UNIQUE(user_id)；首次建号和映射同事务；开发账号可无外部身份 |
| 两人唯一会话 | 两个用户外键、low < high、用户对唯一；创建事务为双方各建一条已读记录；发送者和已读用户必须属于该会话 |
| 消息幂等与排序 | UNIQUE(sender_id, client_request_id)、UNIQUE(conversation_id, sequence)；服务在会话锁内分配 sequence |
| 单次发放 | 交易 order_id 唯一、grant.order_id 为主键；本地 SUCCEEDED 恰有交易和发放，发放用户等于买家；状态与权益同事务提交 |
| 举报证据 | 图示每份举报至少一份；公开内容恰好一份快照，私聊 1—20 份；数量由创建事务保证，report_id 外键只保证归属 |
| 多态目标 | 举报 target_type＋target_id 三选一，由对应模块核验；私聊目标为选定消息中的锚点；审计对象按 action 核验，均不伪装为 SQL 外键 |
| 会话绑定 | 授权上下文和连接票据使用 session_hash 绑定浏览器；这是应用校验，不能将该摘要当作现有 Session 主键外键 |

范式说明见[数据设计第 9 节](../development/data-design.md#9-er-视图与范式说明)：字段原子化，复合键属性依赖完整主键，当前板块／套餐／装扮信息在所属表维护。订单快照保存成交时事实；会话末序号、当前权益期限和举报板块范围为有明确事务维护规则的冗余。

### 4.4 技术辅助数据附录

[数据库设计附录：技术辅助数据](database-support-tables.md)单独说明下列机制及其图件：

- Spring Session 与属性保存浏览器会话，允许匿名会话先于账号存在。
- oauth_context 表示一次外部登录尝试，与浏览器会话通过摘要绑定和一次性校验关联。
- administration_guard 是固定 id=1 的事务锁定位行，保护最后一名正常管理员；实现时必须初始化并统一加锁，不表达用户归属。
- outbox 与连接票据承担可靠投递和连接认证；消息历史和用户拉黑仍属于正文业务模型。

辅助图位于 models/design/appendix，使用 AUXILIARY／REFERENCE 区分辅助数据与业务引用。完整 SQL 保留这些表，正文不把它们作为论坛核心业务实体讲解。

## 5. HLD-04：接口设计

[接口设计说明](interface-design.md)汇编 HTTP、WebSocket、模块间服务和外部渠道四类接口，附全部 67 个 operationId 与路径。请求／响应 Schema、错误、访问条件与实现标记以 [OpenAPI 3.0.3](../../contracts/openapi.yaml)为准。事件字段以[私聊事件契约](../../contracts/chat-events.md)和 [JSON Schema](../../contracts/chat-events.schema.json)为准。

普通接口统一使用 /api/v1、本站 SESSION 和服务端授权；写请求附 X-CSRF-TOKEN。登录回调使用浏览器绑定的一次性 state；支付通知使用渠道验签与交易字段核对。客户端不能指定作者、购买人、角色或发放结果。头像上传使用 multipart/form-data，其他本站业务 JSON 拒绝未知字段。

## 6. 需求与设计对应

| 需求范围 | 架构与数据库落点 | 接口入口 |
| --- | --- | --- |
| FR-01、19；FR-02 与头像变更 | auth/user、身份／资料／头像表 | Auth、User |
| FR-03～09 | forum、板块／帖子／评论表 | Forum |
| FR-10～14、18 | chat、私聊六表 | Chat 与私聊事件 |
| FR-15～17 | moderation、举报／证据／审计与授权 | Moderation |
| FR-20～26 | membership、会员支付六表 | Membership |
| NFR-01 安全与隐私 | HLD-01／02／04；HTTPS、会话、逐次授权、证据访问边界 | 会话、权限及各资源契约 |
| NFR-02 私聊可靠性 | HLD-02／03；持久化确认、outbox、去重和历史补齐 | sendMessage、listMessages、connectChatEvents |
| NFR-03 外部故障恢复 | HLD-02／04；适配器超时、幂等、查单补偿 | 登录回调、订单查询及平台通知 |

逐条 US／FR／UC 对应沿用[故事—接口覆盖](../../contracts/story-coverage.md)与分析追溯矩阵。质量指标仍以 SRS 与开发验收清单为准，本稿说明实现落点。

本稿及配套图源、SQL 设计与接口目录由 OpenAI Codex 辅助整理；架构图使用 architecture-diagram，ER 图使用 diagram-design 的 ER / data model 模式及 Blueprint 样式；课堂讲解、设计确认与后续签字由项目组完成。
