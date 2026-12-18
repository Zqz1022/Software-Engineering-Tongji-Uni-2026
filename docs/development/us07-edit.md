# US-07 编辑本人帖子

刘笑云负责 [Issue #23](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/23)，对应 [US-07](../requirements/user-stories.md#us-07)、[FR-07](../requirements/software-requirements-specification.md#fr-07-编辑本人帖子) 和 [UC-07](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-07` 基于 `main` 的 `ef10077`，沿用 [V6 表结构](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)，无新增迁移。

## 手动验收

按[开发指南](README.md)启动独立数据库、dev 后端和前端。请新发一篇测试帖，保留已有示例帖供浏览器回归使用。

1. 用开发用户三发帖，从详情页点击“编辑帖子”。刷新编辑页，核对原板块、校区、标题、完整正文。修改后点击“取消编辑”，详情应保持原文。
2. 再次编辑，换板块和校区，修改标题和多行正文，点击“保存修改”。刷新详情，检查新内容、原作者、原发布时间和评论。点击“返回广场”，检查新板块中的摘要，原板块不再显示该帖。同板块保存保留广场页码，换板块后返回新板块首页。
3. 换用开发用户四。该帖详情无编辑入口，直接打开 `/posts/{postId}/edit` 也没有编辑表单。携带当前会话有效的 CSRF 令牌向同一帖子发送合法 PUT，核对 `403 FORBIDDEN` 并确认原帖未变。
4. 用作者账号提交空白标题或正文，页面应阻止提交。保存过程中禁止重复提交。网络中断或 500 时保留输入，可在新窗口核对原帖。会话过期后回到登录页。

## 接口与联调

- [updatePost](../../contracts/api-reference.md#论坛) 使用 `PUT /api/v1/posts/{postId}`，提交 [OpenAPI](../../contracts/openapi.yaml) 的完整 `PostInput`。编辑和发帖共用表单及服务端校验。仅接受 `title`、`body`、`boardId`、`campus`，标题去除首尾空白，正文保留原文。成功返回 `200 Post`，页面重新读取详情。
- 服务端在事务内锁定会话账号并检查状态，按 ID 升序锁定原板块和目标板块，再锁帖核对板块、可见性和作者。只更新上述四个字段与服务端修改时间。并发编辑以最后成功保存的内容为准。隐藏、删除、板块停用和不存在均返回 404。
- 跨板块时，论坛模块在同一事务内同步发布 [PostMoved](../../backend/src/main/java/cn/edu/tongji/campusforum/forum/api/PostMoved.java)。按[联调约定](implementation-contracts.md)，治理模块需同步监听并调用 `ReportScopeUpdater.movePublicContentScope(postId, newBoardId)`，更新该帖及其评论的举报范围。当前主线尚无治理表或生产监听器。本次使用测试监听器验证事件及失败回滚，真实举报范围待联调，PR 使用 `Refs #23`。
- [US-06 PR #64](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/64) 和本分支均提取了 `PostService.writeAs`。模拟合并 `91348c1` 时，唯一冲突位于该方法前。保留 US-06 的 `createComment`、一份共用的 `writeAs` 及本分支的 `update`。临时副本的前端类型检查、45 项客户端与页面测试、4 项后端单元测试及 24 项发帖、评论和编辑集成测试通过。

## 2026-12-17 本地验证

环境为 Windows、Java 21、Node.js 22.24.0、pnpm 10.32.1 和 MySQL 8.4.8。

| 范围 | 命令与结果 |
| --- | --- |
| 前端和契约 | 在 `frontend/` 运行 `pnpm api:generate`、`pnpm api:check`、`pnpm format:check`、`pnpm typecheck`、`pnpm build` 均通过，生成类型未变。`pnpm test --maxWorkers=2` 通过 67 项。 |
| 后端 | 在 `backend/` 运行下方命令，31 项单元测试、88 项集成测试通过。[PostUpdateIT](../../backend/src/test/java/cn/edu/tongji/campusforum/PostUpdateIT.java) 的 11 项包含越权、内容校验、并发移动、隐藏和事务回滚。JaCoCo 统计 `forum` 及 `forum.api` 包，行覆盖 179/179，分支覆盖 110/114。 |
| 浏览器 | 使用临时 MySQL 库（3317）和 dev 后端（8087），Vite 设置 `API_PROXY_TARGET=http://127.0.0.1:8087`。在 `frontend/` 运行 `pnpm test:e2e --workers=1 --trace=off`，18 项通过。[论坛用例](../../frontend/e2e/forum.spec.ts) 中 US-07 的 3 项验证跨板块编辑、非作者直接请求、手机端模拟 500 后恢复。已检查桌面和 375 像素宽截图。 |

```powershell
.\mvnw.cmd --batch-mode -o verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us07-final-jacoco.exec" "-Djacoco.dataFile=target/us07-final-jacoco.exec"
```

OpenAI Codex 辅助实现、测试和整理验证记录。人工评审可对照网络请求、数据库记录和页面检查作者归属、板块、时间与评论。本地使用开发会话，真实登录渠道、远端 CI 和非作者评审另行核验。
