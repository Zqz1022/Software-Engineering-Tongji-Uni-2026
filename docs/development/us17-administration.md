# US-17：平台管理第一阶段

日期：2026-12-23。对应 [US-17](../requirements/user-stories.md#us-17)、[OpenAPI](../../contracts/openapi.yaml)及[需求增量](../requirements/changes/CR-2026-12-23-us17-administration.md)。

## 交付范围

本阶段交付管理员账号与角色、账号限制及恢复、私信举报分派与处理、板块维护、平台审计及管理员初始化命令。复用 US-16 的公开举报、内容处理历史和恢复展示。

VIP 套餐和订单管理属于第二阶段，当前 main 尚无套餐／订单业务服务。相关管理端操作继续标记 planned，导航不调用未实现接口。US-17 使用 Refs，待 MembershipAdministration 接入并验收历史订单快照不变后再关闭整个故事。

同一 Vue 工程使用 ManagementLayout；账号、会话、API client 与论坛共用。管理员头像菜单进入 /admin，版主仍只进入 /moderation，不开放平台管理菜单。

| 页面 | 能力 |
| --- | --- |
| /admin/users | 按昵称字面子串搜索；管理授权；限制和恢复账号 |
| /admin/boards | 创建、编辑、排序、停用及启用板块 |
| /admin/message-reports | 私信举报元数据队列；状态及分派筛选；分派、转派或撤销分派 |
| /admin/message-reports/:reportId | 获分派管理员核查选中证据；成立并限制账号，或驳回 |
| /admin/audit | 按操作者、对象查询全站治理审计 |

## 账号与并发保护

角色变更完整替换 administrator 和 moderatedBoardIds，VIP 不属于管理授权。板块必须存在；可维护已停用板块的管理范围。禁止限制本人；禁止撤销或限制最后一个 ACTIVE 管理员。账号受限后拒绝旧 Cookie 的业务读写，恢复后保留历史内容及既有会员权益。

AccountAdministration 由 user 提供，BoardAdministration 由 forum 提供；moderation 的 AdminService 编排事务及审计，不引用其他模块 Mapper。角色／限制操作遵循 administration_guard → 按 ID 升序的账号 → 板块 → 举报 → 审计／通知的锁顺序。写操作与审计同事务；瞬时数据库异常最多尝试三次。

限制账号在事务内发布 AccountRestricted，聊天模块 AFTER_COMMIT 关闭该用户所有现存 WebSocket（4403）。事务失败不关闭连接；建立连接、发送事件及心跳仍检查当前账号状态。角色变更以服务端实时授权为准，前端后续导航刷新权限；401／403 清理无效授权及敏感内容。

## 私信举报

公开队列仍按对象聚合；私信按举报单处理，保留每次举报的选择集。队列只包含编号、目标类型／锚点、作者显示名、状态、时间、分派管理员及处置类型；不返回举报人身份、消息、举报原因、分派理由或处置理由。

任何正常管理员可将 OPEN 的私信举报分派给正常管理员，包括本人；adminUserId=null 为撤销分派，必须显式提交该字段并填写理由。转派后原管理员的证据读取与处置请求被拒绝。只有当前获分派且仍具正常管理员身份者能读证据；前端遇到撤回或分派失效时清空旧证据。

证据从 moderation_evidence.snapshot 读取，展示全部选中消息并按 sequence 排序，不调用完整会话接口、不增加上下文。读取证据写脱敏审计。分派理由保存在 assignment_reason，只有获分派者可读；全站审计记录分派操作及目标管理员，不复制自由文本证据。

处理方式只有 RESTRICT_ACCOUNT（举报成立，限制被举报账号）和 DISMISS（驳回）。自我限制及最后管理员保护同样适用。成立时，限制账号、举报结案、追加审计和向发送者写一条系统消息在同一事务提交；通知不含举报人身份、原消息、举报原因或自由文本处置理由。账号受限期间不能读系统消息，恢复后可查看。驳回不限制账号、不发送成立通知。

同一处理者以相同 action＋reason 重放已提交结果幂等，不重复通知或重新限制已恢复的账号；不同结果返回 REPORT_ALREADY_RESOLVED。举报撤回和处置竞争同一行锁，只有一种结束操作成功。WITHDRAWN 从全部管理响应排除；举报人删除已结案记录只影响本人列表，不删除后台证据。

## 板块与审计

板块 code 创建后固定；重复代码返回 BOARD_CODE_CONFLICT。停用板块后普通列表、搜索、详情和发布入口遵守论坛既有可见性校验。重新启用仅恢复本来可见的内容，不改变帖子／评论的 HIDDEN 或 DELETED 状态。

审计按 createdAt、id 倒序分页；记录操作者、对象、动作、理由和时间。没有修改或删除审计的业务 API。私信读取／分派／处置审计只保存固定操作说明，私信核查的自由文本保存在受分派权限保护的举报记录内。

## 数据库与联调

V11__platform_administration.sql 新增 administration_guard 固定互斥行、私信队列索引、assignment_reason；扩展系统消息 target_type 支持 MESSAGE。不修改 V1—V10，也不在正式迁移创建管理员。

开发和测试环境的 R__platform_administrators.sql 新增 1005（开发管理员一）、1006（开发管理员二）。1001／1004 保持普通用户，1002／1003 保持原板块版主。开发登录范围扩展为 1001—1006，仍仅在 dev/test 且显式启用时注册；生产不可用。

1. 按 README 启动数据库、dev 后端和前端。后端自动执行 V11，登录页选择“开发管理员一”。
2. 头像菜单进入“管理后台”，查看用户与角色；给普通账号授予某板块版主，另一个浏览器登录该账号确认范围。撤销后直达原管理接口应失败。
3. 创建板块、停用并重新启用；检查普通用户的列表、搜索及详情；原本隐藏内容保持隐藏。
4. 用户一给用户四发送三条消息，用户四只举报其中两条。管理员队列看不到正文，分派给自己后详情仅显示这两条。
5. 转派给管理员二，管理员一刷新证据应被拒绝；管理员二可核查。分别验证撤回、驳回、成立并限制账号。
6. 成立后发送者旧会话被拒绝、聊天连接关闭；恢复账号后能查看系统通知。管理员审计页不得出现私信正文或举报自由文本。
7. 测试完恢复被限制账号和临时授权。测试账号的角色变更会保存在本地数据库，重启服务不会重置这些变更。

## 首次正式管理员

部署初始化命令仅在不存在正常管理员时可运行，目标必须为真实 QQ／微信渠道已创建且 ACTIVE 的账号。当前 main 尚未提供真实身份映射迁移时命令明确拒绝，不能用开发账号冒充真实初始化。

在已配置生产数据库和真实身份映射的部署环境执行：

```sh
java -jar backend/target/campus-forum-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=prod \
  --server.address=127.0.0.1 --server.port=0 \
  --app.admin-bootstrap.enabled=true \
  --app.admin-bootstrap.user-id=已核实的账号编号 \
  --app.admin-bootstrap.operator='实际执行人及初始化原因'
```

参数中的账号编号应替换成真实整数。命令锁定同一 administration_guard，授予权限并追加 INITIALIZE_ADMINISTRATOR 审计，成功后退出临时应用。不提供公开初始化 HTTP 接口，不将 enabled 开关长期写入部署配置。

## 验证入口

- AdministrationIT：账号／版主／VIP 越权，实时角色，账号限制恢复，最后管理员并发保护，板块可见性，私信选择集与分派隔离，撤回，幂等处置，审计／通知故障回滚。
- AdminPages.test.ts：完整证据及纯文本展示，撤回／转派后清空敏感数据，异步旧响应隔离，角色与板块表单。
- administration.spec.ts：真实开发管理员的板块管理／审计及私信举报闭环，包括账号限制时 WebSocket 关闭和恢复后的通知。
- 验证使用独立数据库及临时服务端口，不运行在日常开发数据库。

## 验证记录（2026-12-23）

- 后端：在 backend 执行 `TEST_DB_URL='jdbc:mysql://127.0.0.1:3308/campus_forum_us17_test?connectionTimeZone=UTC' ./mvnw -q -Djava.awt.headless=true verify`，36 项单元测试、186 项集成测试全部通过，无跳过；其中 AdministrationIT 为 16 项。V1—V11 在独立 MySQL 8.4 测试库完成迁移。
- 前端：Node 22.23.1，`pnpm test` 156 项通过；`pnpm typecheck`、`pnpm api:check`、`pnpm format:check` 和 `pnpm build` 通过。
- 浏览器：Chrome、双 worker、无重试，完整 Playwright 套件 37 项通过；临时配置使用前端 5183、后端 8082，数据库为 campus_forum_us17_browser。桌面及 390px 手机截图已检查，无横向溢出，成功提示会消失。
- 回归调整：聊天导航定位兼容未读数；板块断言保留四个初始板块检查并允许管理员新增板块，临时板块排到末尾；账号切换先卸载旧页面，防止清除 Cookie 后的旧会话重定向与新导航竞争。未通过放宽业务权限或重试掩盖失败。
- 本轮未验证真实 QQ／微信身份初始化成功路径；当前 main 缺少真实身份映射，实现已验证拒绝无映射账号及已有管理员时的初始化。正式部署须在真实登录模块接入后补充该验收。
