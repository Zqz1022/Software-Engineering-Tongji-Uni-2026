# US-04 发布带校区标签的帖子

刘笑云负责 [Issue #20](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/20)，对应 [US-04](../requirements/user-stories.md#us-04)、[FR-04](../requirements/software-requirements-specification.md#fr-04-发布帖子) 和 [UC-04](../requirements/use-cases-and-scenarios.md)。分支 `feat/us-04` 依赖 [US-03 广场](us03-plaza.md) 的列表、入口和 V6 表结构。合并时先集成 US-03，本次无新增迁移。

## 手动验收

1. 按[开发指南](README.md)启动 MySQL、dev 后端与前端。使用任一开发账号登录，进入广场的“课程组队”，点击“发帖”。表单应预选该板块，直接访问 `/posts/new` 则需要选择板块。
2. 将板块改为“活动信息”，选择“沪北”，填写标题与多行正文。发布后应进入新帖，核对作者、北京时间、板块、校区和正文。刷新页面，返回广场后从目标板块打开帖子，再次核对内容。切换其他开发账号仍可看到帖子及原作者。
3. 输入全空白标题或正文，检查错误提示。提交期间表单禁止再次提交。若提交时板块已停用，可保留正文改选其他板块。网络中断或服务端返回 500 时先在新窗口检查目标板块，避免重复发帖。

## 接口与协作

- [论坛 API](../../contracts/api-reference.md#论坛) 中的 `createPost` 仅接收 `title`、`body`、`boardId`、`campus`。校区和启用板块分别取自 `listCampuses`、`listBoards`。标题去除首尾空白后限 1–120 个 Unicode 码点，正文限 1–20000 个码点，保留换行与首尾空白，拒绝全空白。页面按纯文本展示。
- 写请求使用当前会话和 CSRF。服务端按账号、板块顺序加锁，验证账号和板块状态，用会话作者和服务端时间写入。事务内回读帖子、公开作者资料及权益，提交后返回 `201 Post`。客户端不自动重发 POST。
- 发布后刷新使用 `getPost`。隐藏、已删除、板块停用及不存在的帖子均返回 404。权限提示使用作者归属、评论开关与 `ChatAccess.canOpen`。评论列表、私聊和举报入口由后续故事联调，本次不关闭 US-05。

## 回归验证

- 在 `backend/` 执行 `./mvnw verify`，PowerShell 使用 `.\mvnw.cmd verify`。检查 `PostInputTest` 和 `PostCreateIT` 的 Unicode 边界、伪造作者、会话与 CSRF、板块状态、可见性、写入与回滚测试。
- 在 `frontend/` 执行 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test`、`pnpm build`。组件和客户端测试覆盖重复提交、会话失效、输入保留、纯文本展示及实际请求字段。
- 用独立数据库启动 dev 后端，在 `frontend/` 执行 `pnpm test:e2e forum.spec.ts`。成功路径真实写入一篇帖子，手机端失败路径由 Playwright 拦截模拟 500。执行 `pnpm test:e2e` 可检查全部浏览器流程。

## 2026-12-16 本地验证记录

环境为 Windows、Java 21、Node.js 22.24.0、pnpm 10.32.1、MySQL 8.4.8。使用开发会话，真实登录渠道、远端 CI 和非作者评审仍需独立核验。

- 前端格式、契约生成与检查、类型检查、生产构建通过。`pnpm test --maxWorkers=2` 通过 48 项。
- 后端通过 30 项单元测试、73 项 MySQL 集成测试。JaCoCo 对 `cn.edu.tongji.campusforum.forum` 包统计的行覆盖率为 127/127，分支覆盖率为 88/92。默认报告读取到了旧的执行数据，最终用下方命令单独采集本轮数据。
- Playwright 在临时 MySQL 库从空库迁移到 V6。开启追踪时 4 项论坛测试通过，私聊重连用例超过 90 秒。使用 `pnpm test:e2e --workers=1 --trace=off` 重跑后 11 项全部通过，未改动断言或超时设置。

```powershell
.\mvnw.cmd verify "-DargLine=-javaagent:.cache/maven/repository/org/jacoco/org.jacoco.agent/0.8.14/org.jacoco.agent-0.8.14-runtime.jar=destfile=target/us04-jacoco.exec" "-Djacoco.dataFile=target/us04-jacoco.exec"
```

OpenAI Codex 辅助实现和测试。人工评审可对照 [OpenAPI](../../contracts/openapi.yaml)、浏览器网络记录与数据库行，检查作者来源、可见性和事务边界。
