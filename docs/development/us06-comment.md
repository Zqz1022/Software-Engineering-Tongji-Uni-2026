# US-06 发表评论

刘笑云负责 [Issue #22](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/22)，对应 [US-06](../requirements/user-stories.md#us-06)、[FR-06](../requirements/software-requirements-specification.md#fr-06-发表评论) 和 [UC-06](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-06` 依赖 [US-05 详情页及评论分页](us05-detail.md)，请先集成 [PR #63](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/63)。复用 [V6 表结构](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)，无需新增迁移。

## 手动验收

按[开发指南](README.md)在独立数据库启动 dev 后端及前端。用开发账号新建一篇帖子，记录详情地址。

1. 换另一个账号打开该帖。点击“0 条评论”，输入包含换行、表情和 `<b>文字</b>` 的内容，点击“发表评论”。提交期间禁止重复操作。成功后输入框清空，新评论按纯文本显示，作者为当前账号，时间按北京时间展示。
2. 刷新页面，核对正文、作者、时间。返回广场核对评论数，再用楼主账号查看该帖。默认每页 20 条，从第一页发表第 21 条评论应进入第 2 页，刷新保留评论页码。
3. 输入纯空白或超过 2000 个码点的评论，确认提示错误且评论数不变。网络异常时保留输入，点击“查看最新评论”只重新读取列表，确认是否已发表后再决定是否重新提交。
4. 如果在输入期间关闭了评论，提交时显示关闭提示，草稿可复制，原有评论可读。已隐藏、已删除或板块停用的帖子不再展示。会话过期后回到登录页。

## 接口与并发

- [createComment](../../contracts/api-reference.md#论坛) 对应 `POST /api/v1/posts/{postId}/comments`。通过会话与 CSRF 校验后，只接受 `body`。正文保留原文，限 1–2000 个 Unicode 码点。作者来自会话，时间来自服务端，成功提交后返回 `201 Comment`。
- 依照[数据设计](data-design.md)，先锁定评论作者并核验账号，再对启用板块加共享锁，最后锁父帖并重新核对板块归属、可见性和评论开关。父帖不可见返回 `404 NOT_FOUND`，关闭评论返回 `409 COMMENTS_CLOSED`。作者公开资料和权益在同一事务内组装，失败则回滚。
- 详情页按账号状态、`commentsEnabled` 和 `permissions.canComment` 显示表单。成功后通过 `listComments` 回读并同步总数。若刷新列表失败，“重试”只重发 GET。作者编辑、删除、举报及治理操作各自按对应故事验收。

## 验证方法

- 在 `backend/` 运行 `.\mvnw.cmd verify`。查看 `CommentInputTest` 和 `CommentCreateIT`。并发测试在评论事务建立快照后，由第二个数据库连接提交关闭评论或软删除，再核对原事务拒绝写入。
- 在 `frontend/` 运行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test --maxWorkers=2` 和 `pnpm build`。客户端及组件测试验证 CSRF、请求字段、码点边界、重复点击、发表后翻页、迟到响应和失败恢复。
- 浏览器专项运行 `pnpm test:e2e forum.spec.ts -g US-06`。跨账号用例在活动信息板块创建新帖并真实写入评论，读取时设置 `size=1` 验证跨页。手机端用 Playwright 模拟提交时返回 409，实际关闭评论的服务端行为由 MySQL 集成测试验证。另用真实请求核验空白、伪造作者、缺少 CSRF 和未登录的拒绝结果。

## 2026-12-16 本地验证

环境为 Windows、Java 21、Node.js 22.24.0、pnpm 10.32.1、MySQL 8.4.8。使用 dev/test 会话，未验证真实第三方登录、远端 CI 和非作者评审。

| 范围 | 结果 |
| --- | --- |
| 后端 | 33 项单元测试和 84 项 MySQL 集成测试全部通过，打包成功。JaCoCo 统计 `cn.edu.tongji.campusforum.forum` 包，覆盖 184/184 行、106/110 个分支。 |
| 前端 | `pnpm api:generate` 生成的类型无差异。格式、契约、类型和生产构建检查通过，68 项 Vitest 测试全部通过。 |
| 浏览器 | 独立临时库从空库迁移至 V6，Vite 代理到 dev 后端。使用 `pnpm test:e2e --workers=1 --trace=off`，18 项全部通过，其中 3 项为 US-06。已检查桌面和 375 像素宽手机截图。 |

为隔离旧的覆盖率数据，本轮在 `backend/` 使用以下命令。

```powershell
.\mvnw.cmd --batch-mode -o verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us06-a-jacoco.exec" "-Djacoco.dataFile=target/us06-a-jacoco.exec"
```

OpenAI Codex 辅助实现、编写测试和整理记录。人工评审可对照 [OpenAPI](../../contracts/openapi.yaml)、页面网络记录与数据库结果，重点检查作者归属、锁顺序、失败回滚和可见评论数。
