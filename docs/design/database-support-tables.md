# 数据库设计附录：技术辅助数据

配套[概要设计规约 HLD-1.0](outline-design-specification.md)。正文的业务 ER 说明用户、内容、会话、订单和治理对象；本附录说明认证、会话、并发控制和事件投递的数据。这些辅助数据保留在完整 SQL 设计中，不作为论坛的核心业务实体讲解。

## 1. 模型范围与记法

| 辅助视图 | 涉及的技术表 | 图源 | 预览 |
| --- | --- | --- | --- |
| 认证与并发控制 | SPRING_SESSION、SPRING_SESSION_ATTRIBUTES、oauth_context、administration_guard | [HTML](../../models/design/appendix/er-infrastructure.html) | [SVG](../../models/design/appendix/er-infrastructure.svg) |
| 私聊投递与连接票据 | chat_outbox、chat_socket_ticket；用户、会话和消息为引用 | [HTML](../../models/design/appendix/er-chat-delivery.html) | [SVG](../../models/design/appendix/er-chat-delivery.svg) |

图中 AUXILIARY 标识技术辅助数据，REFERENCE 标识正文已定义的业务实体。实线关系有 SQL 外键支撑；虚线及其文字说明表示由应用维护的关联。没有外键不等于没有语义联系，也不需要为事务锁虚构用户归属关系。

完整字段、类型和约束见 [SQL 设计快照](../../models/design/database-schema.sql)。六张辅助表中，Spring Session 两表、outbox 和连接票据已有迁移；oauth_context、administration_guard 属于目标设计。两张附图合计展示五条 SQL 外键，与正文业务视图共同覆盖全部表结构。

## 2. 外部授权上下文 oauth_context

![认证与并发控制辅助数据](../../models/design/appendix/er-infrastructure.svg)

一条记录表示一次 QQ／微信网站登录尝试，用于核对授权回调确实来自发起登录的浏览器。它不表示已经登录的用户，也不保存第三方令牌。

| 信息 | 用途 |
| --- | --- |
| state_hash | 本次随机 state 的摘要和主键，用于找到对应授权尝试 |
| session_hash | 发起浏览器会话标识的摘要，用于回调绑定校验 |
| provider、app_id | 限定本次授权渠道和应用 |
| return_to | 通过白名单校验的本站返回位置 |
| expires_at、consumed_at | 五分钟有效期和一次性消费状态 |

发起授权时保存上下文，同一浏览器的新尝试使旧上下文失效。回调先核验 state、浏览器会话、渠道、应用及有效期，再原子消费上下文；通过后才调用第三方平台核验身份、查找或创建本站账号。失败须重新发起，消费后的上下文不能复用。

因此，它可以在本站账号存在之前创建，没有 app_user 外键。它与浏览器会话有明确的应用绑定，但 session_hash 并非 SPRING_SESSION.PRIMARY_ID；图中用虚线说明校验关联，不宣称数据库保证了会话引用完整性。过期、消费或会话失效的上下文可按清理策略删除，不依赖会话表的级联删除。

独立表是本项目开发约定选用的存储方式，不是 OAuth 或课程要求必须出现的业务实体。完整流程见[外部集成约定](../development/external-integrations.md#3-qq微信授权流程)。

## 3. 管理操作互斥 administration_guard

该表计划只保存固定的一行 id=1，用于让涉及管理员存续的事务使用同一个数据库锁。它不保存管理员名单、权限或管理员之间的业务关系，所以不与用户实体建立归属外键。

管理员授予、撤销、账号限制和首次管理员初始化按统一顺序执行：

1. 在实现该功能的迁移中初始化 id=1；主键和 CHECK 只能限制取值，不能保证该行已经存在。
2. 开启事务，使用 SELECT … FOR UPDATE 锁定此行。
3. 按统一锁顺序取得最新账号状态、复核操作者权限，检查修改后至少保留一名正常管理员。
4. 同事务修改状态、追加审计，提交或回滚时释放锁。

这一机制防止两个并发请求分别撤销一名管理员时，都基于过时的“还有另一人”判断而造成无人管理。所有相关写入口都必须遵循同一流程；仅创建表本身不能实现保护。具体事务约定见[数据设计第 7 节](../development/data-design.md#7-锁顺序与跨模块事务)。

## 4. Spring Session 数据

SPRING_SESSION 保存浏览器会话；SPRING_SESSION_ATTRIBUTES 保存框架管理的属性。一条属性恰属一个会话，一个会话可有零至多条属性。该关系具有真实外键，删除会话时级联删除属性。

匿名浏览器也可建立会话；登录成功后会话标识会轮换。不能将“一条会话必定对应一个已登录用户”作为通用关系，也不能将字符串 PRINCIPAL_NAME 直接画成 app_user.id 的外键。

## 5. 私聊投递与连接票据

![私聊投递与连接票据辅助数据](../../models/design/appendix/er-chat-delivery.svg)

chat_outbox 保存已提交事务需要投递的事件，关联接收用户、会话和可选的消息。已读等事件允许没有 message_id。接收人必须是会话成员，关联消息必须属于同一会话，这些跨字段条件由业务事务和投递服务核验。outbox 可以重投或清理；聊天历史以 chat_message 为数据来源。

chat_socket_ticket 保存一次性 WebSocket 连接票据，关联申请用户，并通过 session_hash 绑定申请时的浏览器会话。票据有效期 30 秒，消费时同时核验用户、会话、期限和未消费状态；不把摘要当成 Session 外键。

用户拉黑是持久的业务关系，单独展示在[有向拉黑 ER](../../models/design/er-chat-block.svg)中，不放入投递辅助数据视图。
