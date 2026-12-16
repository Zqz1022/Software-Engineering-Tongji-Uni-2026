# US-03 浏览板块帖子

[Issue #19](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/19) 对应 [US-03](../requirements/user-stories.md#us-03)、[FR-03](../requirements/software-requirements-specification.md#fr-03-浏览板块帖子) 和 [UC-03](../requirements/use-cases-and-scenarios.md)。论坛模块负责人为刘笑云。

## 使用与联调

按[开发指南](README.md)启动数据库、dev 后端和前端。升级已有环境时需重启后端以加载 V6 和新接口。

1. 登录任意开发账号，进入广场。默认打开排序第一的启用板块。选择课程组队、学习交流、校园生活或活动信息，核对标题、摘要、作者、发帖校区、北京时间和可见评论数。点击作者可进入已有个人主页。
2. 切换板块后刷新，仍应显示所选板块。每页默认 20 条，翻页保留板块，切换板块回到第一页。对有帖子的板块，可在网址的 `?boardId=…` 后追加 `&page=999999` 验证空页和返回第一页。
3. 登录且账号正常的用户可在有效板块看到“发帖”，空板块也可见。发帖入口指向 `/posts/new?boardId=…`，标题指向 `/posts/:postId`。两个入口均受原路由守卫保护。[US-04](us04-publish.md) 已接入发布表单和可刷新的帖子正文。评论与互动入口、搜索界面分别留给 US-05、US-09。
4. 退出后访问广场、发帖或详情地址均应回到登录页。会话失效返回 401，登录后账号受限返回 403。无效或已停用的板块不显示帖子或发帖入口。

## 接口与数据

- 板块与校区名称来自 `GET /api/v1/boards` 和 `GET /api/v1/campuses`。广场调用 [listPosts](../../contracts/api-reference.md#论坛)，只传 `boardId` 和 `page`。共享接口按 [OpenAPI](../../contracts/openapi.yaml) 支持可选的 `size`、`campus` 和 `keyword`。
- `PostService` 在只读事务中检查当前账号、板块状态和帖子可见性。总数和分页共用 SQL 条件，按发布时间、帖子 ID 降序。每页批量读取作者与权益，同一次查询共用一个时间点。受限作者的公开身份仍保留。
- [V6](../../backend/src/main/resources/db/migration/V6__forum_posts.sql) 增加 `forum_post`、`forum_comment` 及相关索引。后续发帖、评论功能复用这些表。只有 dev/test 加载[示例数据](../../backend/src/main/resources/db/dev/R__forum_posts.sql)，共 6 篇帖子和 3 条评论。正式迁移不写入样例。

## 回归检查

- 在 `backend/` 运行 `./mvnw verify`，Windows 使用 `.\mvnw.cmd verify`。测试使用独立 MySQL 库。`PostQueryTest` 检查参数边界，`PostListIT` 覆盖排序、分页、可见性、评论数、作者公开字段、Unicode 摘要和字面匹配，`BootstrapIT` 用真实开发会话检查匿名、退出和账号受限。
- 在 `frontend/` 运行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test`、`pnpm build`。组件测试包括请求乱序、空板块、空页、失败重试、会话失效和纯文本转义。
- 启动带示例数据的 dev 后端后，在 `frontend/` 运行 `pnpm test:e2e forum.spec.ts` 检查桌面与手机流程，运行 `pnpm test:e2e` 做完整回归。全套用例会修改测试账号资料和私聊记录，请使用独立联调库。

OpenAI Codex 辅助实现与自动化测试。人工评审时可按上述步骤比对页面和实际接口响应，核对板块权限、SQL 可见性条件与迁移版本。
