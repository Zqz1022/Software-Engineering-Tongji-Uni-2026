# 同济大学校园论坛与站内私聊系统概要设计草稿

| 项目 | 内容 |
| --- | --- |
| 文档版本 | HLD-0.2，2026-12-15 |
| 课程阶段 | 第 6 次课课前：概要设计草稿 |
| 项目组 | 张启政、刘笑云、周禹佟、李灏文 |
| 需求依据 | [SRS 1.0](../requirements/software-requirements-specification.md)与 [US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md) |
| 分析输入 | [需求分析规约](../requirements/requirements-analysis-specification.md)、[追溯矩阵 v1](../../models/analysis/traceability.md) |

## 1. 课前提交范围

《第06课-项目设计建模讨论》第 1 页“三、课前准备”要求：**概要设计草稿（架构图＋数据库 ER＋接口文档）**。本稿按这三项组织，用于课堂讲解体系结构、数据关系及内外接口。

| 提交项 | 本次材料 |
| --- | --- |
| 架构图 | 第 2 节系统总体架构、第 3 节应用分层架构；包含可编辑图源 |
| 数据库 ER | 第 4 节 Chen 实体联系总览、五张关系表 ER、完整 SQL 设计快照与范式说明 |
| 接口文档 | [接口设计说明](interface-design.md)、[OpenAPI](../../contracts/openapi.yaml)、私聊事件及内外服务约定 |

同页“四、课后任务与提交物”列出的签字版概要设计规约、API 契约定稿和 ADR 在课堂讨论后提交。本稿不设置评审结论或签字页。第 7 课的详细设计、部署图和迭代计划按后续阶段提交。

## 2. HLD-01：系统总体架构

![系统总体架构图](../../models/design/architecture.svg)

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

### 4.1 业务实体与联系

![核心业务 ER 总览](../../models/design/er-overview.svg)

总览采用 Chen 记法：**矩形为实体，椭圆为属性，下划线为键，菱形为联系，1／N／M 表示联系基数，双线表示实体必须参与该联系**。例如每个帖子属于一个板块，每个订单选购一个套餐；一个订单至多对应一笔核验成功的支付交易。用户与私聊会话为多对多参与关系，本系统进一步限制每个会话恰有两名不同用户。每份举报至少保存一份证据。

总览展示论坛、私聊、支付和举报的核心业务联系；身份映射、权限关联、会员权益、装扮、会话和辅助数据完整展开在下面的关系表图中。

### 4.2 关系表 ER 与完整字段

关系表图采用 Information Engineering（乌鸦脚）记法。每个框对应一张表，每行一个字段，明确 SQL 类型、可空性、PK／FK 和唯一键组。每条连线对应设计 SQL 中的一条外键；圆圈为 0，竖线为 1，分叉为多。蓝色表已存在于 V1～V5，黄色表为设计新增，灰色框是其他图中的同一表的主键引用。app_user 的 administrator 单独标明为新增设计字段。

| 图 | 完整展开的表 | 关键关系 |
| --- | --- | --- |
| [账号与论坛](../../models/design/er-account-forum.svg) | 7 张 | 用户—身份／头像；用户—版主授权—板块；板块—帖子—评论及各自作者 |
| [私聊](../../models/design/er-chat.svg) | 6 张 | 双方用户—会话—消息；会话与用户—已读位置；有向拉黑；票据及 outbox |
| [会员与支付](../../models/design/er-membership.svg) | 6 张 | 套餐—订单—交易／发放；用户—权益—装扮 |
| [举报与审计](../../models/design/er-governance.svg) | 3 张 | 举报人与目标作者、分派与处理人；举报—证据；操作者—审计 |
| [认证与会话基础](../../models/design/er-infrastructure.svg) | 4 张 | Spring Session—属性；独立授权上下文及管理互斥行 |

共 **26 张表、36 条外键**。完整列定义、默认值、索引、CHECK 与字符排序规则集中于 [database-schema.sql](../../models/design/database-schema.sql)，五张表图由该文件生成，避免图中文字缩写掩盖字段或约束。该文件是完整目标结构的设计快照；运行时仍使用[现有 Flyway 迁移](../../backend/src/main/resources/db/migration)，本次不修改迁移或创建业务环境中的新表。

已建表与设计表的对应见[数据设计第 9.3 节](../development/data-design.md#93-实际迁移与目标关系)。13 张已建表保留现有字段类型和约束，包括 app_user.created_at 的 TIMESTAMP(6)、其余业务时间的 DATETIME(3) 及框架会话的整数时间。

### 4.3 关系约束与事务约束

| 规则 | 数据库与服务各自承担的保证 |
| --- | --- |
| 身份唯一 | UNIQUE(provider, app_id, subject) 与 UNIQUE(user_id)；首次建号和映射同事务；开发账号可无外部身份 |
| 两人唯一会话 | 两个用户外键、low < high、用户对唯一；服务检查发送者和已读用户确属会话成员 |
| 消息幂等与排序 | UNIQUE(sender_id, client_request_id)、UNIQUE(conversation_id, sequence)；服务在会话锁内分配 sequence |
| 单次发放 | 交易 order_id 唯一、grant.order_id 为主键；服务核对用户、套餐快照及平台交易，和权益更新同事务 |
| 举报证据 | evidence.report_id 外键；“至少一份证据”和公开快照唯一由创建事务保证，外键本身不能要求父表至少有一条子记录 |
| 多态目标 | report/audit 的 target_type＋target_id 由对应模块核验；不把帖子和评论合成一张虚构表，也不绘制不存在的外键 |
| 会话绑定 | oauth_context、socket ticket 的 session_hash 是校验摘要，不能当作 SPRING_SESSION.PRIMARY_ID 的外键 |

范式说明见[数据设计第 9 节](../development/data-design.md#9-er-视图与范式说明)：字段原子化，复合键属性依赖完整主键，当前板块／套餐／装扮信息在所属表维护。订单快照保存成交时事实；会话末序号、当前权益期限和举报板块范围为有明确事务维护规则的冗余。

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

本稿及配套图源、SQL 设计与接口目录由 OpenAI Codex 辅助整理；课堂讲解、设计确认与后续签字由项目组完成。
