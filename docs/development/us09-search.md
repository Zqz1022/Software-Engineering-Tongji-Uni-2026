# US-09 搜索与校区筛选

刘笑云负责 [Issue #25](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/25)，对应 [US-09](../requirements/user-stories.md#us-09)、[FR-09](../requirements/software-requirements-specification.md#fr-09-搜索与筛选帖子) 和 [UC-09](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-09` 从 `main` 的 `fb0a21b` 创建。

## 手动验收

按[开发指南](README.md)启动独立 MySQL、dev 后端和前端。登录任一开发账号，使用[示例帖子](../../backend/src/main/resources/db/dev/R__forum_posts.sql)核对以下流程。

1. 打开广场首页。默认浏览首个启用板块，搜索范围默认为“全部板块”。搜索“设计”，核对“软件工程课程设计，找一位前端伙伴”命中标题，“一起完成城市街区的声音地图”命中正文。
2. 选“四平路”再次搜索，应只剩声音地图。刷新或打开帖子再点“返回广场”，关键词、校区和页码保持。切换到“学习交流”，应显示无匹配提示。点击“清除”，恢复该板块首页。
3. 将范围改为“全部板块”，留空关键词，选择“嘉定”搜索。结果按帖子校区筛选。输入纯空白或超过 100 个字的关键词，页面应提示错误且不发起新查询。
4. 发布一篇正文含唯一短语和 `%_!` 的测试帖。搜索该短语，打开后确认删除，应回到原搜索且该帖不再出现。退出后访问原结果地址，应回到登录页。

## 接口与可见性

- 复用[论坛 API](../../contracts/api-reference.md#论坛) 的 `listBoards`、`listCampuses`、`listPosts`。校区选项来自服务端，查询通过 `api.posts` 发送。沿用 [OpenAPI](../../contracts/openapi.yaml) 和 [V6 表结构](../../backend/src/main/resources/db/migration/V6__forum_posts.sql)，无需新增端点或迁移。
- `GET /api/v1/posts` 未指定 `boardId` 时查询所有启用板块。广场按网址恢复已提交的筛选，切换板块或提交新条件时回到第一页。未选的条件不发送，明确传入空关键词、重复条件或无效校区返回 400。指定停用或不存在的板块返回 404。
- `PostQuery` 与帖子标题共用 `ForumText.trim`，去除首尾空白后按 Unicode 码点校验关键词长度为 1–100。查询转义 `!`、`%` 和 `_` 后绑定参数，匹配标题或全文，评论不参与匹配。板块与帖子校区条件同时生效。列表只返回正文前 200 个码点作为摘要。
- `PostService.list` 每次在只读事务中核验账号。总数和分页共用 `PostMapper.VISIBLE_POSTS` 条件，排除隐藏、删除和停用板块内容，按发布时间和 ID 降序返回。未登录返回 401，账号受限返回 403。

## 自动化验证

- 后端在 `backend/` 运行 `.\mvnw.cmd test` 和 `.\mvnw.cmd verify`。查看 `PostQueryTest` 的 Unicode 与转义边界、`PostListIT` 的全文匹配、组合筛选、分页、可见性、无效参数和账号限制。
- 前端在 `frontend/` 运行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test --maxWorkers=2` 和 `pnpm build`。`PlazaPage.test.ts` 与 `PostEntryPage.test.ts` 覆盖筛选与路由、输入校验、迟到响应、重试、会话过期和同板块编辑后返回。
- 浏览器专项运行 `pnpm test:e2e forum.spec.ts -g US-09`。手机端用 Playwright 将关键词查询的 `size` 设为 1，使用真实服务端响应验证跨板块翻页。测试会创建和删除帖子，请使用独立联调库。

## 2026-12-18 本地验证

使用 Windows、Java 21、Node.js 22.24.0、pnpm 10.32.1 和两套隔离的 MySQL 8.4.8。集成测试连接 3329，浏览器测试使用 3339 的空库迁移至 V6，Vite 通过 `API_PROXY_TARGET=http://127.0.0.1:8089` 连接 dev 后端。

- 后端通过 34 项单元测试和 110 项集成测试，打包成功。JaCoCo 统计 `forum` 和 `forum.api` 两个包，覆盖 227/227 行、128/132 个分支。为避免混入旧的执行数据，在 `backend/` 单独指定本轮文件。

```powershell
.\mvnw.cmd --batch-mode -o verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us09-jacoco.exec,append=true" "-Djacoco.dataFile=target/us09-jacoco.exec"
```

- 前端运行 `pnpm api:generate` 后生成类型无差异。格式、契约、类型和生产构建检查通过，101 项 Vitest 测试均通过。Prettier 忽略 Git 已排除的 `.cache`，避免旧的 Playwright 临时报告影响格式检查。
- 首次全套浏览器回归发现广场与发帖页的校区控件同名，路由切换期间可能误选。改用“筛选校区”后，`pnpm test:e2e --workers=1 --trace=off forum.spec.ts -g "US-04|US-09" --repeat-each=2` 共 10 项通过。已检查桌面及 375 像素宽手机截图。
- 最终执行 `pnpm test:e2e --workers=1 --trace=off`，26 项 Chromium 浏览器测试全部通过，含 3 项 US-09。报告位于 `frontend/playwright-report/index.html`。

OpenAI Codex 辅助实现、测试和整理记录。人工复核可对照浏览器网络请求、实际帖子和搜索结果，重点检查筛选范围、跨页返回和删除后的可见性。本地使用 dev/test 会话，未运行真实第三方登录、远端 CI 或非作者评审。
