# 四人实施与联调约定

本次认证修订：US-01／US-21 按[邮箱认证](email-auth.md)及[变更记录](../requirements/changes/CR-2026-12-31-email-auth.md)实施；User.id、AccountPolicy 与跨模块服务签名不变。

| 项目 | 内容 |
| --- | --- |
| 版本与日期 | 1.4，2026-12-31 |
| 需求依据 | [SRS 1.1](../requirements/software-requirements-specification.md)、[28 条故事](../requirements/user-stories.md)、[场景](../requirements/use-cases-and-scenarios.md) |
| 概要设计 | [HLD-1.1](../design/outline-design-specification.md)，本文维护其模块间接口细节 |
| 范围 | 模块职责、公共服务、权限及联调约定；实施状态见各功能 PR |

## 1. 开发前先读什么

需求含义以 SRS、故事及细化场景共同为准，技术实施按本文、[HTTP 契约](../../contracts/openapi.yaml)、[数据设计](data-design.md)、[外部接入](external-integrations.md)和[验收清单](acceptance-matrix.md)。认证依 CR-2026-12-31 改为邮箱，其他设计细节不改变普通用户交流、可靠私聊、VIP 与独立管理权限的既有范围。

[故事分工](user-story-assignment.md)保留每人 7 条故事。FR/UC 与 US 数字并不总相同，用[故事—接口表](../../contracts/story-coverage.md)定位操作，用用例目录定位规约；远端实际 Issue 编号由组长填写，不将 US-01 当成 GitHub #1。

当前 SRS 1.1 汇编已发布 SRS 1.0 及[后续需求变更](../requirements/changes/)，本次纳入邮箱认证修订。需求编号、接口与模型按各自版本关联；开发契约随功能 PR 更新，不改写已发布需求标签。

## 2. 按功能模块交付

| 负责人 | 页面与代码 | 交付顺序 | 主要依赖 |
| --- | --- | --- | --- |
| 张启政 | auth/user/moderation/notifications；/login、/forgot-password、/account、/users/:userId、/moderation、/notifications、/admin | 邮箱注册、密码登录／找回与资料、实时权限；再举报与治理，US-19 持续进行 | 治理调用 forum 的内容服务、chat 的证据服务、membership 的运营服务 |
| 刘笑云 | forum；/、/posts/new、/posts/:postId、/posts/:postId/edit | 校区、帖子列表/创建/详情 → 评论/作者操作 → 搜索与治理接口接入 | UserDirectory、AccountPolicy、MembershipReader、ChatAccess；作者私聊和举报入口调用相应模块 |
| 周禹佟 | chat；/chat、/chat/:conversationId | 唯一会话/历史 → HTTP 消息与去重 → 推送/重连 → 已读/拉黑 → 负载验收 | AccountPolicy、UserDirectory、MembershipReader；向 moderation 提供受控证据快照 |
| 李灏文 | membership；/vip、/vip/orders/:orderId | 套餐/订单快照 → 渠道适配与一致发放 → 查询补偿 → 到期/装扮 → 管理接口 | AccountPolicy、UserDirectory；为 forum/user 提供统一展示权益 |

以上为路由设计，功能状态以各模块实现说明及 PR 为准。用户页面沿用 AppLayout，版主和管理员工作台沿用 ManagementLayout；两者共用 AuthenticatedLayout、session store、AccountMenu 和公共 api/client，不复制会话或自行保存 token。入口、路由与权限行为见[管理工作台约定](management-workspace.md)。登录页从 /auth/options 读取 devLoginEnabled 与 emailVerificationEnabled；后者控制验证码注册与找回，禁用邮件验证不阻止已有邮箱账号密码登录。从密码框下进入 /forgot-password，成功后撤销旧会话，返回 /login 使用新密码登录。US-02 当前实现及公共读取接口见 [资料编辑交接](us02-profile.md)。受保护路由含管理页面，但服务端始终再次授权。

## 3. 公共对象及调用边界

后端为单个 Spring Boot 应用；下表是 Java 服务能力，不要求增加 HTTP 或微服务。方法名及 DTO 字段是实现约定；放在提供方包的 api 子包，使用不可变 record。跨模块不得 import 另一模块的 Mapper。同步写操作参加调用方事务，不用 REQUIRES_NEW 隔断原子性。

| 服务及提供方 | 签名／返回约定 | 调用者 |
| --- | --- | --- |
| AccountPolicy（user，张启政） | lockUsers(Set<Long> ids): Map<Long,UserBasic>（事务内按ID升序锁行）；requireActive(long userId): void；requireAdministrator(long actorId): void；requireManageableAccount(actorId,targetId): void（账号锁内拒绝修改其他管理员的授权/状态/VIP期限）；requireBoardModerator(long actorId,long boardId): void（管理员也通过） | 全部模块；重新读库，不从前端或持久会话中的旧角色推断 |
| UserDirectory（user，张启政） | get(long id): UserBasic；getBatch(Set<Long> ids): Map<Long,UserBasic>；UserBasic=(id,displayName,avatarUrl,campus,status) | forum/chat/membership；批量查询避免列表 N+1，不包含邮箱凭据或会员 |
| MembershipReader（membership，李灏文） | get(long userId,Instant now): MembershipView；getBatch(Set<Long> ids,Instant now): Map<Long,MembershipView> | user/forum/chat；DTO 字段与 OpenAPI MembershipView 相同；同一次列表共用 now |
| ForumModeration（forum，刘笑云） | snapshotForReport(actorId,ContentRef): PublicEvidence；applyAction(actorId,ContentRef,action,reason): void（HIDE／RESTORE／评论开关）；inspectContent(actorId,ContentRef): ManagedContent（授权范围内当前状态与正文）；PublicEvidence=(targetType,targetId,authorId,boardId,text,createdAt)；locateForReport(actorId,ContentRef): ContentLocation(label,url) | moderation；内部再次验证可访问性/板块范围。ContentRef 仅 POST/COMMENT，评论 snapshot 含选中评论而非整帖评论 |
| ChatAccess（chat，周禹佟） | canOpen(actorId,targetId): boolean；只判定双方状态、自聊及双向拉黑，不创建会话 | forum/user 的私聊入口与 PostPermissions；实际打开/发送再次验证 |
| ChatEvidence（chat，周禹佟） | snapshotReceived(actorId,List<Long> messageIds): MessageEvidence；MessageEvidence=(conversationId,senderId,messages) | moderation；1—20 条，同一发送者/会话，actor 是接收者；只返回所选消息 |
| BoardAdministration（forum，刘笑云） | list(actorId)、create(actorId,BoardCreate)、update(actorId,boardId,BoardUpdate)、delete(actorId,boardId) | moderation 的 admin HTTP 入口；创建/更新返回 BoardAdmin；delete 返回是否首次删除，内部核验管理员 |
| MembershipAdministration（membership，李灏文） | adjustExpiry(actorId,userId,ExpiryUpdate): ExpiryChange；套餐及订单由 MembershipOperations 提供 | moderation 的 admin HTTP 入口；参数/返回与 OpenAPI 对齐；人工改期使用独立审计，不修改交易或发放历史；必须在调用方事务内执行 |
| AccountAdministration（user，张启政） | setRestriction(actorId,targetId,restricted)、replaceRoles(actorId,targetId,RoleUpdate)、removeBoardScope(actorId,boardId)；前者理由由治理编排层校验并与变更同事务写审计 | moderation；执行最后管理员保护与账号状态更新；删除板块时在同一事务清理 user 拥有的版主范围表 |
| ReportScopeUpdater（moderation，张启政） | movePublicContentScope(postId,newBoardId): void；更新该帖及评论已有举报的 board_id | forum 编辑跨板块时在同一事务发布 PostMoved 领域事件，由 moderation 同步监听调用；不直接修改治理表 |
| SystemNotifications（notifications，张启政） | reportUpheld(recipientId,auditId,type,targetId,label,reason): void；调用方先锁作者账号 | moderation；成立消息与处置同事务，source_audit_id 防止重复；仅作者可读 |
| AuditWriter（moderation，张启政） | append(actorId,action,targetType,targetId,reason): Audit（含 id；targetId 为字符串） | 治理编排层在同一事务内调用；不写私聊正文或凭据 |

US-15 已提供 ForumModeration.snapshotForReport 和 ReportScopeUpdater；公开证据新增 createdAt，保留被举报内容的创建时间；locateForReport 查询当前可访问对象的标题／摘要及定位地址。举报生命周期以[撤回与个人删除变更](../requirements/changes/CR-2026-12-21-us15-report-management.md)为准，治理不把个人删除当作删除证据。US-15 在举报人账号锁内拦截本人 OPEN 的重复对象及任意私信证据重叠，返回 REPORT_ALREADY_PENDING，整次失败不写入部分证据；结束状态不阻止新举报。US-16 已实现 ForumModeration.applyAction 与治理队列、公开证据、处置和审计；lockForModeration 先锁当前板块和内容，允许治理在锁举报前固定权限范围。详见 [版主治理实现](us16-moderation.md)，提交举报本身不直接处置内容。

PublicUser 由输出组装层组合 UserBasic 和 MembershipReader，auth/user 核心身份服务不反向依赖 membership；否则 membership→user→membership 会形成依赖环。MembershipReader 缺少记录返回 inactive/null，不得把查询失败伪装成普通会员。公共 auth/me 的原有 User 结构保持，资料和授权分别走新增端点。

MembershipOperations（membership.api）提供 plans/createPlan/updatePlan/deletePlan/orders；moderation.AdminService 编排事务，套餐写入和审计同事务。查询通过 UserDirectory.getBatch 组装当前购买人昵称，不返回支付凭据。

管理 Controller 与事务编排统一放 moderation；实际表由领域模块写。内容所属板块和举报证据从服务端查得，不能信任请求中的板块、作者或被举报人。跨模块事务和锁顺序见数据设计。

## 4. 权限与页面行为

| 对象 | 读取 | 写入／管理 |
| --- | --- | --- |
| 公开帖子、评论、主页 | 正常登录账号；隐藏/删除内容及停用板块不向普通接口返回 | 作者可编辑/删除；版主限板块、管理员全站，通过治理入口处置 |
| 私聊、订单、本人举报 | 只限会话参与者／购买人／举报人，其他人统一 404 | 消息还检查双方账号和双向拉黑；本人订单只可按平台事实改变状态 |
| 私聊举报证据 | 正常管理员（仅访问指定举报的证据）；普通版主不能看 | 举报人只提交自己收到的指定消息；可通过本人举报的 /messages 接口查阅完整选择集，不能读取他人的举报或追加上下文；元数据队列不返回正文 |
| VIP 装扮 | 目录可看，PublicUser 返回实际生效展示 | 非 null 选择要求有效 VIP；到期不取消管理权限 |
| 管理界面 | 实时权限决定入口与板块范围 | 服务端逐次核验；管理员不能限制本人或移除最后一个正常管理员 |

受限账号禁止全部业务读取/写入，包括旧 Cookie；可以退出或重新发起登录，但不能绕过限制。其公开作者资料与其他参与者的历史不删除。支付平台已完成的交易仍应按可信通知处理，受限不吞掉已支付权益。

校区枚举为四平路、嘉定、沪西、沪北；论坛和个人资料共用 /campuses，禁止各页面自行维护中文与代码映射。普通页面转义纯文本，不渲染用户 HTML。VIP 样式由统一组件根据 MembershipView 渲染，不让帖子或客户端颜色字段授予 VIP。

## 5. 四人如何并行

1. 本文与契约评审通过后，张启政先提供 UserDirectory／AccountPolicy 的公共接口和资料模型，协作者按上述签名使用测试替身。论坛、私聊、会员可继续用已有 dev 会话。
2. 业务负责人先提交自己的最小纵向功能：页面、接口、迁移及测试一起交付。契约先于实现存在是允许的；实现后再改对应 x-implementation，避免把全部契约标成完成。
3. 共享路由、client 和 schema.d.ts 由相关负责人修改，组长协调合并顺序。模块内部 page/services 不抢占他人的目录。会员展示及治理接口可先在测试中注入明确的 DTO 替身，prod 不用伪造的授权或支付结果。
4. 迁移编号在合并前领取当前最大版本+1，不预留分散版本、不改 V1/V2。别人先合入时仅对本分支未执行于共享环境的脚本重新编号并从空库验证。
5. 前后端完成后按验收清单联调；完整故事关闭需要原始 G/W/T 与跨模块验收全部通过，部分工作使用 Refs。

## 6. 本轮设计决定与版本边界

本轮补充了字段上限、校区代码、消息游标、支付模式、30 分钟订单期限、固定日时长、举报状态及管理员保护等实施细节。它们是各模块共同遵循的设计约定，具体实现由代码和测试记录确认。要改变这些值，统一修改契约、数据设计和测试，不让不同模块采取不同默认值。

本文件和配套契约由 OpenAI Codex 辅助编写；功能实施与验收由相应 PR 留证。历史版本 1.3 关联第 6 课课后 HLD-1.0 与设计评审单；版本 1.4 配套 HLD-1.1，同步邮箱认证，公共服务签名保持，见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。2027-01-02 校订找回密码的页面路由及重置后行为。

US-02 头像范围以 [2026-12-11 变更记录](../requirements/changes/CR-2026-12-11-us02-avatar.md)为准；应用中的头像统一使用 UserAvatar，头像地址不能作为认证凭据。

US-16 按[合并举报与通知变更](../requirements/changes/CR-2026-12-21-us16-report-groups.md)更新：公开队列按对象合并，WITHDRAWN 不向管理接口返回；批量处置要求精确 reportIds 集合，成立时同事务写入作者系统消息。

公开内容处理记录与恢复按[2026-12-22 变更](../requirements/changes/CR-2026-12-22-us16-content-history.md)实施：ForumModeration 核验恢复条件，moderation 校验 expectedHideAuditId 并同事务追加审计；旧审计与举报结论不删除。

US-17 第一阶段按 [2026-12-23 变更](../requirements/changes/CR-2026-12-23-us17-administration.md)实施：AccountAdministration、BoardAdministration 已落地；角色／限制统一锁 administration_guard。AccountRestricted 提交后由 chat 关闭连接。私信证据从举报时保存的快照读取，只返回正常管理员；元数据及全局审计不包含核查文本。MembershipAdministration 已按 [会员管理变更](../requirements/changes/CR-2026-12-23-vip-administration.md)提供人工改期；与续费共享账号 → 权益锁序，校验旧期限并同事务审计。
