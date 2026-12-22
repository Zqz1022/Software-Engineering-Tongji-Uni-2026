# US-05 查看帖子详情

刘笑云负责 [Issue #21](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/21)，对应 [US-05](../requirements/user-stories.md#us-05)、[FR-05](../requirements/software-requirements-specification.md#fr-05-查看帖子详情) 和 [UC-05](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-05` 沿用 [US-04](us04-publish.md) 的详情路由和 [V6 表结构](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)，无新增迁移。

## 手动验收

按[开发指南](README.md)启动数据库、dev 后端和前端，使用带有[示例数据](../../backend/src/main/resources/db/dev/R__forum_posts.sql)的独立环境。

1. 用开发用户三登录，从课程组队打开“软件工程课程设计，找一位前端伙伴”。核对标题、全文、楼主、板块、嘉定校区和北京时间。点击“2 条评论”，查看两条公开评论，第二条带有楼主标记。刷新后内容保持。
2. 点击帖子下方的“私聊”，记录会话地址。重新打开该帖，点击楼主评论中的昵称，在个人主页发起私聊，确认进入同一会话。拉黑对方后刷新帖子，私聊入口应禁用，已有公开评论仍可读。检查后解除拉黑。
3. 用同一账号打开自己的 `/posts/2`，确认不能自聊。访问 `/posts/2?boardId=1&page=3&commentPage=999`，点击“回到第一页”恢复评论。“返回广场”保留板块和广场页码。打开 `/posts/3` 检查无评论状态。
4. 访问 `/posts/999999`，确认提示不可见且无内容。退出后直接访问详情应回到登录页。评论请求若返回 401、账号受限或父帖不可见，页面移除原帖与评论。普通网络故障只在评论区提示重试。

## 接口与分工

- [论坛 API](../../contracts/api-reference.md#论坛) 的 `getPost` 返回正文和权限提示。`listComments` 对应 `GET /api/v1/posts/{postId}/comments`，前端将独立的 `commentPage` 转为接口的 `page`。默认第 1 页，每页 20 条，最大 100 条。按发布时间、评论 ID 升序，超出尾页返回空数组。
- 每次请求校验会话和账号。服务端在只读事务内先检查启用板块与可见父帖，并按详情页相同条件统计公开评论。不可访问的父帖统一返回 404，不暴露评论或数量。每页批量读取公开作者资料和同一时刻的会员权益。
- 详情页根据账号状态、`commentsEnabled` 和 `canComment` 显示评论区入口或关闭提示。已有公开评论保持可读。发表评论及写入授权属于 US-06。评论的 canDelete、canReport 由服务端给出；删除已由 US-08 接入，举报已由 [US-15](us15-reports.md) 接入。
- 楼主私聊复用 [ChatAccess 和 StartChatButton](chat.md)，按 `canChatWithAuthor` 控制，打开会话时私聊服务再次校验。共享按钮增加 `sessionError` 事件，详情页在登录失效或发起者账号受限时清除内容。评论作者通过个人主页进入私聊。帖子与评论共用头像和金色昵称展示，使用服务端返回的 `membership.goldName`。会员充值及装扮单独验收。

## 自动化验证

- 在 `backend/` 运行 `.\mvnw.cmd verify`。分页参数见 `PostQueryTest`。在独立 MySQL 库中，`PostListIT` 覆盖同时间排序、跨帖隔离、关闭评论、不可见内容、会话和会员字段。`PostCreateIT` 验证详情可见性与权限。
- 在 `frontend/` 运行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test`、`pnpm build`。重点检查 `client.test.ts` 和 `PostEntryPage.test.ts` 的请求路径、文本转义、分页、权限变化、失败重试及迟到响应。
- 用独立数据库启动 dev 后端，在 `frontend/` 运行 `pnpm test:e2e forum.spec.ts -g US-05`。用例真实创建或复用会话，并临时修改开发用户三对用户二的拉黑关系。全量回归用 `pnpm test:e2e`，会修改测试账号资料及私聊记录。

## 2026-12-16 本地验证

Windows，Java 21，Node.js 22.24.0，pnpm 10.32.1，MySQL 8.4.8。采用开发会话。未验证真实第三方登录、远端 CI 和人工评审。

- 前端格式、契约生成及一致性、类型检查和生产构建通过。`pnpm test --maxWorkers=2` 通过 57 项。
- 后端通过 31 项单元测试、77 项 MySQL 集成测试并完成打包。使用下方命令单独记录 JaCoCo 执行数据，`cn.edu.tongji.campusforum.forum` 包覆盖 157/157 行、96/100 个分支。
- 浏览器测试使用临时 MySQL 库（3315）从空库迁移至 V6，前端代理至 dev 后端（8085）。`pnpm test:e2e --workers=1 --trace=off forum.spec.ts -g US-05 --repeat-each=2` 连续两轮共 8 项通过。跨页用例将请求的 `size` 设为 1，让两条样例评论分两页返回，未模拟响应。
- 首轮浏览器检查和定向复测分别发现用例在路由切换完成前刷新或读取旧列表。补充详情页标题、页码和评论内容断言后，最终 `pnpm test:e2e --workers=1 --trace=off` 全部 15 项通过。已检查桌面和 375 像素宽手机截图，报告位于 `frontend/playwright-report/`。

```powershell
.\mvnw.cmd --batch-mode -o verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us05-jacoco.exec" "-Djacoco.dataFile=target/us05-jacoco.exec"
```

OpenAI Codex 辅助实现和验证。人工评审可对照 [OpenAPI](../../contracts/openapi.yaml)、网络响应及页面截图，核对可见性、作者归属、翻页和私聊授权。
