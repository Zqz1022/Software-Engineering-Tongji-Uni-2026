# US-16：按对象核查举报与系统消息

## 页面与处理规则

对应 [US-16](../requirements/user-stories.md#us-16)、[需求增量变更](../requirements/changes/CR-2026-12-21-us16-report-groups.md)和 [OpenAPI](../../contracts/openapi.yaml)。

头像菜单「举报管理」进入 `/moderation`。队列以「对象类型＋对象编号」合并，同一帖子或评论只有一张卡片，显示有效举报数量和待处理数量。状态为待处理、举报成立、已驳回；默认查看待处理。只要还有待处理举报，对象状态就是待处理；否则曾有成立结果为举报成立，其余为已驳回。计数、排序、详情原因均排除用户已撤回的举报；全部撤回时对象不再出现，详情返回 404。

卡片进入 `/moderation/reports/:targetType/:targetId`。在「举报原因」处展开各条有效举报的原因、时间、状态及各自提交时的内容快照，不展示举报人身份。不同时间、不同内容版本的证据分别保留。原文隐藏／删除后定位链接不可用，快照仍可查看。本人删除已结案记录不影响治理历史。

处理方式只有「举报成立，隐藏内容」和「驳回举报」。每次填写 1—1000 Unicode 码点理由，统一处理该对象当前全部待处理举报。前端提交已经核查的 reportIds；若他人新增、撤回或处理使集合变化，服务端返回 `409 REPORT_SET_CHANGED`，页面重新加载，要求再次核查。已撤回的原因不会在新响应中返回。

举报成立时，同一批次只给内容作者发送一条系统消息，不按举报人数重复发送。消息说明被处理内容及版主填写的处理理由，不包含举报人身份或举报原因。驳回举报不发送成立通知。消息与内容隐藏、所有举报状态、操作审计一起提交；任一步骤失败整体回滚。

顶部「系统消息」栏目进入 `/notifications`，提供本人消息分页及标记已读。未读数每 30 秒及页面恢复可见时更新；打开系统消息或标记已读后立即刷新计数。退出或切换账号清除旧计数并忽略旧请求结果。

帖子详情的「管理帖子」仍提供隐藏、关闭／开放评论；「管理评论」提供隐藏。这些直接管理操作与举报结案独立，不能代替核查举报。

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
| GET /notifications | 本人系统消息列表，倒序分页 |
| GET /notifications/unread-count | 本人未读数 |
| POST /notifications/{id}/read | 本人消息幂等标记已读，他人消息与不存在均为 404；要求 CSRF |

V9 提供实时角色与 audit_event。V10 新增 moderation_report.resolution_audit_id、对象状态查询索引和 system_notification。每条成立通知以 recipient_id＋source_audit_id 唯一，处置批次对应一条审计；同一批次的 action＋reason＋reportIds 完全相同才视为重试，不重复通知或审计。旧公开 NO_ACTION 结果迁移为 DISMISS／REJECTED，原历史审计保持不变。

锁顺序：涉及的账号按 ID 升序（版主和内容作者）→ 当前板块 → 帖子 → 评论 → 对象下的举报 → 审计和系统消息写入。内容锁与举报提交／移动共用，举报锁与撤回共用；当前读重新核验板块、状态和集合。瞬时失败整体重试至多三次。通知服务通过 notifications/api/SystemNotifications 在同一事务内调用，无公开创建系统消息的接口。

US-17 的私信分派、证据和处置仍为 planned，使用独立的按举报编号接口，本轮不向版主或管理员开放私信数据。HTTP 开发契约以 OpenAPI 中对应操作为准。

## 验证入口

- 后端 ModerationIT：多人同对象合并、POST/COMMENT 区分、过滤撤回、严格集合匹配、统一处置与批次幂等、作者通知与已读权限、跨板块拒绝、证据保留、撤回并发、通知／审计故障回滚。
- 前端 ModerationPage、SystemMessagesPage 与 notifications/store 测试：原因折叠、仅两种处理方式、请求集合、冲突刷新、消息纯文本、已读、切换账号及过期响应隔离。
- 浏览器 moderation.spec.ts：多账号举报合并、撤回信息不可见、统一处置后作者仅一条通知、已读刷新、手机页面；reports.spec.ts 回归 US-15。

常规命令：后端 `./mvnw verify`；前端 `pnpm test`、`pnpm api:check`、`pnpm build`、`pnpm format:check`。启动 dev 后端后执行 `pnpm exec playwright test e2e/moderation.spec.ts e2e/reports.spec.ts`。

2026-12-21 本地验证结果：

- 后端 `./mvnw -q verify`：36 项单元测试、157 项集成测试通过，无失败或跳过；其中 ModerationIT 22 项。使用隔离的 MySQL 测试库。
- 前端 `pnpm test`：15 个测试文件、132 项测试通过；类型检查、OpenAPI 类型一致性、生产构建及格式检查通过。
- Chrome 浏览器联调：上述 US-15／US-16 两个文件共 4 项通过；临时配置使用前端 5183、后端 8082，未占用日常开发端口。手机截图已检查，系统消息导航无换行、举报原因及消息内容可完整阅读。
- 最终后端打包并启动成功，Flyway 校验通过，浏览器流程验证系统消息模块注入与交付。
