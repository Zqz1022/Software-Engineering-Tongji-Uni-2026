# US-15 提交举报

对应 [US-15](../requirements/user-stories.md#us-15)、[Issue #15](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/15)、[HTTP 契约](../../contracts/openapi.yaml)及[数据设计](data-design.md)。实现基于 main 的 0543d55，在 feat/us15-submit-report 分支交付。

## 使用与范围

- 帖子详情的「举报帖子」和评论的「举报评论」打开举报表单。公开内容入口沿用服务端 canReport；提交时再次核验内容、父帖及板块的可见性。
- 聊天页点击「举报消息」，勾选本人收到的 1—20 条消息，再点击「举报所选消息」。自己发送的消息不提供勾选框；切换会话清空选择；弹窗冻结本次选择，后续收到的新消息不自动成为证据。
- 填写 1—1000 个 Unicode 码点的原因；不接受纯空白。成功显示已提交提示与「待处理」，界面隐藏全站编号，可进入详情。头像菜单的「我的举报」可分页查询本人记录并刷新状态。
- 提交期间禁止重复点击；网络错误或服务端 500 时提示先查询本人记录确认结果，不自动重发。输入错误保留原因，未认证或受限时更新会话视图。所有原因和正文按纯文本显示。

本故事提供提交和本人查询。US-16／US-17 负责获授权人员的举报队列、证据读取、分派、处置及审计；新举报保存为 OPEN，不能由提交者传入处理状态、处理人或结果。

## 本人记录管理

依据[2026-12-21 增量变更](../requirements/changes/CR-2026-12-21-us15-report-management.md)，头像菜单使用举报图标。列表和详情的标题统一为「对<被举报用户名>的<帖子／评论／私信>的举报」，名字由服务端可信作者身份读取。总览只展示标题、状态和提交时间，整张卡片进入举报详情，不展示内容摘要、举报原因或原内容链接；撤回／删除按钮单独操作。不显示全站 ID。

待处理记录提供「撤回举报」，确认后显示「已撤回」及撤回时间。已撤回、已处理、已驳回提供「删除记录」，确认后从本人的列表和详情移除；原证据和处置结果保留。撤回／删除不能操作他人记录，待处理不能直接删除。撤回与管理员处理竞争时仅一个结束操作成功。

举报详情的「举报对象」保留原内容链接，会进入帖子、评论所在分页及高亮位置。私信对象为「<按发送顺序的首条消息摘要>等<数量>条私信」，链接以 reportId 读取已保存的完整选择集，按发送顺序只展示并高亮本次选中的全部消息。非连续、跨越最新 50 条窗口的消息同样可读；刷新保持选择集，提供「返回最新消息」入口，不会把跳过的未选消息标为已读。不可访问的原内容显示明确提示，不暴露隐藏内容或他人会话。

## 接口与模块

| 接口（统一前缀 /api/v1） | 行为 |
| --- | --- |
| POST /reports | 201 Report；保存可信对象信息及选定证据；需正常会话和 CSRF |
| GET /reports?page=1&size=20 | 200 ReportPage；按 createdAt DESC、id DESC 分页，只包含本人记录 |
| GET /reports/{reportId} | 200 Report；非本人、不存在或本人已删除的记录均返回 404 |
| GET /reports/{reportId}/messages | 200 ReportedMessages；本人私信举报的全部所选消息，按 sequence 升序；其他人、非私信或本人已删除记录返回 404 |
| POST /reports/{reportId}/withdrawal | 200 Report；仅本人 OPEN 可撤回，WITHDRAWN 重复请求返回原结果，已结案 409 |
| DELETE /reports/{reportId} | 204；删除本人已结束记录的可见性，待处理 409，重复删除幂等 |

OpenAPI 的这六个操作为 implemented；Report 包含 withdrawnAt、targetAuthorName、targetLabel、targetUrl。列表和详情响应不返回完整私聊证据；本人选定私信通过独立的 ReportedMessages 响应返回 conversationId、senderId、messages（id、sequence、body、createdAt）。服务器从已保存的 moderation_evidence.source_message_id 读取选择集，再用 ChatEvidence 校验接收者权限，不接受客户端追加消息。其余治理操作仍为 planned，不暴露被分派管理员或其他举报人信息。JSON 整数禁止小数截断；显式 null、非整数或重复的消息编号均不能绕过证据校验。

后端 moderation.ReportService 编排事务，AccountPolicy 校验当前账号；forum.ForumReportEvidence 实现 ForumModeration.snapshotForReport，在提供方模块锁定并核验公开对象。公开证据 PublicEvidence 增加 createdAt，保存内容创建时间。私聊复用现有 ChatEvidence.snapshotReceived，验证接收者、同一会话和同一发送者，只返回指定消息。跨模块不导入其他模块的 Mapper。

DatabaseReportScopeUpdater 同步消费现有 PostMoved 事件，在帖子编辑事务内更新该帖及其评论举报的 board_id；写入失败时帖子移动一起回滚。原证据中的板块、正文与时间保留提交时的事实，当前治理范围以举报行的 board_id 为准。

前端入口位于 modules/moderation/ReportButton.vue、MyReportsPage.vue，路由为 /reports 和 /reports/:reportId；共享 api/client 使用由 OpenAPI 生成的 ReportInput、Report、ReportPage 类型及现有 CSRF 请求封装。

## 数据与一致性

[V7__moderation_reports.sql](../../backend/src/main/resources/db/migration/V7__moderation_reports.sql) 新建 moderation_report、moderation_evidence，字段、索引和外键沿用 SQL 设计快照。[V8__report_withdrawal.sql](../../backend/src/main/resources/db/migration/V8__report_withdrawal.sql) 增加 WITHDRAWN、withdrawn_at、reporter_deleted_at。原迁移不修改；合并前如其他功能已占用 V7／V8，应协调本分支尚未进入共享环境的迁移编号。

公开举报保存一份选中帖子或评论的 JSON 快照，包含作者、创建时间和正文；帖子快照含标题，评论快照不附带整帖评论。私聊一条所选消息对应一份快照，包含消息编号、发送者、会话、序号、时间及正文，不扩展上下文。举报、所有证据在同一事务保存，任何一份证据写入失败都会回滚全部写入。帖子隐藏、删除、编辑后，已保存的快照不随之丢失或改写。

锁顺序为举报人账号 → 板块 → 父帖 → 评论 → 举报及证据写入，公开快照采用加锁后的当前可见状态，避免使用并发隐藏前的旧快照。私聊消息本身不可修改，历史举报资格不因拉黑而消失。

## 首版验证记录（ab8c42c）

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

首版 JaCoCo 全部后端行覆盖率 97.7%、分支覆盖率 85.9%；moderation 包行覆盖率 100%（94/94）、分支覆盖率 92.4%（61/66）；公开证据服务行覆盖率 95.7%、分支覆盖率 75%。覆盖率统计实际 Java 代码，不代表尚未实现的治理故事已验收。报告位于 backend/target/site/jacoco/index.html。

关键场景包括：匿名与 CSRF 拒绝、旧会话账号受限、非法编号与未知字段、非本人举报不可读、分页稳定排序、隐藏／删除／停用板块拒绝、仅保存选定私聊消息、自己发送／非接收者／混合会话消息拒绝、拉黑后仍可举报收到的消息、公开内容修改后快照保留、第二份消息证据失败回滚第一份、移动板块范围同步及失败整体回滚。前端覆盖空白与表情长度、重复点击、响应丢失、不可见对象、查询失败清除旧记录和路由请求乱序。

## 举报管理扩展验证（2026-12-21）

后端全量回归共 36 项单元测试、127 项集成测试。首轮新增的动态评论分页用例因测试事务复用了 MyBatis 缓存失败；在 JDBC 修改测试数据后清理会话缓存以模拟下一次 HTTP 请求，17 项举报集成测试及输入单元测试复测通过，其余回归首轮通过。

前端 111 项测试通过，新增撤回后删除、取消操作、处理竞争失败和删除末页记录的交互测试。OpenAPI 生成校验、TypeScript、生产构建及格式检查通过。V8 在已有 V7 测试库上成功迁移，数据库关系核验保持通过。

浏览器在独立 8082／5183 端口验证，避免占用现有开发服务。两项举报端到端用例覆盖菜单图标、隐藏序号、撤回持久化、删除后详情 404、评论分页锚点，以及目标私信之后新增 55 条消息仍能定位原消息和返回最新消息。全量 28 项首轮通过 27 项，一项既有手机评论删除用例出现登录导航中断，单独复测通过。

## 标题与多条私信展示修正验证（2026-12-21）

- 后端 ./mvnw --batch-mode verify：36 项单元测试和 129 项集成测试通过，其中举报集成测试 19 项。通过 TEST_DB_URL 指向独立临时数据库，避免已有浏览器验收数据影响固定数量断言；原开发库和原测试库均保留。
- 前端 pnpm test：115 项通过；pnpm api:check、pnpm typecheck、pnpm build、pnpm format:check 均通过。新增聊天组件测试覆盖完整选择集、已删除或越权后清除旧内容、会话不匹配、非法链接及响应乱序。
- 独立 8082／5183 端口及 Chrome 执行 reports.spec.ts、chat.spec.ts：4 项全部通过。验收中倒序勾选两条中间相隔 55 条未选消息的私信，提交后再发送 55 条新消息；详情仍以最早所选消息及数量展示，进入链接和刷新均仅显示两条被举报消息，返回最新消息正常。
- 浏览器同时核验总览卡片空白区域进入详情、标题含被举报用户名、总览无正文或原内容链接、详情保留帖子／评论链接、撤回与删除继续有效，以及普通聊天、未读同步和拉黑回归。已检查手机截图，生成物不提交 Git。
- 本次无需数据库迁移；既有举报复用原作者身份和已保存的消息选择集。

## 手工验收

1. 按仓库 README 启动数据库、后端 dev 和前端；Flyway 自动执行 V7／V8，使用开发账号登录。
2. 打开另一账号的帖子，分别举报帖子和评论，填写原因，核对成功提示与状态；在「我的举报」刷新并查看详情。
3. 两个浏览器会话使用不同账号互发消息。接收者选择部分收到的消息举报，核对选择数量；切换会话后选择应清空，自己的消息不能勾选。
4. 核对总览没有内容或原位置链接、点击卡片进入详情；详情标题含被举报用户名。在详情点击原内容链接，确认评论定位，以及多条私信按发送顺序完整展示、未选上下文不混入。撤回待处理举报，刷新查看「已撤回」，再删除记录，确认本人列表和详情均不可见。
5. 换另一账号直接访问前一步的 /reports/:reportId，确认不可读取。用浏览器开发者工具核对请求未包含客户端伪造的作者、板块、状态或处理人。

本功能由 OpenAI Codex 辅助实现代码、迁移、契约状态和测试。人工评审应重点核对私聊证据范围、权限和失败回滚，并按上述步骤操作界面；自动验证不替代成员评审。
