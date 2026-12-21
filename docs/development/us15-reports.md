# US-15 提交举报

对应 [US-15](../requirements/user-stories.md#us-15)、[Issue #15](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/15)、[HTTP 契约](../../contracts/openapi.yaml)及[数据设计](data-design.md)。实现基于 main 的 0543d55，在 feat/us15-submit-report 分支交付。

## 使用与范围

- 帖子详情的「举报帖子」和评论的「举报评论」打开举报表单。公开内容入口沿用服务端 canReport；提交时再次核验内容、父帖及板块的可见性。
- 聊天页点击「举报消息」，勾选本人收到的 1—20 条消息，再点击「举报所选消息」。自己发送的消息不提供勾选框；切换会话清空选择；弹窗冻结本次选择，后续收到的新消息不自动成为证据。
- 填写 1—1000 个 Unicode 码点的原因；不接受纯空白。成功显示举报编号与「待处理」，可进入详情。头像菜单的「我的举报」可分页查询本人记录并刷新状态。
- 提交期间禁止重复点击；网络错误或服务端 500 时提示先查询本人记录确认结果，不自动重发。输入错误保留原因，未认证或受限时更新会话视图。所有原因和正文按纯文本显示。

本故事提供提交和本人查询。US-16／US-17 负责获授权人员的举报队列、证据读取、分派、处置及审计；新举报保存为 OPEN，不能由提交者传入处理状态、处理人或结果。

## 接口与模块

| 接口（统一前缀 /api/v1） | 行为 |
| --- | --- |
| POST /reports | 201 Report；保存可信对象信息及选定证据；需正常会话和 CSRF |
| GET /reports?page=1&size=20 | 200 ReportPage；按 createdAt DESC、id DESC 分页，只包含本人记录 |
| GET /reports/{reportId} | 200 Report；非本人和不存在的编号均返回 404 |

OpenAPI 的这三个操作改为 implemented，请求与响应结构保持原约定；其余治理操作仍为 planned。本人响应不含证据正文、被分派管理员或其他举报人信息。JSON 整数禁止小数截断；显式 null、非整数或重复的消息编号均不能绕过证据校验。

后端 moderation.ReportService 编排事务，AccountPolicy 校验当前账号；forum.ForumReportEvidence 实现 ForumModeration.snapshotForReport，在提供方模块锁定并核验公开对象。公开证据 PublicEvidence 增加 createdAt，保存内容创建时间。私聊复用现有 ChatEvidence.snapshotReceived，验证接收者、同一会话和同一发送者，只返回指定消息。跨模块不导入其他模块的 Mapper。

DatabaseReportScopeUpdater 同步消费现有 PostMoved 事件，在帖子编辑事务内更新该帖及其评论举报的 board_id；写入失败时帖子移动一起回滚。原证据中的板块、正文与时间保留提交时的事实，当前治理范围以举报行的 board_id 为准。

前端入口位于 modules/moderation/ReportButton.vue、MyReportsPage.vue，路由为 /reports 和 /reports/:reportId；共享 api/client 使用由 OpenAPI 生成的 ReportInput、Report、ReportPage 类型及现有 CSRF 请求封装。

## 数据与一致性

[V7__moderation_reports.sql](../../backend/src/main/resources/db/migration/V7__moderation_reports.sql) 新建 moderation_report、moderation_evidence，字段、索引和外键沿用 SQL 设计快照。原迁移不修改；合并前如其他功能已占用 V7，应协调本分支尚未进入共享环境的迁移编号。

公开举报保存一份选中帖子或评论的 JSON 快照，包含作者、创建时间和正文；帖子快照含标题，评论快照不附带整帖评论。私聊一条所选消息对应一份快照，包含消息编号、发送者、会话、序号、时间及正文，不扩展上下文。举报、所有证据在同一事务保存，任何一份证据写入失败都会回滚全部写入。帖子隐藏、删除、编辑后，已保存的快照不随之丢失或改写。

锁顺序为举报人账号 → 板块 → 父帖 → 评论 → 举报及证据写入，公开快照采用加锁后的当前可见状态，避免使用并发隐藏前的旧快照。私聊消息本身不可修改，历史举报资格不因拉黑而消失。

## 验证记录

2026-12-21，本地 Java 21、Node 22.23.1、MySQL 8.4.8：

| 检查 | 实际结果 |
| --- | --- |
| backend 中 ./mvnw --batch-mode verify | 36 项单元测试、122 项集成测试通过，包含新增 2 项举报输入单元测试和 12 项举报集成测试 |
| frontend 中 pnpm api:generate、pnpm api:check、pnpm typecheck | 契约与类型同步，类型检查通过；schema.d.ts 无结构改动 |
| pnpm test | 108 项通过，新增 7 项举报组件测试 |
| pnpm build、pnpm format:check | 通过 |
| PLAYWRIGHT_CHANNEL=chrome pnpm test:e2e --workers=1 --trace=off | 28 项中 27 项首轮通过；既有 US-06 跨账号评论用例出现一次登录导航中断，单独复测通过；新增 2 项举报用例通过 |
| 数据迁移 | 空测试库成功执行 V1—V7；独立临时库先执行到 V6，再升级 V7，原 6 条帖子及额外用户标记保留，新举报表可用 |

浏览器初次执行因本机未安装 Playwright 的 Chromium 未进入用例；随后使用项目配置已支持的 chrome channel。截图检查发现弹窗缺少按需样式，已补入 dialog 样式并增加固定遮罩与手机宽度断言。桌面和手机截图用于核对列表、消息选择及弹窗；测试截图与 HTML 报告为生成物，不提交 Git。

JaCoCo 当前全部后端行覆盖率 97.7%、分支覆盖率 85.9%；moderation 包行覆盖率 100%（94/94）、分支覆盖率 92.4%（61/66）；公开证据服务行覆盖率 95.7%、分支覆盖率 75%。覆盖率统计实际 Java 代码，不代表尚未实现的治理故事已验收。报告位于 backend/target/site/jacoco/index.html。

关键场景包括：匿名与 CSRF 拒绝、旧会话账号受限、非法编号与未知字段、非本人举报不可读、分页稳定排序、隐藏／删除／停用板块拒绝、仅保存选定私聊消息、自己发送／非接收者／混合会话消息拒绝、拉黑后仍可举报收到的消息、公开内容修改后快照保留、第二份消息证据失败回滚第一份、移动板块范围同步及失败整体回滚。前端覆盖空白与表情长度、重复点击、响应丢失、不可见对象、查询失败清除旧记录和路由请求乱序。

## 手工验收

1. 按仓库 README 启动数据库、后端 dev 和前端；Flyway 自动执行 V7，使用开发账号登录。
2. 打开另一账号的帖子，分别举报帖子和评论，填写原因，核对成功编号与状态；在「我的举报」刷新并查看详情。
3. 两个浏览器会话使用不同账号互发消息。接收者选择部分收到的消息举报，核对选择数量；切换会话后选择应清空，自己的消息不能勾选。
4. 换另一账号直接访问前一步的 /reports/:reportId，确认不可读取。用浏览器开发者工具核对请求未包含客户端伪造的作者、板块、状态或处理人。

本功能由 OpenAI Codex 辅助实现代码、迁移、契约状态和测试。人工评审应重点核对私聊证据范围、权限和失败回滚，并按上述步骤操作界面；自动验证不替代成员评审。
