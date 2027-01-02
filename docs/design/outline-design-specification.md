# 同济大学校园论坛与站内私聊系统概要设计规约

| 项目 | 内容 |
| --- | --- |
| 文档版本 | HLD-1.1，2026-12-31（邮箱认证修订） |
| 课程阶段 | 第 6 次课课后：概要设计规约、API 契约与 ADR |
| 项目组 | 张启政、刘笑云、周禹佟、李灏文 |
| 需求依据 | [SRS 1.1](../requirements/software-requirements-specification.md)、[邮箱认证变更](../requirements/changes/CR-2026-12-31-email-auth.md)与 [US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md) |
| 分析输入 | [需求分析规约](../requirements/requirements-analysis-specification.md)、[追溯矩阵 v1.2](../../models/analysis/traceability.md) |
| 配套决策与评审 | [ADR-001～006](architecture-decisions.md)；[第 6 课历史评审单](../reviews/lesson06-design-review.md)保留 HLD-1.0 记录，邮箱修订见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) |

## 1. 设计范围与交付组成

本规约定义校园论坛与站内私聊系统的体系结构、模块职责、数据模型、接口边界及质量属性设计。需求范围以 SRS 1.1 与后续变更为依据；邮箱验证码注册普通账号，之后用邮箱密码登录并可验证邮箱找回密码，不设游客账号，VIP 展示权益与管理权限分别维护。

《第06课-项目设计建模讨论》第 1 页“四、课后任务与提交物”要求概要设计规约（评审签字）、API 契约和 ADR，“五、GitHub 检查点”要求设计文档 PR＋ADR。本版由已合并的 [PR #54 课前草稿](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/54)演进，交付组成如下。

| 提交项 | 本次材料 |
| --- | --- |
| 架构图 | 第 2 节应用分层主图及选型理由、第 3 节系统边界补充图；包含可编辑图源 |
| 数据库 ER | 第 4 节七张业务 ER、技术辅助数据附录、SQL 设计快照与范式说明 |
| 接口文档 | [接口设计说明](interface-design.md)、[OpenAPI](../../contracts/openapi.yaml)、私聊事件及内外服务约定 |
| 架构决策记录 | [ADR-001～006](architecture-decisions.md)：架构风格、持久化、会话授权、消息投递、支付与邮箱认证的取舍 |
| 正式评审记录 | [HLD-1.0 评审单](../reviews/lesson06-design-review.md)：当时的评审对象、意见处理、结论与签字；本修订的确认记录在新文档 PR |

概要设计、API 契约与 ADR 作为同一设计版本评审；成员签署的版本由评审单与对应 PR 固定。目标设计与当前代码实现状态分别说明，设计定稿不等同于全部功能验收。构件级详细设计、部署图和迭代计划按第 7 课的阶段要求另行提交。

<a id="application-architecture"></a>

## 2. HLD-01：应用分层架构与选型

**本项目选择 B/S、前后端分离、后端模块化单体，并在业务模块内部按职责分层。** 课堂以应用分层架构图为主图：从页面到接入、业务服务、数据访问与外部适配，说明职责划分；用一个 Spring Boot 进程外框说明后端部署边界。

### 2.1 架构主图

![应用架构：分层的模块化单体](../../models/design/application-architecture.svg)

[浏览器阅读版与可编辑图源](../../models/design/application-architecture.html)。图示为目标设计，业务功能与渠道接入按故事逐步实施；已实现接口以 [OpenAPI 的 implemented 标记](../../contracts/openapi.yaml)为准。

图中的“分层”和“单体”是两个不同维度，并非互斥选项：

| 维度 | 本项目选择 | 图上如何体现 |
| --- | --- | --- |
| 客户端与服务端分工 | B/S、前后端分离 | Vue 页面运行于浏览器，通过 Web 入口调用后端 API 并建立 WebSocket 连接 |
| 后端部署方式 | 单体 | 全部业务模块处在同一个 Spring Boot 外框内，统一构建、发布和运行；数据库是独立运行的存储依赖 |
| 代码组织方式 | 按业务模块划分 | auth/user、forum、chat、membership、moderation 分区协作；模块间通过进程内 Java 服务调用 |
| 内部职责划分 | 分层 | 接入层处理协议与校验，业务服务层处理规则与事务，基础设施层处理数据访问与外部渠道适配 |

图中在业务服务层集中列出五个业务分区。每个业务模块内部按需包含 Controller、Service、Mapper／Repository 与数据对象，分区贯穿各层；没有将所有 Controller 或 Mapper 合并成一个公共业务模块。auth 与 user 是两个代码包，在图中合为“账号与认证”业务分区。

### 2.2 为什么选择这个方案

| 依据 | 采用方案带来的效果 | 对应项目事实 |
| --- | --- | --- |
| 四人并行开发 | 用业务模块划分修改范围，公共服务接口形成协作边界；保留统一启动与联调方式 | 账号与治理、论坛、私聊、会员支付分别有负责人；已有四人实施约定 |
| 多条业务链要求一致性 | 在同一个数据库事务内更新相关记录，减少跨服务补偿的复杂度 | 私聊消息与 outbox 同次落库；支付交易、权益发放与订单状态同次提交；举报处置与审计保持一致 |
| 课程周期内持续交付 | 一个后端构建与部署单元，便于测试、故障定位和回滚 | 仓库只有一个 backend Maven 应用，Compose 中只有一个 backend 服务 |
| 规则与外部渠道需要演进 | 分层隔离协议、业务规则和数据／渠道访问；模块接口限制修改的传播范围 | 账号、论坛、私聊共享受控用户查询；本站核验邮箱凭据，邮件投递与支付分别通过适配器接入 |

**一致性收益来自同一数据源、事务管理与明确的事务边界，单体本身不会自动保证一致性。** 同步跨模块写操作参加调用方事务；外部网络调用在数据库事务外执行，通知、查单和幂等规则处理外部结果。

### 2.3 备选方案与代价

| 方案 | 可取之处 | 本项目的选择理由与代价 |
| --- | --- | --- |
| 分层的模块化单体（采用） | 模块分工清楚，进程内调用简单，支持同库事务，部署单元少 | 需要共同发布后端；模块共享进程资源，故障隔离与独立扩容能力有限；通过模块 API、代码评审和集成测试维护边界 |
| 按账号、论坛、私聊、会员拆为微服务 | 可按服务独立部署、扩容和隔离故障 | 当前没有已验证的独立扩容需求；四人还需承担服务通信、部署协调、链路排障及分布式一致性的额外工作，现阶段不采用 |
| 不划分业务模块的传统单体 | 初始代码组织与部署简单 | 共享数据访问和业务规则容易互相渗透，不利于四人并行修改及回归；因此在保留单体部署的同时明确模块归属与服务接口 |

当前按单后端实例运行，在线连接注册表保存在该进程内。若负载测试证明私聊等模块需要独立扩容，或模块形成不同发布节奏，再评估拆分；届时需同时设计连接路由、投递任务协调、数据所有权和跨服务一致性。选型及其后果见 [ADR-001](architecture-decisions.md#adr-001)，消息投递约束见 [ADR-004](architecture-decisions.md#adr-004)。

### 2.4 分层职责与模块协作

| 层次 | 职责与约束 |
| --- | --- |
| 表示层 | Vue 页面、路由、会话状态及 API client；使用统一导航与头像组件；权限字段仅控制展示 |
| 接入层 | Spring Security 验证会话与 CSRF，Controller 校验 DTO 并转换响应；WebSocket 处理握手和事件输出 |
| 业务服务层 | 校验账号状态、资源归属与角色权限，执行业务状态转换、幂等和事务；管理操作调用对应模块的领域服务 |
| 基础设施层 | MyBatis Mapper 与私聊 ChatRepository／JDBC 承担数据访问；渠道适配器封装外部协议与结果核验 |
| 数据存储 | MySQL InnoDB 提供事务、约束和持久化；结构随 Flyway 迁移版本演进 |

Spring Session JDBC 属于会话基础设施，会话读写不经过业务服务。私聊投递任务在同一后端进程内读取 outbox 并通过既有 WebSocket 连接推送；图中箭头概括主要业务调用方向，不要求会话存取或每次后台投递都经过 Controller。

| 模块 | 负责人 | 主要职责 | 对其他模块提供的能力 |
| --- | --- | --- | --- |
| auth / user | 张启政 | 邮箱认证、本站会话、资料、头像与账号权限 | UserDirectory、AccountPolicy、AccountAdministration |
| forum | 刘笑云 | 板块、帖子、评论、搜索和内容可见性 | ForumModeration、BoardAdministration |
| chat | 周禹佟 | 双人会话、消息、已读、拉黑和事件推送 | ChatAccess、ChatEvidence |
| membership | 李灏文 | 套餐、订单、支付、权益和装扮 | MembershipReader、MembershipAdministration |
| moderation | 张启政 | 私信举报处理、处置、管理入口和审计 | ReportScopeUpdater、AuditWriter |

跨模块使用提供方 api 服务，不访问其他模块的 Mapper／Repository 或直接写其他模块的数据表。公共用户查询不依赖会员查询，展示层组合 UserDirectory 与 MembershipReader，避免核心服务循环依赖。签名及调用者见[实施约定第 3 节](../development/implementation-contracts.md#3-公共对象及调用边界)。

三条主要处理路径：

1. 论坛读写：页面 → REST Controller → forum 服务 → 账号／板块权限核验 → MyBatis → MySQL。
2. 私聊发送：HTTP → chat 服务 → ChatRepository／JDBC 在同一事务保存消息与 outbox → 返回持久化确认；进程内后台任务通过既有 WebSocket 推送，断线后按 sequence 补取历史。
3. 会员充值：服务生成订单快照 → 适配器请求支付平台 → 可信通知或查单结果 → 交易、发放、订单状态与权益期限同次提交。

## 3. HLD-02：系统边界补充图

![系统边界：一个后端应用](../../models/design/architecture.svg)

[浏览器阅读版与可编辑图源](../../models/design/architecture.html)。此图补充浏览器、本站服务端和第三方平台的运行边界，不展开主图中的业务模块。外框表示本站服务范围，不等于一台物理主机；Web 入口合并表达服务器 HTTPS 终止与 Nginx 静态资源／反向代理。

| 组件或连接 | 职责与交互 |
| --- | --- |
| 浏览器 → Web 入口 | Vue 页面通过 HTTPS 发起请求，以 WSS 建立实时连接；本站会话与写操作 CSRF、WebSocket 票据规则见接口文档 |
| Web 入口 → backend | Nginx 提供前端静态资源，将 /api/ 请求及 WebSocket 升级连接转给同一 Spring Boot 应用 |
| backend → MySQL | MyBatis、私聊 JDBC 和 Spring Session 分别访问其负责的数据；业务模块共用数据源和本地事务机制 |
| backend → 外部平台 | EmailCodeSender 使用 SMTP/TLS 投递验证码；支付适配器通过 HTTPS 调用支付宝／微信支付并核验结果 |
| 外部平台 → 本站入口 | 支付通知经入口转给后端核验；邮箱用户在本站提交验证码，不存在 OAuth 授权回跳 |

具体端口、容器和持久卷以 [Compose](../../deploy/compose.yaml)、[Nginx](../../deploy/nginx.conf)和[部署说明](../deployment.md)为准：三个服务均不发布宿主机端口；Dokploy Traefik 终止 HTTPS，通过代理网络连接 web:80，backend 与 db 留在项目内网。主图与补充图均不表示真实外部渠道已完成接入。

现有工程对应关系如下，便于从图回到实际代码与约定：

| 架构落点 | 仓库依据 |
| --- | --- |
| 浏览器页面与接口调用 | [frontend/src/modules](../../frontend/src/modules)、[API client](../../frontend/src/api/client.ts) |
| 单个后端应用与安全入口 | [CampusForumApplication](../../backend/src/main/java/cn/edu/tongji/campusforum/CampusForumApplication.java)、[SecurityConfiguration](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/SecurityConfiguration.java) |
| 模块内分层与数据访问 | [forum 包](../../backend/src/main/java/cn/edu/tongji/campusforum/forum)、[ChatService](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatService.java)、[ChatRepository](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatRepository.java) |
| 进程内推送与后台投递 | [ChatSocketHandler](../../backend/src/main/java/cn/edu/tongji/campusforum/chat/ChatSocketHandler.java) |
| 目标模块服务与渠道适配约定 | [四人实施约定](../development/implementation-contracts.md)、[外部接入约定](../development/external-integrations.md) |

## 4. HLD-03：数据库设计

### 4.1 业务实体、属性与关系

数据库 ER 使用实体框、关键属性和双端基数：# 标识主键，→ 标识外键属性，1／0..1／0..*／1..*／2 分别表示恰一、零或一、零至多、至少一、恰二。同名实体在不同位置展示时仍代表同一张表。实线关系具有 SQL 外键支撑，虚线表示由应用维护、没有 SQL 外键的联系；图下说明数量和条件约束的保证方式。

浏览器会话、认证、投递和事务锁等技术辅助数据见第 4.4 节附录。

| 业务图 | 关键关系与条件 | 图源／阅读版 | 文档预览 |
| --- | --- | --- | --- |
| 账号与授权 | 邮箱凭据、本站上传头像和板块授权；管理员与 VIP 不另建用户实体 | [HTML](../../models/design/er-account.html) | [SVG](../../models/design/er-account.svg) |
| 论坛 | 板块—帖子—评论；各自的作者 | [HTML](../../models/design/er-forum.html) | [SVG](../../models/design/er-forum.svg) |
| 私聊核心 | 双方成员、消息、已读位置；每个会话恰好两条已读记录 | [HTML](../../models/design/er-chat.html) | [SVG](../../models/design/er-chat.svg) |
| 有向拉黑 | 拉黑发起者与目标；不要求事先建立会话 | [HTML](../../models/design/er-chat-block.html) | [SVG](../../models/design/er-chat-block.svg) |
| 会员与支付 | 套餐、订单、成功交易、发放、权益和装扮；有效期与状态条件 | [HTML](../../models/design/er-membership.html) | [SVG](../../models/design/er-membership.svg) |
| 举报与审计 | 举报四种用户角色、板块、至少一份证据、操作审计 | [HTML](../../models/design/er-governance.html) | [SVG](../../models/design/er-governance.svg) |
| 举报对象 | 帖子、评论、私聊消息三选一；应用核验多态对象引用 | [HTML](../../models/design/er-report-targets.html) | [SVG](../../models/design/er-report-targets.svg) |

#### 4.1.1 账号与授权

![SVG](../../models/design/er-account.svg)

#### 4.1.2 论坛

![SVG](../../models/design/er-forum.svg)

#### 4.1.3 私聊核心

![SVG](../../models/design/er-chat.svg)

#### 4.1.4 有向拉黑

![SVG](../../models/design/er-chat-block.svg)

#### 4.1.5 会员与支付

![SVG](../../models/design/er-membership.svg)

#### 4.1.6 举报与审计

![SVG](../../models/design/er-governance.svg)

#### 4.1.7 举报对象

![SVG](../../models/design/er-report-targets.svg)

### 4.2 数据库结构与迁移对应

正文涉及 **20 张业务表**，技术附录补全 **七张辅助表**，合计覆盖 **27 张目标表、36 条由外键支撑的关系**。另外明确展示举报对象的三条应用关联；这些虚线不增加 SQL 外键。完整结构见 [database-schema.sql](../../models/design/database-schema.sql)。

图中 V1 至 V6 标明创建该表的迁移，DESIGN 表示目标设计，已有表中的目标新增字段另标 [DESIGN]。蓝色只强调中心实体。ER 列出关键属性；SQL 保存全部字段类型、可空性、默认值、唯一键、索引、CHECK 和字符排序规则。

当前 [V1～V19 迁移](../../backend/src/main/resources/db/migration)累计创建 28 张运行表。本 HLD SQL 快照只将认证部分同步到 V19，其余业务域保留概要设计范围；完整生产结构以迁移为准。

SQL 快照不由 Flyway 自动执行；新表通过对应功能 PR 的增量迁移交付。[verify-diagrams.py](../../models/design/verify-diagrams.py)分别核对 SQL 外键、应用关联、业务基数及 HTML／SVG 一致性，不把业务规则等同于数据库约束。

### 4.3 关系约束与事务约束

| 规则 | 数据库与服务各自承担的保证 |
| --- | --- |
| 身份唯一 | email UNIQUE、email_credential.user_id 主键及外键；注册与消费码同事务；开发账号允许没有邮箱凭据，不自动赋予密码 |
| 两人唯一会话 | 两个用户外键、low < high、用户对唯一；创建事务为双方各建一条已读记录；发送者和已读用户必须属于该会话 |
| 消息幂等与排序 | UNIQUE(sender_id, client_request_id)、UNIQUE(conversation_id, sequence)；服务在会话锁内分配 sequence |
| 单次发放 | 交易 order_id 唯一、grant.order_id 为主键；本地 SUCCEEDED 恰有交易和发放，发放用户等于买家；状态与权益同事务提交 |
| 举报证据 | 图示每份举报至少一份；公开内容恰好一份快照，私聊 1—20 份；数量由创建事务保证，report_id 外键只保证归属 |
| 多态目标 | 举报 target_type＋target_id 三选一，由对应模块核验；私聊目标为选定消息中的锚点；审计对象按 action 核验，均不伪装为 SQL 外键 |
| 会话绑定 | 连接票据以 session_hash 绑定浏览器；邮箱验证码按邮箱＋用途校验，不绑定会话；重置凭据版本撤销旧会话 |

范式说明见[数据设计第 9 节](../development/data-design.md#9-er-视图与范式说明)：字段原子化，复合键属性依赖完整主键，当前板块／套餐／装扮信息在所属表维护。订单快照保存成交时事实；会话末序号、当前权益期限和举报板块范围为有明确事务维护规则的冗余。

### 4.4 技术辅助数据附录

[数据库设计附录：技术辅助数据](database-support-tables.md)单独说明下列机制及其图件：

- Spring Session 与属性保存浏览器会话，允许匿名会话先于账号存在。
- email_verification 保存邮箱＋用途的有期限摘要；auth_rate_limit 保存邮箱或全站散列桶计数，两者不虚构用户或会话外键。
- administration_guard 是固定 id=1 的事务锁定位行，保护最后一名正常管理员；实现时必须初始化并统一加锁，不表达用户归属。
- outbox 与连接票据承担可靠投递和连接认证；消息历史和用户拉黑仍属于正文业务模型。

辅助图位于 models/design/appendix，使用 AUXILIARY／REFERENCE 区分辅助数据与业务引用。完整 SQL 保留这些表，正文不把它们作为论坛核心业务实体讲解。

## 5. HLD-04：接口设计

[接口设计说明 1.1](interface-design.md)汇编 HTTP、WebSocket、模块间服务和外部渠道四类接口，以当前 OpenAPI 和接口索引列出 operationId 与路径。HTTP 契约版本为 **1.1.0**，采用 OpenAPI **3.0.3** 格式；二者分别表示本项目契约版本与规范格式版本。请求／响应 Schema、错误、访问条件与实现标记以 [OpenAPI](../../contracts/openapi.yaml)为准。事件字段以[私聊事件契约](../../contracts/chat-events.md)和 [JSON Schema](../../contracts/chat-events.schema.json)为准，事件协议保持 campus-chat.v1。

普通接口统一使用 /api/v1、本站 SESSION 和服务端授权；写请求附 X-CSRF-TOKEN。邮箱写接口校验 CSRF、验证码用途／期限或密码，执行限流；支付通知使用渠道验签与交易字段核对。客户端不能指定作者、购买人、角色或发放结果。头像上传使用 multipart/form-data，其他本站业务 JSON 拒绝未知字段。

## 6. 需求与设计对应

| 需求范围 | 架构与数据库落点 | 接口入口 |
| --- | --- | --- |
| FR-01、19；FR-02 与头像变更 | auth/user、身份／资料／头像表 | Auth、User |
| FR-03～09 | forum、板块／帖子／评论表 | Forum |
| FR-10～14、18 | chat、私聊六表 | Chat 与私聊事件 |
| FR-15～17 | moderation、举报／证据／审计与授权 | Moderation |
| FR-20～26 | membership、会员支付六表 | Membership |
| NFR-01 安全与隐私 | HLD-01／02／04；HTTPS、会话、逐次授权、证据访问边界 | 会话、权限及各资源契约 |
| NFR-02 消息性能与可靠性 | HLD-01／03；同库事务、outbox、去重和历史补齐；性能目标见第 7 节 | sendMessage、listMessages、connectChatEvents |
| NFR-03 外部故障恢复 | HLD-01／02／04；适配器超时、幂等、查单补偿 | 邮箱发码／校验、订单查询及平台通知 |

逐条 US／FR／UC 对应沿用[故事—接口覆盖](../../contracts/story-coverage.md)与分析追溯矩阵。CON-01／02 的身份、权益与渠道约束对应 HLD-03／04 和 ADR-003／005；CON-03／04 的部署与技术约束对应 HLD-01／02 和 ADR-001／002；CON-05 的隐私约束对应第 7 节，CON-06 的交易与时间约束对应 HLD-03 和 ADR-005；CON-07／08 的协作及变更要求通过模块分工、追溯关系和第 8 节的评审流程落实。

## 7. 质量属性与技术风险

本节把 SRS 的质量要求落实到架构与数据职责，验证入口沿用[开发验收清单](../development/acceptance-matrix.md)。指标和场景不因设计定稿而降低；实际运行结果由对应实现 PR 与测试报告留证。

| 需求 | 设计措施 | 验证关注点 |
| --- | --- | --- |
| NFR-01 安全与权限隔离 | 服务端会话确认身份，AccountPolicy 与资源所属模块逐次授权；写请求校验 CSRF，外部回调验证 state 或平台签名；私聊证据仅向获授权的处理人开放 | NFC-01 越权场景拒绝率 100%，合法对照成功；拒绝不写业务数据、不泄漏私聊正文或他人订单 |
| NFR-02 消息性能 | 单后端内复用在线连接，列表批量查询用户与权益；会话内序号与索引支持历史增量读取，outbox 每 200ms 轮询投递 | 同网 20 用户、合计 5 条／秒持续 5 分钟，1500 条唯一消息，接收页面显示 P95 ≤ 1 秒；轮询间隔本身不构成性能证据 |
| NFR-02 消息可靠性 | 消息与 outbox 同事务保存，提交后 HTTP 确认；发送请求唯一键防重复，会话序号支持连续历史补齐；客户端合并 HTTP 与 WebSocket 结果 | 确认丢失、重复投递、乱序与断线恢复后，保存与显示均无重复、无缺失；失败和超时样本不得从统计中剔除 |
| NFR-03 外部故障恢复 | 邮件设置有限超时，失败回滚新码；密码登录不调用 SMTP。支付外部调用与发放事务分离，通知和查单共用幂等入口 | 邮件失败不误建号／改密，已有会话和密码登录可用；支付不误发权益 |

主要技术风险与处置边界：

| 风险 | 当前设计中的处置 | 重新评估条件与负责人 |
| --- | --- | --- |
| 单实例推送及数据库投递队列形成瓶颈 | 使用有索引的 outbox 和历史恢复，已处理事件按保留期清理；暂不引入消息中间件 | NFC-02 在记录配置下不达标，或需多实例时，由周禹佟评估路由、投递协调与 ADR-004 的修订 |
| SMTP 不可用或支付渠道故障 | 邮件失败时保留原有效码，已有账号仍可密码登录。支付通过可信通知或查单恢复 | 张启政核对邮件投递，李灏文核对支付。分别留存真实接入证据，范围变化须提交需求变更 |
| 并发写入导致重复发放或授权范围不一致 | 唯一约束与本地事务结合；统一锁顺序；帖子移动通过同事务事件同步举报范围 | 各模块负责人验证竞态与回滚，涉及跨模块锁顺序的变更由调用双方共同评审 |
| 数据库同时承担业务、会话及头像存储 | 头像上传限制大小和尺寸；规范化存储；会话与业务表保留明确归属 | 容量或负载数据证明需要拆分时，由张启政与受影响模块负责人评估 ADR-002／003，不能仅增加后端实例假定问题已解决 |

## 8. 评审、版本与变更

本修订核对 main c6dd621（PR #90）。[接口目录](interface-design.md#2-http-与握手接口目录)共 81 项操作、81 项 implemented、0 项 planned；这些标记不替代实际 SMTP／支付联调或故事验收。HLD 认证模型据 V19 更新，历史第 6 课签字只对应 HLD-1.0；邮箱认证修订见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。

HLD-1.0 的历史评审入口为[第 6 课评审单](../reviews/lesson06-design-review.md)。签署范围包括本规约及其图源、数据库设计、API 与事件契约、内外服务约定及 ADR-001～005。评审意见定位到条目、图件或 operationId，修订后保留复核记录；签名与最终结论由实际评审成员填写。合并提交固定评审后的设计基线，可从 Git 历史重现对应版本。

后续设计变更通过工程 Issue＋PR 说明原因、受影响的 HLD／ADR／operationId、调用模块及验证结果；涉及 SRS 验收含义时先走需求变更。接口字段、权限或错误发生变化时同步契约、生成类型、实现与验收；数据库变化通过新增 Flyway 迁移交付，已执行的迁移与已发布需求标签不覆写。

| 版本 | 日期 | 内容 |
| --- | --- | --- |
| HLD-0.5 | 2026-12-16 | 第 6 课课前草稿；分层架构与选型理由、系统边界、七张业务 ER 及技术附图、接口目录 |
| HLD-1.0 | 2026-12-21 | 形成课后概要设计规约；补充质量属性与风险、ADR、正式评审入口及变更规则；API 契约整理为 1.0.0，并同步最新实现状态 |
| HLD-1.1 | 2026-12-31 | 按 #91 替换认证边界、ER 与 SQL 认证表、接口及故障约束；模块化单体选择和其他业务域设计范围保留 |
| HLD-1.1 校订 | 2027-01-02 | 说明 SMTP 对注册和找回的影响，按基线 OpenAPI 更正接口总数 |

课程依据：《第06课-项目设计建模讨论》第 1 页；《软件工程课程设计要求-版本2》第 2—5 页（设计评审、可追溯性、GitHub 留痕及人工确认）。

本规约由 OpenAI Codex 辅助整理既有设计、核对文件及生成文档；沿用的架构图由 architecture-diagram 辅助绘制，ER 图由 diagram-design 的 ER / data model 模式及 Blueprint 样式辅助绘制。本轮更新认证图源、模型及预览；其他业务域保留原设计范围。架构决策、接口契约与合并放行由项目组人工评审确认，签署依据为上述评审单与 PR。
