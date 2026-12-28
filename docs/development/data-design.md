# 业务数据与一致性设计

版本 1.8，2026-12-23。对应 [SRS 1.0](../requirements/software-requirements-specification.md)、[US-02 头像变更](../requirements/changes/CR-2026-12-11-us02-avatar.md)与 [OpenAPI](../../contracts/openapi.yaml)，由[概要设计草稿 HLD-0.4](../design/outline-design-specification.md)引用。本文定义目标关系数据库设计，逐字段类型、键、索引及 CHECK 见[SQL 设计快照](../../models/design/database-schema.sql)；V1/V2 已提供 Spring Session、app_user、forum_board。US-02 的 V3 新增 avatar_url、campus、updated_at 及会员展示读取用的 membership_entitlement、membership_decoration；V4 新增 user_avatar 保存规范化头像；V5 新增六张私聊表，V6 新增帖子及评论表；V7 新增 moderation_report 和 moderation_evidence，V8 扩展本人撤回与个人删除；V9 新增 app_user.administrator、user_board_role 和 audit_event（US-16），正式迁移不授予角色；V10 新增按对象处置关联及 system_notification；V11 新增会员套餐及订单快照，V12 新增交易及续费发放记录。具体清单见第 9.3 节；其余字段和表按对应功能逐步实施。迁移与 QQ 分支的协调见 [US-02 实现说明](us02-profile.md)。

## 1. 类型与迁移规则

- MySQL 8.4、InnoDB、utf8mb4；业务整数 ID 为 BIGINT 自增并限制在 JSON 安全整数内，关联 ID 同类型；订单号用 CHAR(32)，请求 UUID 用 CHAR(36)。对 UUID、state hash、渠道身份和渠道交易号使用 ASCII/binary 精确比较，不能用不区分大小写的昵称排序规则定位身份。
- 下文 id 均为主键；外键不级联删除业务证据和交易，使用 RESTRICT。删除帖子/评论只改可见状态。时间 DATETIME(3) UTC，现有表时间列保持兼容，由序列化层统一毫秒；应用连接时区 UTC。
- 字段未注明可空即 NOT NULL。TEXT 的码点上限由 Bean Validation/服务校验，不能靠 SQL 字节长度代替；金额 BIGINT 分、时长 INT 日，均为正值。CHECK 约束状态枚举及数值范围，唯一约束处理并发。
- 脚本名使用 V{下一个版本}__模块_含义.sql；迁移号合并前由组长协调。新表及新字段随对应功能实施，不提前创建全套空表；每次验证空库与 V1/V2 升级两条路径。既有迁移不覆写。

## 2. 账号与身份（张启政）

| 表 | 字段与类型 | 约束与索引 |
| --- | --- | --- |
| app_user（已有） | id；display_name VARCHAR(80)；status ACTIVE/RESTRICTED；created_at；新增 avatar_url VARCHAR(2048) 可空、campus VARCHAR(16) 可空、administrator BOOLEAN 默认 false、updated_at | API 昵称 2—40 码点；不要求昵称唯一；校区 CHECK 为四个代码或 null；id 不复用 |
| user_avatar（V4） | user_id FK app_user 主键；version CHAR(36) ASCII/binary；image MEDIUMBLOB；updated_at DATETIME(3) | 每人一张当前 PNG，事务内替换图片和 app_user.avatar_url；版本变化，旧 URL 返回 404；读取需正常账号 |
| external_identity | id；user_id FK app_user；provider QQ/WECHAT；app_id VARCHAR(128)；subject VARCHAR(255)；created_at | UNIQUE(provider,app_id,subject)；UNIQUE(user_id)（本期无渠道绑定）；无 password/access_token 列 |
| oauth_context | state_hash CHAR(64)；session_hash CHAR(64)；provider；app_id；return_to VARCHAR(200)；expires_at；consumed_at 可空 | state_hash 主键；每次发起撤销该浏览器旧上下文；state 为 32 字节 CSPRNG，以 base64url 发送，仅存 SHA-256；过期记录定期清理 |
| user_board_role | user_id FK；board_id FK forum_board；created_at | 联合主键(user_id,board_id)；管理员 flag 独立于板块授权；VIP 不存入此表 |
| administration_guard | id TINYINT，固定 1 | 管理员授予、移除、限制事务先锁此行，再核对至少一个 ACTIVE 管理员 |

首次授权：state 在短事务内原子标记已消费后，再调用外部平台；失败必须重新发起，不能复用 state。外部调用不持有数据库锁。得到可信 subject 后，在一个建号事务中插入 app_user + external_identity；唯一冲突回滚整个候选事务（不能遗留孤儿用户），在新事务读既有映射并检查账号状态。不同浏览器合法授权并发只产生一个账号。

已有映射不刷新本站头像/昵称/校区/角色。首次昵称采用可用渠道昵称，trim 后长度不合法则使用“校园用户”+本地 ID；首次渠道头像只允许可信 HTTPS URL 或 null；用户上传后使用服务端生成的本站相对地址，前端加载失败回默认图标。头像上传在用户锁下原子替换 user_avatar 与 avatar_url，不保存原始文件名和元数据。平台 token 仅用于本次服务端身份请求，不写业务表、日志或 Cookie。

建号事务提交且账号正常后，通过统一 SessionLoginService 建立会话，轮换 session ID、清除旧 CSRF 并保存 SecurityContext。如果会话保存失败，账号可以已存在，但不得向浏览器报告登录成功；重新登录复用映射。

管理员初始化采用部署任务中的一次性运维命令：仅当不存在正常管理员时将已通过真实渠道创建的指定账号授予管理员，在事务中锁 administration_guard 并写审计；不提供公开 bootstrap API、不在正式迁移中硬编码成员 ID。该命令由治理功能 PR 实现并记录执行人。开发角色数据仅放 dev/test。

## 3. 论坛（刘笑云）

| 表 | 字段与类型 | 约束与索引 |
| --- | --- | --- |
| forum_board（已有） | id、code、name、description、sort_order、enabled | code 唯一且创建后不可改；停用不物理删除，也不移除授权 |
| forum_post | id；author_id FK app_user；board_id FK；campus VARCHAR(16)；title VARCHAR(120)；body MEDIUMTEXT；visibility VISIBLE/HIDDEN/DELETED；comments_enabled BOOLEAN 默认 true；created_at、updated_at | 索引(board_id,visibility,created_at,id)、(campus,visibility,created_at,id)、(visibility,created_at,id)、author_id；校区必填且为四枚举 |
| forum_comment | id；post_id FK；author_id FK；body TEXT；visibility VISIBLE/HIDDEN/DELETED；created_at、updated_at | 索引(post_id,visibility,created_at,id)、author_id；正文 1—2000 码点 |

V6 为 US-03 创建帖子和评论表。20,000 个四字节字符可能超过 TEXT 的字节上限，因此帖子正文使用 MEDIUMTEXT，并通过 CHAR_LENGTH 限制为 1—20,000 个码点。列表、搜索、详情、评论接口统一判断板块 enabled 和父帖 visibility。搜索先用 MySQL 字面 LIKE，并转义 %、_ 和转义字符；SRS 未要求搜索集群。按 API 指定排序并以 ID 作为同时间的次级排序。commentCount 仅统计可见评论，不含隐藏/删除。

发帖持有当前作者和目标板块行锁；评论持有作者及父帖锁，在事务中检查可见性、comments_enabled，和删除/关闭评论串行。作者编辑需同时核验原板块和目标板块；跨板块移动后，以新的板块权限治理；同事务同步发布 PostMoved 领域事件（不使用 AFTER_COMMIT），由 moderation 更新该帖及评论的已有举报 board_id。监听器写入失败则整次移动回滚；forum 不直接写治理表。举报创建与移动都先锁板块和父帖，再写报告，避免范围丢失更新。删除/隐藏提交后，普通列表、搜索、详情均不可访问；举报证据已另行快照，内容删除不抹掉证据。

## 4. 私聊（周禹佟）

| 表 | 字段与类型 | 约束与索引 |
| --- | --- | --- |
| chat_conversation | id；user_low_id、user_high_id FK app_user；last_sequence BIGINT 默认 0；created_at | CHECK low < high；UNIQUE(low,high)，禁止自聊；两侧用户索引用于会话列表 |
| chat_message | id；conversation_id FK；sequence BIGINT；sender_id FK；client_request_id CHAR(36)；body TEXT；created_at | UNIQUE(conversation_id,sequence)、UNIQUE(sender_id,client_request_id)；正文 1—2000 码点；消息不可编辑/删除 |
| chat_read_position | conversation_id FK、user_id FK；read_up_to_sequence BIGINT 默认 0 | 联合主键；user 必须是该会话参与者（服务校验）；已读位置只能单调推进 |
| chat_block | owner_id FK、target_id FK；created_at | 联合主键(owner_id,target_id)，CHECK owner != target；记录单向拉黑，发送检查双向存在性 |
| chat_socket_ticket | ticket_hash CHAR(64) 主键；user_id FK；session_hash CHAR(64)；expires_at、consumed_at 可空 | 单次票据 30 秒；存 hash；消费后或过期清理，不存查询参数明文 |
| chat_outbox | id CHAR(36)；recipient_id FK；conversation_id FK；event_type；message_id FK 可空；payload JSON；created_at；delivered_at 可空 | id 即 eventId；消息/已读/状态事件和业务事务一起入库；索引(delivered_at,created_at) |

发送事务通过 AccountPolicy.lockUsers 按 ID 升序锁双方用户，读取最新状态和两向拉黑；再锁 conversation。已存在 sender+clientRequestId 时比较 conversation 和原始 body；不相同返回冲突，相同返回原消息（仍先检查当前发送权限）。首次发送递增 last_sequence，插入消息以及发给双方的 outbox 事件，同一事务提交。HTTP 200 只能发生在提交之后；WebSocket 投递失败不回滚消息。

sequence 为会话内连续提交顺序：同一会话行锁保证 n+1 不先于 n 提交。不要用全库自增 message.id 做重连游标，否则并发未提交记录可能漏读。最后消息用最大 sequence，未读数为 sender != 当前用户且 sequence > read_up_to_sequence 的数量；发送者自己的消息不增加其未读。

拉黑/解除也先锁双方用户，因此与发送存在明确先后顺序；拉黑提交前已经提交的消息仍属于合法历史，之后的发送拒绝。创建会话同样锁双方，唯一冲突返回既有会话。已读事务锁自己的位置行，用 max 更新；越过 last_sequence 或不属于该会话的位置拒绝。

outbox 由单应用工作器每 200ms 轮询，事务提交后推送；投递前再次核验目标账号、会话和参与关系。不承诺恰好一次传输；进程在发出后、标记前崩溃会重发，客户端去重。离线无连接可标记已处理，历史是持久恢复来源；已处理事件保留 24h 后清理，消息不随 outbox 清理。此为单实例增量方案，多实例推送必须先另做路由设计，不能直接扩容假定内存连接共享。

## 5. 会员与支付（李灏文）

| 表 | 字段与类型 | 约束与索引 |
| --- | --- | --- |
| membership_plan | id；name VARCHAR(60)；price_fen BIGINT；currency CHAR(3) 固定 CNY；duration_days INT；enabled BOOLEAN；created_at、updated_at | 金额 1…100000000 分；天数 1…3650；只能下架，历史引用不删除 |
| membership_order | id CHAR(32)；buyer_id FK；client_request_id；plan_id FK；plan_name、price_fen、currency、duration_days 快照；channel；payment_status PENDING/SUCCEEDED/CLOSED；grant_status NOT_GRANTED/GRANTED；provider_request_started BOOLEAN 默认 false；created_at、expires_at、paid_at 可空、granted_at 可空、granted_until 可空 | UNIQUE(buyer_id,client_request_id)；索引(buyer_id,created_at,id)、(payment_status,expires_at)；快照创建后不可改 |
| payment_transaction | id；order_id FK；channel、merchant_id、app_id、provider_trade_id；amount_fen、currency、paid_at、verified_at | UNIQUE(order_id)、UNIQUE(channel,merchant_id,provider_trade_id)；只存核验后成功交易；不记录密钥及原始敏感通知 |
| membership_entitlement | user_id FK 主键；expires_at 可空；selected_decoration_code FK 可空；updated_at | 可随开户创建，或在用户锁下原子初始化；会员有效性每次依 Clock 计算 |
| membership_grant | order_id FK 主键；user_id FK；duration_days；granted_at；previous_expires_at 可空；new_expires_at | 单订单只能有一条；记录实际发放时钟与最终期限 |
| membership_decoration | code VARCHAR(40) 主键；name VARCHAR(60)；preview_path VARCHAR(200)；vip_only BOOLEAN | 平台内置静态资源目录，客户端仅选 code；当前目录皆 VIP 专属 |

[US-22](us22-vip-orders.md) 先用 AccountPolicy 锁定购买者并核验账号，再以购买者和规范化的请求 UUID 查原单。同键同参返回原快照，参数不同拒绝。新单校验渠道，用 FOR SHARE 读取在售套餐，避免快照与并发改价、下架交错。写入服务端价格、币种、名称及购买时长，expires_at=创建时刻+30min。金额以整数分存储，后续对接支付宝时精确换算为元字符串，微信使用整数分。

调用下单/支付入口之前，短事务把 provider_request_started=true，再调用外部平台；进程崩溃也只能按原商户订单查单/重试，不能把不确定结果本地关闭。未曾调用平台的订单可本地关闭，已开始调用的必须可信查单/关单核对。平台调用不持有本地长事务。

通知和主动查单统一调用 PaymentResultService.applyVerifiedResult(VerifiedPayment)。VerifiedPayment=(channel,merchantId,appId,orderId,providerTradeId,amountFen,currency,status,paidAt)，只能由校验后的服务端适配器构造。发放事务锁购买者用户行、entitlement，再锁 order；核对全部快照和渠道字段后写交易、grant、订单 SUCCEEDED/GRANTED、expires_at 一起提交。newExpiry=max(旧到期,此次 Clock.now)+durationDays×24h。相同订单重复读取原结果，不同订单因同用户锁串行累加。

支付成功与发放在本地采用单事务，因此本地正常结果为 PENDING/NOT_GRANTED、CLOSED/NOT_GRANTED、SUCCEEDED/GRANTED；不持久化 SUCCEEDED/NOT_GRANTED 的半完成结果。平台已支付但本地事务失败时，本地仍是旧状态，页面提示待核对，重试通知/查单恢复。grantedUntil 是此订单当时发放后的期限，/membership/me 返回最新总期限，二者不要混用。

可信成功是最高优先事实：包括本地 CLOSED 后迟到的可信成功也进入统一发放并记录恢复原因；已 SUCCEEDED 不能被后到未支付/关闭状态回退。用户关闭窗口本身不改变状态。取消或超时通过关闭流程核对；调度器每 60 秒处理超时 PENDING 订单，并查单补偿。外部失败保持原数据，下轮重试。

会员到期以读取时判定，无需依赖定时任务先改角色。到期时 goldName=false、实际 decorationCode=null；保存的选项可保留，续费恢复该有效目录中的选择。未设置会员记录等同普通权益，不影响管理授权。

## 6. 治理与审计（张启政，调用各模块）

| 表 | 字段与类型 | 约束与索引 |
| --- | --- | --- |
| moderation_report | id；reporter_id FK；target_type POST/COMMENT/MESSAGE；target_id；target_author_id FK；board_id FK 可空；reason VARCHAR(1000)；status OPEN/RESOLVED/REJECTED/WITHDRAWN；withdrawn_at 可空；reporter_deleted_at 可空；assigned_admin_id FK 可空；outcome 可空；resolution_reason 可空；resolved_by FK 可空；created_at、resolved_at 可空 | target 多态归属由模块校验，不建错误的跨表 FK；索引(reporter_id,created_at)、(board_id,status)、(assigned_admin_id,status) |
| moderation_evidence | id；report_id FK；source_message_id FK 可空；snapshot JSON；created_at | 私聊一条所选消息一条证据，UNIQUE(report_id,source_message_id)；公开内容一份快照（服务保证）；证据包含必要作者、时间和正文，不扩展为全会话 |
| audit_event | id；actor_id FK；action、target_type、target_id；reason VARCHAR(1000)；result 固定 SUCCEEDED；created_at | 追加写，索引(actor_id,created_at)、(target_type,target_id,created_at)；无公开修改/删除 API |

公开举报按对应板块授权处理；私信举报由正常管理员直接核查并处理，证据仍限定举报时选中的消息快照。队列仅返回元数据；举报原因、处置理由及选中消息通过具体举报 evidence 接口提供。每次请求重新核验账号及管理员授权；撤回或撤销授权后不可继续读取。

按[US-15 增量变更](../requirements/changes/CR-2026-12-21-us15-report-management.md)，V8 允许本人将 OPEN→WITHDRAWN，记录 withdrawn_at 并清空分派；撤回与管理处理使用同一举报行锁及 OPEN 条件，已撤回不可继续核查或处置。WITHDRAWN／RESOLVED／REJECTED 可设置 reporter_deleted_at，使本人列表和详情不可见，原举报与证据不物理删除；治理查询不能按个人删除标记排除审计资料；按 US-16 新约定，管理列表和详情必须排除 WITHDRAWN，撤回仅后台保留。

公开举报按 target_type＋target_id 聚合，状态优先 OPEN，再为存在成立结果的 RESOLVED，其余 REJECTED。只有 HIDE_CONTENT（成立并隐藏）或 DISMISS（驳回）两种处置；V10 将旧公开 NO_ACTION 归为驳回。请求 reportIds 须与当前全部 OPEN 集合完全一致，否则 REPORT_SET_CHANGED；同一 resolution_audit_id 对应批次的 action＋reason＋完整 reportIds 重试幂等。用户自己删除结案记录不移除管理历史，撤回则完全排除在管理响应之外。

V10 新增 moderation_report.resolution_audit_id FK audit_event 和索引(target_type,target_id,status,id)；system_notification 含 id、recipient_id FK app_user、source_audit_id FK audit_event、target_type、target_id、target_label VARCHAR(120)、title VARCHAR(120)、content VARCHAR(2000)、created_at、read_at 可空；UNIQUE(recipient_id,source_audit_id)，索引(recipient_id,created_at,id)、(recipient_id,read_at)。成立通知与批量状态／审计／内容操作同事务，收件人只能由服务器已核验的作者身份确定，不包含举报者信息。私信直接核查和限制账号已由 [US-17 第一阶段](us17-administration.md)实施，不能通过公开对象接口处理。V13 新增 administration_guard 固定行、私信队列索引及 assignment_reason；system_notification.target_type 增加 MESSAGE。处置自由文本仅在管理员证据响应中出现，全站审计与成立通知使用无证据正文的固定说明。

处置业务效果、report 结束状态、audit 和成立系统消息必须同事务；任何一步失败全部回滚。读取私聊证据同样记录脱敏审计（action=VIEW_REPORT_EVIDENCE、reason=核查私信举报），无须记录正文。拒绝尝试写安全日志（用户/操作/对象摘要/原因），不伪装为成功 audit_event。

处理记录从已有 audit_event 读取 POST／COMMENT 的处置动作，按对象当前板块授权；包含直接操作与举报处置，排除私信和证据读取事件。RESTORE 仅将 HIDDEN 改为 VISIBLE，DELETED 不恢复。账号→板块→父帖→评论→最新可见性审计锁内校验 expectedHideAuditId、板块启用与父帖可见；成功同事务追加 RESTORE 审计，失败回滚。复用原表及索引，无迁移，不修改举报结论与原通知。

## 7. 锁顺序与跨模块事务

历史兼容：V10 之前举报处置的 audit_event.target_type 为 REPORT、target_id 为举报编号。处理记录与最新可见性审计查询同时识别旧引用和新版 POST／COMMENT 引用；由 moderation_report 的原对象定位当前内容及板块。保留原审计和旧 resolution_audit_id 空值，无数据回写／迁移；NO_ACTION 仅用于历史展示，不改变内容隐藏状态，也不能成为恢复操作的版本依据。

统一顺序：administration_guard（仅角色或限制变更）→ 涉及的 app_user 按 ID 升序 → entitlement → order → forum_board 按 ID → forum_post → forum_comment → chat_conversation → read_position → report → 审计/outbox 插入。不涉及的节点跳过。治理可先无锁读取目标 ID 以确定锁集，获取锁后重新验证对象归属、权限和状态。报告处理在开始时就知道是否需要 administration_guard，不要锁 report 后反向获取用户锁。

AccountPolicy 提供 lockUsers(Set<Long> ids): Map<Long,UserBasic>（必须在事务中调用），按升序锁 app_user 并返回最新状态，由调用方按操作决定是否允许受限目标；不让其他模块直接操作用户 Mapper。单会话的发送/拉黑在用户锁下串行；公开读不需要锁，最终写均重查。

死锁或瞬时失败回滚后有限重试（最多 3 次），幂等键保留；耗尽返回 500，不把失败伪装成成功。外部网络调用在数据库事务外，只有已核验的结果进入写事务。

## 8. 联调数据

dev/test 的普通身份沿用 1001—1004，不把开发身份当组员账号。后续各模块按验收清单准备普通用户 A/B/C、有效/过期 VIP、板块 X/Y 版主、两个管理员和受限账号；用独立测试库/fixture 构建，不往 prod 迁移插入演示身份。mock subject 使用明确 test 命名空间，不能与真实 QQ/微信应用标识混用。

## 9. ER 视图与范式说明

[业务 ER 图](../../models/design/README.md)分为账号、论坛、私聊、有向拉黑、会员、治理和举报对象七张图；[技术辅助数据附录](../design/database-support-tables.md)另有认证／并发控制与私聊投递两张辅助视图。正文涉及 20 张业务表，附录补全六张技术表，合计 26 张表、36 条由外键支撑的关系；SQL 快照保留完整字段和数据库约束。

ER 基数描述业务有效状态，SQL 和应用共同保证。会话创建事务为两位成员各建一条已读记录，所以会话—已读位置为 1:2；举报创建事务保证至少一份证据，所以举报—证据为 1:1..*。脚本分别校验这些业务约束和 SQL 的引用／唯一约束，不强制将它们简化为数据库允许的 0..*。

实线关系具有 SQL 外键支撑。举报的 target_type＋target_id 与帖子／评论／消息的关系以三条虚线加 XOR 表达，由应用保证恰选一类中的一个对象；私聊 target_id 是证据消息中的锚点。授权上下文与浏览器会话也存在应用绑定，图中以虚线说明摘要校验。审计多态对象和连接票据的会话绑定在各自说明中明确，由对应服务核验；不据此宣称 SQL 存在外键。

V1 至 V6 标明创建迁移，DESIGN 表示目标表／字段；蓝色仅强调中心实体。同名框是同一实体的角色或跨图引用。administration_guard 作为技术互斥行独立存在，不能据此增加管理员业务实体。

### 9.1 规范化基础

- 第一范式：身份渠道、消息、交易、授权分别成行，不把用户列表、权限列表或消息列表拼进一个字段。证据 snapshot 和 outbox.payload 是有固定结构的历史／事件快照，业务查询与授权使用独立的关系字段。
- 第二范式：复合主键表 user_board_role、chat_block、chat_read_position、SPRING_SESSION_ATTRIBUTES 的关系属性依赖完整主键。例如已读位置同时取决于会话和用户，不能只归到用户或会话其中之一。
- 第三范式：板块名称保留在 forum_board，当前套餐描述保留在 membership_plan，装扮目录保留在 membership_decoration；引用方存标识，不复制可变的当前描述。账号、身份、会话与权益分开维护，避免以角色字符串混合管理范围和会员期限。

本设计保留少量历史快照和派生信息，因此不作“所有字段完全无冗余”的笼统声明。跨表复制、历史快照和聚合值应分别分析，不能仅凭字段在两表出现就判定违反第三范式。下表明确每项冗余的语义与维护规则。

### 9.2 历史事实与受控冗余

| 项目 | 保留理由 | 一致维护规则 |
| --- | --- | --- |
| membership_order 的套餐名称、价格、币种与时长 | 表示该订单成立时的交易事实，依赖订单而非当前套餐版本 | 下单生成后不随套餐更新；支付和发放均核对订单快照 |
| membership_grant 的用户、时长和新旧期限 | 保留单次发放的审计事实 | 以 order_id 唯一；user_id 与购买人一致、时长与快照一致，在同一发放事务核对 |
| membership_entitlement.expires_at 与订单发放结果 | 保存当前权益聚合结果，供高频展示 | 用户锁下与 grant、订单状态一起更新；判断有效性使用统一时钟，不另存 VIP 标志 |
| chat_conversation.last_sequence | 为同一会话分配已提交消息顺序 | 会话行锁下递增，与消息和 outbox 同事务；回滚不留下已提交序号缺口 |
| moderation_report 的 target_author_id、board_id | 支持权限过滤、处理队列及目标定位，属于有意保留的派生信息 | 从可信业务对象取得；帖子迁移板块时同事务更新相关举报范围；处置前再次校验 |
| moderation_evidence.snapshot | 保留举报提交时的最小证据，原内容被修改／删除后仍可处置 | 创建后不以当前正文覆盖；读取遵守证据授权，不扩展到完整私聊 |
| chat_outbox.payload | 保存事务提交时待投递的事件 | 与业务同事务写入；允许重投递，客户端去重；历史恢复以消息表为准 |
| app_user.avatar_url 与 user_avatar.version | 保存对外展示地址，支持第三方初始头像和本站头像 | 本站上传时同事务更新图片、版本和地址；再次登录不覆盖；旧本站版本返回 404 |

### 9.3 实际迁移与目标关系

V1～V8 共创建 17 张表：V1～V4 创建 SPRING_SESSION、SPRING_SESSION_ATTRIBUTES、app_user、forum_board、membership_decoration、membership_entitlement、user_avatar；[V5 私聊迁移](../../backend/src/main/resources/db/migration/V5__reliable_chat.sql)新增 chat_conversation、chat_message、chat_read_position、chat_block、chat_socket_ticket、chat_outbox；[V6 论坛迁移](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)新增 forum_post、forum_comment，帖子 body 为 MEDIUMTEXT，评论 body 为 TEXT。[V7 举报迁移](../../backend/src/main/resources/db/migration/V7__moderation_reports.sql)新增 moderation_report、moderation_evidence；[V8](../../backend/src/main/resources/db/migration/V8__report_withdrawal.sql)增加撤回与个人删除字段，不新增实体。

[V9](../../backend/src/main/resources/db/migration/V9__board_moderation.sql) 增加 app_user.administrator、user_board_role 和 audit_event。[V10](../../backend/src/main/resources/db/migration/V10__report_groups_and_notifications.sql) 增加举报处理关联及 system_notification。[V11](../../backend/src/main/resources/db/migration/V11__membership_plans_and_orders.sql) 增加 membership_plan 与 membership_order。演示套餐来自独立的 [dev/test 脚本](../../backend/src/main/resources/db/dev/R__membership_plans.sql)。[V12](../../backend/src/main/resources/db/migration/V12__membership_renewals.sql) 增加 payment_transaction 与 membership_grant，供 [US-26](us26-vip-renewal.md) 按已核验交易续期。

普通渠道账号在业务上恰有一个 external_identity；开发 fixture 无此映射，因此物理关系允许 0..1。管理员授权在分析层是独立职责，在目标表中由 app_user.administrator 表达；会话成员在分析层独立建模，持久层由会话两端与 chat_read_position 共同表达。分析对象到存储结构的转换不改变原用例权限。

本设计由 OpenAI Codex 辅助整理。版本 1.4 将技术辅助数据移入附录，补正会话已读数量、举报证据下界、举报对象三选一和有向拉黑的表达，并在 SVG 中保留业务条件。数据库表和 SQL 设计快照保持不变；可运行 python3 models/design/verify-diagrams.py 核对图与结构。

### US-17 人工会员期限调整

平台管理迁移重编号为 [V13](../../backend/src/main/resources/db/migration/V13__platform_administration.sql)，避免与 main 会员 V11 冲突；[V14](../../backend/src/main/resources/db/migration/V14__membership_adjustment_audit.sql) 为 audit_event 增加 previous_expires_at / new_expires_at（DATETIME(3)，可空），由 ADJUST_MEMBERSHIP_EXPIRY 使用，其他动作置空。人工改期仅复用 membership_entitlement.expires_at/updated_at，保留 selected_decoration_code，与审计同事务。成功交易、历史订单快照及 membership_grant 不变；新支付发放以当前期限继续累加。现行规则见 [会员管理变更](../requirements/changes/CR-2026-12-23-vip-administration.md)，SQL 设计快照与早期图示作为概要设计基线，实施字段以增量迁移为准。


US-17 交互修订：新增 V15__board_deletion.sql，forum_board.deleted_at DATETIME(3) 可空，并约束已删除板块 enabled=FALSE。删除只接受停用板块，保留所有帖子/举报/审计外键，移除 user_board_role 对应范围；管理授权与删除共用 administration_guard，避免并发重新授予已删除板块。旧 assigned_admin_id、assignment_reason 保留历史兼容，不再写入分派操作、不参与授权，API 不返回这两个字段。审计新增的角色/昵称/实际对象分类是查询视图，不回写历史记录。

### US-25 平台内置主页装扮目录

新增 [V16__membership_decorations.sql](../../backend/src/main/resources/db/migration/V16__membership_decorations.sql)，向 V3 创建的 `membership_decoration` 写入四项平台内置静态装扮（`jiading-lake`、`siping-sakura`、`tongji-gold`、`wutong-autumn`，均为 `vip_only=TRUE`，预览路径指向同源静态 SVG），不新增表、不插入测试权益。设置或清除装扮沿用账号 → 权益的锁顺序，非空装扮要求 `now < expires_at` 且目录存在；清除仅更新 `selected_decoration_code=NULL`，不改写 `expires_at`。


## US-17 套餐与管理员查单增量（2026-12-28）

[V17](../../backend/src/main/resources/db/migration/V17__membership_order_admin_index.sql) 仅为 membership_order 增加 (created_at,id) 索引，服务全站订单倒序分页；按购买人查询复用 V11 的 ix_order_buyer。不修改既有迁移、套餐/订单字段或支付历史。套餐维护复用 membership_plan，锁顺序为操作者账号 → 套餐 → 审计，与下单的购买人账号 → 套餐共享锁兼容；多个完整套餐更新按锁序提交。查询购买人昵称通过 UserDirectory 批量读取。规则及验收见 [会员运营说明](us17-membership-operations.md)。


套餐删除增量使用 [V18](../../backend/src/main/resources/db/migration/V18__membership_plan_deletion.sql)：membership_plan 新增 deleted_at（DATETIME(3)，可空）及 ck_membership_plan_deleted_disabled，保证已删除套餐不能处于在售状态。后台删除与更新共用套餐行锁，仅未删除且已下架时设置删除时间；普通及管理列表排除已删除行。套餐实体保留，membership_order 外键与快照、payment_transaction、membership_grant 及已有权益不变。DELETE_MEMBERSHIP_PLAN 与删除同事务，重试不重复写审计。
