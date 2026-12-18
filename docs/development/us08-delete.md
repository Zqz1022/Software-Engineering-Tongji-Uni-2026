# US-08 删除本人内容

刘笑云负责 [Issue #24](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/24)，对应 [US-08](../requirements/user-stories.md#us-08)、[FR-08](../requirements/software-requirements-specification.md#fr-08-删除本人内容) 和 [UC-08](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-08` 基于已合入 US-06 的 main，独立于 US-07。复用 [V6 表结构](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)，无需新增迁移。

## 手动验收

按[开发指南](README.md)在独立数据库启动 dev 后端和前端。请新建测试内容，保留其他用例依赖的示例帖子和评论。

1. 用开发用户三发布一篇标题唯一的帖子，记下详情地址并发表一条评论。换用户四打开该帖，确认无法删除楼主的帖子或评论。用用户四发表自己的评论。
2. 点击“删除评论”并取消，核对内容与数量不变。输入另一条评论草稿，再确认删除刚发表的评论。核对草稿保留、楼主评论仍在、详情与广场的评论数同步减少。删除尾页唯一一条评论后应回到新的最后一页。
3. 换回用户三，在详情页点击“删除帖子”。先取消再确认，核对返回原板块和页码、广场不再展示该帖。刷新旧详情地址，帖子正文和评论均不可见。通过 `GET /api/v1/posts?keyword=…` 查询唯一标题，应返回空列表。

## 接口和数据

- [论坛 API](../../contracts/api-reference.md#论坛) 中的 `deletePost` 和 `deleteComment` 使用当前会话及 CSRF，无请求正文。界面同时检查账号状态、作者 ID 和 `canDelete`。服务端只信任会话身份，楼主不能删除其他人的评论。治理操作走独立授权流程。
- [事务内](data-design.md)先通过 `AccountPolicy` 锁定并核验账号，再锁定目标帖子或评论，只查询作者 ID。作者可将公开或治理隐藏的内容置为 `DELETED`。首次删除更新 `updated_at`，重复请求保持原时间，两者都返回空的 `204`。非作者返回 `403 FORBIDDEN`，账号受限返回 `403 ACCOUNT_RESTRICTED`，对象不存在返回 `404 NOT_FOUND`。
- 删除帖子与发表评论通过父帖行锁串行。删除只改变目标行的可见性和更新时间，保留正文、作者、创建时间及关联评论。普通读取统一过滤不可见父帖。即使父帖不可见，作者仍可按已知评论 ID 删除自己的评论。关闭评论也不影响删除权限。
- 论坛不写入举报、证据或审计表。当前主线尚未提供这些表，已验证论坛原记录保留，实际举报快照与审计记录需在治理模块接入后联调。

## 自动化验证

- 在 `backend/` 运行 `.\mvnw.cmd verify`。查看 `ContentDeletionIT` 的作者权限、会话与 CSRF、非法 ID、重复与并发请求、隐藏状态、数据保留、搜索和评论计数断言。
- 在 `frontend/` 运行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test --maxWorkers=2` 和 `pnpm build`。客户端及组件测试覆盖请求路径、取消、重复点击、错误恢复、过期会话、分页和路由切换时的迟到响应。
- 使用独立联调库启动 dev 服务，运行 `pnpm test:e2e forum.spec.ts -g US-08`。桌面与手机用例使用真实写入和查询。手机端将评论查询的 `size` 设为 1，验证删除尾页唯一评论的行为。

## 2026-12-18 本地验证

环境为 Windows、Java 21、Node.js 22.24.0、pnpm 10.32.1、MySQL 8.4.8。使用 dev/test 会话。远端 CI、非作者评审和治理联调尚未执行。

| 范围 | 结果 |
| --- | --- |
| 后端 | 33 项单元测试和 95 项集成测试通过，含 11 项 `ContentDeletionIT`。打包成功。JaCoCo 对 `cn.edu.tongji.campusforum.forum` 包统计的行覆盖为 207/207，分支覆盖为 114/118。 |
| 前端 | `pnpm api:generate` 生成的类型无差异。格式、契约、类型检查及生产构建通过，80 项 Vitest 测试通过。 |
| 浏览器 | 临时 MySQL 库从空库迁移至 V6，使用 `pnpm test:e2e --workers=1 --trace=off`，20 项通过，含 2 项 US-08。已检查桌面及 375 像素宽手机截图。 |

为隔离旧的执行数据，后端在 `backend/` 运行以下命令。

```powershell
.\mvnw.cmd --batch-mode -o verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us08-final-jacoco.exec" "-Djacoco.dataFile=target/us08-final-jacoco.exec"
```

OpenAI Codex 辅助实现、测试和整理文档。人工评审可对照 [OpenAPI](../../contracts/openapi.yaml)、浏览器网络记录与数据库行，核验作者身份来源、软删除范围和重复请求结果。
