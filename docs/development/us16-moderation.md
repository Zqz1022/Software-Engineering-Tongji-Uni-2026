# US-16：按对象核查举报与系统消息

## 页面与处理规则

对应 [US-16](../requirements/user-stories.md#us-16)、[需求增量变更](../requirements/changes/CR-2026-12-21-us16-report-groups.md)和 [OpenAPI](../../contracts/openapi.yaml)。

版主头像菜单「版主工作台」进入 `/moderation`。队列以「对象类型＋对象编号」合并，同一帖子或评论只有一张卡片，显示有效举报数量和待处理数量。状态为待处理、举报成立、已驳回；默认查看待处理。只要还有待处理举报，对象状态就是待处理；否则曾有成立结果为举报成立，其余为已驳回。计数、排序、详情原因均排除用户已撤回的举报；全部撤回时对象不再出现，详情返回 404。

卡片进入 `/moderation/reports/:targetType/:targetId`。在「举报原因」处展开各条有效举报的原因、时间、状态及各自提交时的内容快照，不展示举报人身份。不同时间、不同内容版本的证据分别保留。原文隐藏／删除后定位链接不可用，快照仍可查看。本人删除已结案记录不影响治理历史。

处理方式只有「举报成立，隐藏内容」和「驳回举报」。每次填写 1—1000 Unicode 码点理由，统一处理该对象当前全部待处理举报。前端提交已经核查的 reportIds；若他人新增、撤回或处理使集合变化，服务端返回 `409 REPORT_SET_CHANGED`，页面重新加载，要求再次核查。已撤回的原因不会在新响应中返回。

举报成立时，同一批次只给内容作者发送一条系统消息，不按举报人数重复发送。消息说明被处理内容及版主填写的处理理由，不包含举报人身份或举报原因。驳回举报不发送成立通知。消息与内容隐藏、所有举报状态、操作审计一起提交；任一步骤失败整体回滚。

顶部「系统消息」栏目进入 `/notifications`，提供本人消息分页及标记已读。未读数每 30 秒及页面恢复可见时更新；打开系统消息或标记已读后立即刷新计数。退出或切换账号清除旧计数并忽略旧请求结果。

帖子详情的「管理帖子」仍提供隐藏、关闭／开放评论；「管理评论」提供隐藏。这些直接管理操作与举报结案独立，不能代替核查举报。

工作台的「处理记录」进入 /moderation/actions，读取已有审计，展示直接操作及举报处置的操作人、时间和理由。点击内容进入 /moderation/content/:targetType/:targetId，可以读取授权范围内的当前内容、隐藏状态与分页操作历史。举报详情也提供「查看内容状态与处理记录」入口。

兼容早期以 REPORT／举报编号为对象的审计：读取时通过原举报定位 POST／COMMENT，与新版直接关联内容的审计一起展示，并共同确定最近一次隐藏／恢复。原审计的编号、操作人、时间、理由和存储对象不修改；不依赖旧记录为空的 resolution_audit_id。旧版 NO_ACTION 仅在历史中标为「核查完成，未处置（历史记录）」，不能作为新处置提交。私信审计不会进入公开内容处理记录，内容移动后仍按当前板块授权。

该兼容修正已通过 34 项治理集成测试（含 3 项旧记录回归）、36 项后端单元测试、7 项处理记录前端测试及构建／契约／格式检查。旧帖子与其评论都隐藏时，先恢复帖子，再恢复评论；查询兼容不会自动改变内容状态。

被隐藏的帖子／评论可以填写复核理由并「恢复展示」，成功后新增 RESTORE 记录，原记录保留。已删除内容不能恢复；板块停用或评论父帖不可见时暂不允许恢复。恢复帖子不自动恢复单独隐藏的评论，不改变评论开关或已结案举报状态。依据见[处理记录与恢复变更](../requirements/changes/CR-2026-12-22-us16-content-history.md)。

工作台使用独立 ManagementLayout，保留返回论坛及账号菜单；管理员从 /admin 概览进入同一个公开举报队列。前端路由按实时权限拒绝普通用户访问，后端仍逐次核验范围。结构与后续 US-17 边界见[管理工作台约定](management-workspace.md)。

## 本地联调

后端重启后自动执行 V10；前端刷新获取最新页面。正式迁移不授予开发角色。

| 联调账号 | 授权 |
| --- | --- |
| 用户一（1001） | 普通用户，可作为被举报内容作者 |
| 用户二（1002） | 学习交流版主，也可举报其他板块内容 |
| 用户三（1003） | 课程组队版主 |
| 用户四（1004） | 普通用户，可作为举报人 |

1. 用户一在课程组队发帖，用户二、四分别举报。同一帖子在用户三的队列中只出现一次，展开可看到两条原因和各自证据。
2. 用户二撤回后，刷新管理详情：只剩用户四的原因；若两人均撤回，该对象从管理队列消失。撤回记录和证据只在后台保留，版主接口不返回。
3. 对有待处理举报的内容选择「举报成立，隐藏内容」。所有本批次举报同时结案；举报人在「我的举报」看到同一处理结果；作者在「系统消息」只收到一条通知，可标记已读。
4. 新建另一对象的举报并选择「驳回举报」。内容仍可见，作者不收到成立通知。
5. 版主打开详情后让另一会话新增或撤回举报，再提交原页面，确认提示重新核查，没有部分处理和通知。
6. 用户二尝试查看课程组队治理详情，应被拒绝。帖子移动到学习交流后按新板块核验授权。私信不进入此公开队列。

## 接口、迁移及事务

| 接口 | 当前行为 |
| --- | --- |
| GET /auth/permissions | 实时管理授权，VIP 不产生管理权 |
| GET /moderation/reports | 按对象合并的公开队列，ReportTargetQueue；total 是对象数 |
| GET /moderation/reports/{targetType}/{targetId}/evidence | ReportTargetEvidence：target、定位信息、有效 reports 数组 |
| POST /moderation/reports/{targetType}/{targetId}/resolution | ReportTargetResolution：action、reason、reportIds；返回更新后的整组证据 |
| POST /moderation/content-actions | 直接内容管理，返回 Audit |
| GET /moderation/content-actions | 当前授权板块的公开处理历史；targetType／targetId 同时提供时限定对象；按时间及 ID 倒序分页 |
| GET /moderation/contents/{targetType}/{targetId} | 管理内容详情、canRestore、restoreAuditId 与不能恢复的原因 |
| GET /notifications | 本人系统消息列表，倒序分页 |
| GET /notifications/unread-count | 本人未读数 |
| POST /notifications/{id}/read | 本人消息幂等标记已读，他人消息与不存在均为 404；要求 CSRF |

V9 提供实时角色与 audit_event。V10 新增 moderation_report.resolution_audit_id、对象状态查询索引和 system_notification。每条成立通知以 recipient_id＋source_audit_id 唯一，处置批次对应一条审计；同一批次的 action＋reason＋reportIds 完全相同才视为重试，不重复通知或审计。旧公开 NO_ACTION 结果迁移为 DISMISS／REJECTED，原历史审计保持不变。

锁顺序：涉及的账号按 ID 升序（版主和内容作者）→ 当前板块 → 帖子 → 评论 → 对象下的举报 → 审计和系统消息写入。内容锁与举报提交／移动共用，举报锁与撤回共用；当前读重新核验板块、状态和集合。瞬时失败整体重试至多三次。通知服务通过 notifications/api/SystemNotifications 在同一事务内调用，无公开创建系统消息的接口。

US-16 交付时私信接口为 planned；现已由 [US-17 第一阶段](us17-administration.md)实现独立队列、分派、证据和处置。公开队列仍不返回私信，版主不能读私信证据。HTTP 开发契约以 OpenAPI 中对应操作为准。

RESTORE 仍提交到 content-actions，必须携带详情返回的 expectedHideAuditId（取 restoreAuditId）。锁定账号→当前板块→父帖→评论→最近可见性审计后核验，不能使用旧页面覆盖后续隐藏／恢复；冲突返回 CONTENT_STATE_CHANGED。展示条件与状态写入由 ForumModeration 负责，审计与业务同事务，无新增迁移。原有举报请求的幂等重放只返回结果，不会重新隐藏已恢复内容。

## 验证入口

- 浏览器测试共用隔离库，其他场景可能新增或恢复帖子。广场断言使用本次页面请求的真实响应核对标题、板块、校区和评论数，不假设种子帖始终排第一，也不另发请求比较两个不同时间的列表。
- 开发登录在返回前随会话保存轮换后的 CSRF token，避免聊天初始化与发帖同时首次取 token 时产生重复会话属性或偶发 403；旧 token 仍失效，开发登录的环境限制不变。BootstrapIT 验证登录后持久化、并发取 token 后的写请求校验及旧 token 拒绝。
- 2026-12-22 CI 修复验证：`./mvnw -q verify` 完整通过 36 项单元测试、170 项集成测试；以双 worker、独立数据库和 5183／8082 端口运行完整 Playwright 套件，35 项全部通过，无重试。前端类型、修改文件格式及 diff 检查通过。本次无接口或数据库迁移变更。
- 后端 ModerationIT：多人同对象合并、POST/COMMENT 区分、过滤撤回、严格集合匹配、统一处置与批次幂等、作者通知与已读权限、跨板块拒绝、证据保留、撤回并发、通知／审计故障回滚。
- 前端 ModerationPage、SystemMessagesPage 与 notifications/store 测试：原因折叠、仅两种处理方式、请求集合、冲突刷新、消息纯文本、已读、切换账号及过期响应隔离。
- 浏览器 moderation.spec.ts：多账号举报合并、撤回信息不可见、统一处置后作者仅一条通知、已读刷新、手机页面；reports.spec.ts 回归 US-15。

常规命令：后端 `./mvnw verify`；前端 `pnpm test`、`pnpm api:check`、`pnpm build`、`pnpm format:check`。启动 dev 后端后执行 `pnpm exec playwright test e2e/moderation.spec.ts e2e/reports.spec.ts`。

2026-12-22 处理记录／恢复展示增量验证：完整后端 verify 通过 36 项单元测试与 166 项集成测试；前端 149 项测试、构建、类型与契约一致性检查通过。ModerationIT 覆盖直接操作历史、帖子／评论恢复、跨板块与管理员范围、旧隐藏版本、并发恢复、父帖与删除约束、审计失败回滚和不改写原举报结论。Chrome 运行 content-actions、moderation、management 三个 spec，共 7 个场景通过；使用独立测试库及 5183／8082 端口，手机截图核验完成。重启后端、刷新前端即可体验本增量，数据库结构不变。

2026-12-21 本地验证结果：

- 后端 `./mvnw -q verify`：36 项单元测试、157 项集成测试通过，无失败或跳过；其中 ModerationIT 22 项。使用隔离的 MySQL 测试库。
- 前端 `pnpm test`：15 个测试文件、132 项测试通过；类型检查、OpenAPI 类型一致性、生产构建及格式检查通过。
- Chrome 浏览器联调：上述 US-15／US-16 两个文件共 4 项通过；临时配置使用前端 5183、后端 8082，未占用日常开发端口。手机截图已检查，系统消息导航无换行、举报原因及消息内容可完整阅读。
- 最终后端打包并启动成功，Flyway 校验通过，浏览器流程验证系统消息模块注入与交付。
