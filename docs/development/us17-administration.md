# US-17：平台管理与会员期限调整

日期：2026-12-23。本轮交互变更见 [管理交互调整](../requirements/changes/CR-2026-12-23-us17-workflow.md)。对应 [US-17](../requirements/user-stories.md#us-17)、[OpenAPI](../../contracts/openapi.yaml)及[需求增量](../requirements/changes/CR-2026-12-23-us17-administration.md)。

## 交付范围

本阶段交付管理员账号与角色、账号限制及恢复、私信举报直接核查与处理、板块维护、平台审计及管理员初始化命令。复用 US-16 的公开举报、内容处理历史和恢复展示。

合并 US-22、US-26 后，本轮 VIP 管理按 [会员管理变更](../requirements/changes/CR-2026-12-23-vip-administration.md)交付“按账号调整 VIP 到期时间”。套餐编辑及只读订单查询现已在后续分支补齐，见 [US-17 会员运营](us17-membership-operations.md)。下文按日期保留各阶段验证记录；最终验收按现行需求及增量说明执行。

同一 Vue 工程使用 ManagementLayout；账号、会话、API client 与论坛共用。管理员头像菜单进入 /admin，版主仍只进入 /moderation，不开放平台管理菜单。

| 页面 | 能力 |
| --- | --- |
| /admin/users | 按昵称字面子串搜索；查看 VIP；管理本人及非管理员账号，其他管理员只读 |
| /admin/boards | 创建、原位编辑、排序、停用及启用；删除已停用板块 |
| /admin/message-reports | 私信举报元数据队列；按状态筛选；进入详情直接处理 |
| /admin/message-reports/:reportId | 正常管理员核查选中证据；成立并限制账号，或驳回 |
| /admin/membership/plans | 新增、原位编辑、上架/下架及删除已下架 VIP 套餐 |
| /admin/membership/orders | 全站或指定购买人订单；订单号精确查询；只读详情及分页 |
| /admin/audit | 按操作人角色及昵称、实际对象类型及举报关联查询 |

用户与角色的授权、限制及 VIP 表单在当前账号卡片内展开，取消恢复原卡片；其他管理员的三个操作按钮均禁用。板块编辑和删除同样在原位展开。私信列表只提供详情入口，详情页没有原列表混排。

## 账号与并发保护

角色变更完整替换 administrator 和 moderatedBoardIds，VIP 不属于管理授权。板块必须存在；可维护已停用板块的管理范围。其他管理员的角色、版主范围、账号限制/恢复及 VIP 改期一律返回 409 ADMIN_PEER_PROTECTED（含受限管理员）；私信处置不能绕过账号状态保护。禁止限制本人；禁止撤销或限制最后一个 ACTIVE 管理员。账号受限后拒绝旧 Cookie 的业务读写，恢复后保留历史内容及既有会员权益。

AccountAdministration 由 user 提供，BoardAdministration 由 forum 提供；moderation 的 AdminService 编排事务及审计，不引用其他模块 Mapper。角色／限制操作遵循 administration_guard → 按 ID 升序的账号 → 板块 → 举报 → 审计／通知的锁顺序。写操作与审计同事务；瞬时数据库异常最多尝试三次。

限制账号在事务内发布 AccountRestricted，聊天模块 AFTER_COMMIT 关闭该用户所有现存 WebSocket（4403）。事务失败不关闭连接；建立连接、发送事件及心跳仍检查当前账号状态。角色变更以服务端实时授权为准，前端后续导航刷新权限；401／403 清理无效授权及敏感内容。

GET /admin/users 返回全站 activeAdministratorCount，不受昵称筛选、页码或每页数量影响，仅统计 ACTIVE 管理员。最后一名正常管理员编辑本人授权时，管理员复选框保持勾选且禁用；仍可修改本人的版主范围。页面数据过期时，服务端锁内校验和 409 LAST_ADMIN_PROTECTED 仍阻止取消，前端刷新计数。两名管理员同时自我撤权只能一人成功。

主动撤销本人管理员身份成功后，更新会话权限并 replace 到广场首页，不刷新已无权读取的管理员列表；普通权限拒绝仍显示无权访问。用户、私信举报及审计页统一显示当前页、总页数及总条数（空列表按 1 页展示），查询按钮和输入/选择控件按底部对齐且同高。

## 私信举报

公开队列仍按对象聚合；私信按举报单处理，保留每次举报的选择集。队列只包含编号、目标类型／锚点、作者显示名、状态、时间及处置类型；不返回举报人身份、消息、举报原因或处置理由。

任何正常管理员可直接进入指定私信举报详情，核查后自行处理；取消仅返回列表，不改变状态。不提供分派端点、分派筛选或管理员候选搜索，旧分派数据不影响权限。撤回或管理员授权失效后清空旧证据；两名管理员同时处理同一举报只有一个结案结果，另一方返回 409 REPORT_ALREADY_RESOLVED 并刷新。

证据从 moderation_evidence.snapshot 读取，展示全部选中消息并按 sequence 排序，不调用完整会话接口、不增加上下文。读取证据写脱敏审计，全站审计不复制自由文本证据。

处理方式只有 RESTRICT_ACCOUNT（举报成立，限制被举报账号）和 DISMISS（驳回）。自我限制及最后管理员保护同样适用。成立时，限制账号、举报结案、追加审计和向发送者写一条系统消息在同一事务提交；通知不含举报人身份、原消息、举报原因或自由文本处置理由。账号受限期间不能读系统消息，恢复后可查看。驳回不限制账号、不发送成立通知。

同一处理者以相同 action＋reason 重放已提交结果幂等，不重复通知或重新限制已恢复的账号；不同结果返回 REPORT_ALREADY_RESOLVED。举报撤回和处置竞争同一行锁，只有一种结束操作成功。WITHDRAWN 从全部管理响应排除；举报人删除已结案记录只影响本人列表，不删除后台证据。

## VIP 到期时间管理

管理员在“用户与角色”中为本人及非管理员账号设置到期时间，包括未开通、有效和已过期账号；VIP 独立于账号限制及管理授权，调整期限不恢复受限账号，也不授予管理权限。界面明确显示北京时间，可开通、延长、缩短，或选择“立即终止 VIP”。未设置时间或未填写理由时不能保存。

- GET /admin/users 批量读取 MembershipReader，在每个账号的 membership 字段返回当前权益。PUT /admin/users/{id}/membership 接收 expectedExpiresAt、expiresAt、reason，两个时间字段必须显式提交。expectedExpiresAt 为读取的旧期限，无期限时为 null；expiresAt 为带时区的新绝对期限，null 表示以服务端当前时间立即终止。时间精度最多毫秒，合法范围为 1970—9999 年。
- AdminService 先按 ID 升序锁账号并重新核对管理员权限，再调用 membership 提供的 MembershipAdministration.adjustExpiry；会员模块同样核验权限，并按账号 → 权益顺序锁定，与支付发放兼容。旧期限不一致返回 409 MEMBERSHIP_STATE_CHANGED，前端关闭旧表单、刷新账号并用短暂提示要求重新确认。两名管理员同时改期只能有一个基于旧期限成功；与续费并发时不会静默覆盖已到账的新期限。
- 调整复用 membership_entitlement，不修改 selected_decoration_code。到期后后续查询返回无金名及生效装扮，保存的装扮选择保留；再次设置未来期限可恢复既有选择。已打开的其他浏览器页面以再次请求到的新状态为准，本轮不增加跨会话实时推送。
- 更新和 ADJUST_MEMBERSHIP_EXPIRY 审计同事务，记录操作人、账号、理由、操作时间以及 previousExpiresAt / newExpiresAt。无变化的期限不重复写审计。审计失败则权益回滚；平台审计页以北京时间展示前后期限。
- 人工调整独立于支付。不会生成或修改成功交易、订单快照、历史权益发放记录。之后的新成功订单从 max(调整后期限, 发放时间) 累加；已经发放的旧订单重放不会覆盖人工调整。

验收：以 1005 登录，给普通用户 1001 设置未来期限；刷新该用户 VIP 页与资料，检查期限与金名。管理员依次延长、缩短并立即终止，检查平台审计的前后时间。在两个管理员窗口打开同一用户表单，先保存一个，再保存另一个，应提示期限变化且不覆盖。保存装扮及支付相关回归由 MembershipAdministrationIT 使用隔离数据验证。

## 板块与审计

板块 code 创建后固定；重复代码返回 BOARD_CODE_CONFLICT。停用板块后普通列表、搜索、详情和发布入口遵守论坛既有可见性校验。重新启用仅恢复本来可见的内容，不改变帖子／评论的 HIDDEN 或 DELETED 状态。

审计按 createdAt、id 倒序分页；记录操作者、对象、动作、理由和时间。没有修改或删除审计的业务 API。私信读取／处置审计只保存固定操作说明，私信核查的自由文本保存在受管理员权限保护的举报记录内。

仅停用板块可删除：设置 deleted_at，从管理及用户列表移除，不可重新启用或复用代码。历史帖子、举报和审计保留，同时移除该板块的版主范围。删除及审计共用事务；重复删除幂等。界面要求删除理由并在当前卡片内确认。

审计以 actorRole（ADMINISTRATOR／MODERATOR）、actorName（昵称字面子串）、targetType（USER／BOARD／POST／COMMENT／MESSAGE）、reportRelated（true／false）筛选，分别支持全部并取交集；不提供操作人编号或对象编号输入。角色与昵称使用当前账号信息，兼任者归管理员；已撤销管理授权者仍能在全部及昵称查询中找到。原始 REPORT 引用在查询中解析为实际被举报对象；举报核查/处置与直接隐藏/恢复等操作分别归类，不修改历史审计。

## 数据库与联调

V13__platform_administration.sql 新增 administration_guard 固定互斥行、私信队列索引、assignment_reason；扩展系统消息 target_type 支持 MESSAGE。保留 main 的 V11__membership_plans_and_orders.sql、V12__membership_renewals.sql；V14__membership_adjustment_audit.sql 为审计增加改期前后字段。V15__board_deletion.sql 新增 deleted_at 和已删除板块必须停用的约束；旧分派字段仅保留历史兼容，不参与权限判断。正式迁移不创建管理员。

开发和测试环境的 R__platform_administrators.sql 新增 1005（开发管理员一）、1006（开发管理员二）。1001／1004 保持普通用户，1002／1003 保持原板块版主。开发登录范围扩展为 1001—1006，仍仅在 dev/test 且显式启用时注册；生产不可用。

1. 按 README 启动数据库、dev 后端和前端。后端自动执行 V1—V15，登录页选择“开发管理员一”。
2. 头像菜单进入“管理后台”，查看用户与角色；给普通账号授予某板块版主，另一个浏览器登录该账号确认范围。撤销后直达原管理接口应失败。
3. 创建板块、停用并重新启用；检查普通用户的列表、搜索及详情；原本隐藏内容保持隐藏。
4. 用户一给用户四发送三条消息，用户四只举报其中两条。管理员队列看不到正文，直接进入详情仅显示这两条。
5. 两名管理员均可直接核查；一个处理后另一个提交应得到状态变化提示。分别验证撤回、驳回、成立并限制账号。
6. 成立后发送者旧会话被拒绝、聊天连接关闭；恢复账号后能查看系统通知。管理员审计页不得出现私信正文或举报自由文本。
7. 测试完恢复被限制账号和临时授权。测试账号的角色变更会保存在本地数据库，重启服务不会重置这些变更。

## 首次正式管理员

部署初始化命令仅在不存在正常管理员时可运行，目标必须是通过[邮箱验证码注册](email-auth.md)创建且 ACTIVE 的账号。V19 的 email_credential 只在邮箱验证与建号成功的同一事务中写入；初始化以该凭据确认资格，不再依赖旧 external_identity。开发预置账号没有邮箱凭据，申请过验证码但未完成注册也不具备资格。

先部署包含本修复且已执行 V19 的版本，完成邮箱注册及密码登录，并通过本人 GET /api/v1/auth/me 核对账号 id；由有服务器权限的维护者确认目标。在已配置生产数据库的部署环境执行：

```sh
java -jar backend/target/campus-forum-0.0.1-SNAPSHOT.jar \
  --spring.profiles.active=prod \
  --server.address=127.0.0.1 --server.port=0 \
  --app.admin-bootstrap.enabled=true \
  --app.admin-bootstrap.user-id=已核实的账号编号 \
  --app.admin-bootstrap.operator='实际执行人及初始化原因'
```

Dokploy／Docker 部署可在已核实的 backend 容器内执行下列命令，沿用容器的生产配置。它启动一个临时 JVM，成功后只退出该进程，现有后端继续运行：

```sh
docker exec 已核实的backend容器名 java -jar /app/app.jar \
  --server.address=127.0.0.1 --server.port=0 \
  --app.admin-bootstrap.enabled=true \
  --app.admin-bootstrap.user-id=已核实的账号编号 \
  --app.admin-bootstrap.operator='实际执行人及初始化原因'
```

参数中的账号编号应替换成真实整数。命令锁定同一 administration_guard，授予权限并追加 INITIALIZE_ADMINISTRATOR 审计，成功后退出临时应用；授权与审计同事务，审计失败时权限回滚，可排除故障后重试。同一或不同账号并发初始化只能一方成功；已有正常管理员时再次执行返回 ADMIN_BOOTSTRAP_UNAVAILABLE。受限账号和无邮箱凭据的账号同样被拒绝。后续管理员由已授权管理员在管理工作台授予，不重复使用初始化命令。

完成后刷新当前账号页面，GET /api/v1/auth/permissions 应返回 administrator=true，可进入管理工作台并查看初始化审计；移除最后一位正常管理员仍被保护。不提供公开初始化 HTTP 接口，不将 enabled 开关长期写入部署配置，也不为开发账号人工插入邮箱凭据。

## 验证入口

- AdministrationIT：账号／版主／VIP 越权，实时角色，账号限制恢复，最后管理员并发保护，板块可见性，私信选择集与管理员授权隔离、双管理员并发，撤回，幂等处置，审计／通知故障回滚。
- AdminBootstrapIT：邮箱验证注册→密码登录→首次管理员授权→原会话权限生效；无凭据／受限／已有管理员拒绝，同账号与不同账号并发仅一次授权，审计失败回滚和重试、最后管理员保护。邮件投递使用替身，数据库与认证服务真实执行。
- AdminPages.test.ts：完整证据及纯文本展示，撤回／撤销授权后清空敏感数据，异步旧响应隔离，角色与板块表单。
- administration.spec.ts：真实开发管理员的板块管理／审计及私信举报闭环，包括账号限制时 WebSocket 关闭和恢复后的通知。
- 验证使用独立数据库及临时服务端口，不运行在日常开发数据库。

## 邮箱账号首次管理员修复验证（2026-12-31）

- 原因：main c6dd621 的初始化仍要求 external_identity，但邮箱注册写入 V19 的 email_credential。新增成功路径用例先在旧实现上复现 ADMIN_BOOTSTRAP_UNAVAILABLE，再修正资格检查；保留原有 ACTIVE、已有管理员、互斥锁和审计事务约束。
- 在 backend 使用本地 test-db 的专用库执行：

  ```sh
  TEST_DB_URL='jdbc:mysql://127.0.0.1:3308/campus_forum_admin_bootstrap_test?connectionTimeZone=UTC' \
    ./mvnw --batch-mode -Dit.test=AdminBootstrapIT,AdministrationIT,EmailAuthIT verify
  ```

- 结果：102 项单元测试、46 项集成测试通过，失败／错误／跳过均为 0；其中 [AdminBootstrapIT](../../backend/src/test/java/cn/edu/tongji/campusforum/moderation/AdminBootstrapIT.java) 新增 7 项，AdministrationIT 24 项，EmailAuthIT 15 项。打包成功；JaCoCo 中 DatabaseAccountAdministration.initialize 的 7 行、6 个分支均覆盖，不代表全仓覆盖率。
- 没有新增接口或迁移，沿用 V19；本地专用库从空库完成 V1—V19 迁移。真实 SMTP 投递和生产命令仍由部署负责人验收，以上测试使用邮件替身及真实 MySQL、注册／登录服务和会话；本轮未执行线上授权或前端浏览器测试。

## 第一阶段验证记录（2026-12-23，合并会员功能前）

- 后端：在 backend 执行 `TEST_DB_URL='jdbc:mysql://127.0.0.1:3308/campus_forum_us17_test?connectionTimeZone=UTC' ./mvnw -q -Djava.awt.headless=true verify`，36 项单元测试、186 项集成测试全部通过，无跳过；其中 AdministrationIT 为 16 项。V1—V11 在独立 MySQL 8.4 测试库完成迁移。
- 前端：Node 22.23.1，`pnpm test` 156 项通过；`pnpm typecheck`、`pnpm api:check`、`pnpm format:check` 和 `pnpm build` 通过。
- 浏览器：Chrome、双 worker、无重试，完整 Playwright 套件 37 项通过；临时配置使用前端 5183、后端 8082，数据库为 campus_forum_us17_browser。桌面及 390px 手机截图已检查，无横向溢出，成功提示会消失。
- 回归调整：聊天导航定位兼容未读数；板块断言保留四个初始板块检查并允许管理员新增板块，临时板块排到末尾；账号切换先卸载旧页面，防止清除 Cookie 后的旧会话重定向与新导航竞争。未通过放宽业务权限或重试掩盖失败。
- 本轮未验证真实 QQ／微信身份初始化成功路径；当前 main 缺少真实身份映射，实现已验证拒绝无映射账号及已有管理员时的初始化。正式部署须在真实登录模块接入后补充该验收。

## 已使用旧管理员 V11 的本地数据库

管理员迁移在本分支重编号为 V13，内容不变；main 的会员 V11/V12 保持原名和内容。先在 backend 执行 ./mvnw clean，移除 target/classes 中可能遗留的旧 V11 资源。

新库、尚在 V10 的库或已使用 main 会员 V11/V12 的库可正常向前迁移。如果某个本地库已经记录 V11__platform_administration.sql，重命名文件不会自动改写它的 flyway_schema_history。先备份并核对该库历史与实际表结构；本轮测试使用新建隔离库，没有修改日常开发库。需要保留旧库时不要直接执行 flyway repair、删除历史行或清空 Docker volume；先将其迁移历史与实际结构对齐后再升级。无保留需求的临时联调可改用新数据库名，原库保留。

## 会员管理增量验证（2026-12-23）

- 后端在独立库 campus_forum_us17_vip_test 运行 TEST_DB_URL='jdbc:mysql://127.0.0.1:3308/campus_forum_us17_vip_test?connectionTimeZone=UTC' ./mvnw -q -Djava.awt.headless=true verify：39 项单元测试、212 项集成测试全部通过，无跳过。新增 MembershipAdministrationIT 的 8 项测试覆盖开通／延长／缩短／终止、权限与 CSRF、字段缺失及时间校验、旧期限冲突、审计回滚、管理与装扮独立性、支付历史不变、两个管理员并发及与支付续费并发。
- 迁移：新测试库从空库执行 V1—V14 成功；另一隔离库 campus_forum_us17_vip_browser 先启动至 V12，再升级至 V14，Flyway 确认只新增执行 V13/V14，保留 V11/V12。未修改日常开发数据库或旧分支的测试库历史。
- 前端在 Node 22.23.1 下运行 pnpm test：21 个文件、177 项测试通过。新增 3 项页面测试与 2 项时间转换测试，覆盖北京时间／UTC 换算、毫秒、非法日期、原期限提交、立即终止及冲突刷新。pnpm api:check、pnpm format:check、pnpm build（含类型检查）通过。
- Chrome 浏览器完整套件：双 worker、无重试，42 项全部通过，含新增会员改期与终止闭环。临时前后端端口为 5183/8082，连接独立浏览器库；开发 5173/8080 未使用。已检查桌面及 390px 手机截图，无横向溢出，成功提示自动消失，平台审计显示前后时间。
- 浏览器和数据库测试只使用开发身份、隔离数据及测试构造的可信交易，不代表真实支付渠道已接通。套餐维护与订单查询仍为后续任务；本轮未推送远端或运行 GitHub CI。


## 管理交互修订验证（2026-12-23）

- 后端完整回归：39 项单元测试、216 项集成测试通过，无跳过；AdministrationIT 的 20 项覆盖直接私信处置、双管理员竞争、撤回/撤权、删除限制/保留历史/幂等、审计失败回滚、角色昵称与对象/举报组合筛选。最终将版主范围清理留在 user 模块后，再次执行 AdministrationIT 全部通过。
- 前端：181 项测试通过；类型检查、生产构建、OpenAPI 生成类型一致性和 Prettier 检查通过。编辑表单位置、取消、删除及筛选请求均有组件测试。
- 浏览器：42 项 Chrome 用例通过（2 workers，无重试），覆盖原卡片编辑、停用后删除、审计条件组合、直接核查完整私信证据与处理、VIP 改期；检查了桌面和 390px 截图。
- 数据库：使用独立 campus_forum_us17_refinement_test 与浏览器隔离库，空库迁移至 V15；另使用上一轮 campus_forum_us17_vip_test 验证 V14→V15，仅应用 1 条新增迁移并通过 20 项管理集成测试。原迁移 SQL 未改写，日常开发库未操作。
- 临时环境：后端 8082、前端 5183，APP_PUBLIC_ORIGIN=http://127.0.0.1:5183；本次首次浏览器运行因未设置这一来源导致两条聊天用例失败，修正启动配置后完整复测通过。

## 管理员保护与分页修复验证（2026-12-23）

- 后端：独立库 campus_forum_us17_refinement_test 执行 `./mvnw -q -Djava.awt.headless=true verify`，并在会员测试适配新保护规则后执行 `./mvnw -q -Djava.awt.headless=true -Dit.test=MembershipAdministrationIT verify`。最终报告为 39 项单元测试、221 项集成测试通过，无跳过；覆盖其他管理员（含受限账号）的授权、限制和 VIP 修改被拒绝，全站管理员计数、最后管理员保护、并发交接及自我撤权后的访问控制。
- 前端：`pnpm test` 的 21 个文件、187 项测试通过；类型检查、OpenAPI 生成类型一致性、Prettier 和生产构建通过。覆盖总页数、同行控件对齐、禁用操作、自我撤权不刷新后台列表，以及权限更新后的路由跳转不产生重复会话请求。
- 浏览器：完整 Chrome 套件 43 项通过（2 workers、无重试）；移动端截图检查完善后，单独复测管理员交接用例通过。真实页面验证三个分页总数、控件位置与高度、其他管理员按钮禁用、最后管理员复选框禁用及撤权后返回广场，桌面和 390px 手机页面无横向溢出。
- 使用隔离浏览器库 campus_forum_us17_guard_browser 和临时 8082/5183 端口；测试账号授权在用例结束后恢复。本次不新增迁移，日常开发库未操作。
