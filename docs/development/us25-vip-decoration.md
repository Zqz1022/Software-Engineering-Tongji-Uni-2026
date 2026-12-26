# US-25 金色昵称与个人主页装扮

李灏文负责 [Issue #36](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/36)，归入 [VIP 分工 #11](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/11)。验收依据为 [US-25](../requirements/user-stories.md#us-25)、[FR-23、BR-13 与 BR-14](../requirements/software-requirements-specification.md#fr-23-使用金色昵称与主页装扮)、[UC-23](../requirements/use-cases-and-scenarios.md) 以及[验收清单](acceptance-matrix.md)。分支 `feat/us25-vip-decoration` 从合入 #75 后的 `main`（`38b22cf`）创建。

本轮只交付金色昵称统一展示与平台内置主页装扮选择、保存、清除和个人主页呈现，不包含支付网关接入或订单查单。

## 手动验收

按[开发指南](README.md)启动独立 MySQL、dev 后端和前端，勿在共享库或部署环境运行验收。

1. 以普通联调账号 `1001` 登录并进入 `/vip`。在“主页装扮与金色昵称”区域可以看到四项平台内置装扮（嘉定星湖、四平樱韵、同济金辉、梧桐秋叶）及静态预览，保存按钮禁用。直接调用 `PUT /api/v1/membership/me/decoration` 提交非空装扮返回 `403 VIP_REQUIRED`。
2. 分别以未开通 VIP 的版主 `1002` 与管理员 `1005` 直接调用 `PUT /api/v1/membership/me/decoration` 提交非空装扮，均应返回 `403 VIP_REQUIRED`，确认管理身份不会自动授予 VIP。
3. 以开发管理员 `1005` 在管理后台（`/admin/users`）为 `1001` 设置未来 VIP 到期时间；切回 `1001` 刷新 `/vip`，选择“同济金辉”并点击“保存装扮”。页面提示已保存，刷新后“当前生效装扮：同济金辉”保持不变。
4. 点击“查看我的主页”（或从右上角头像菜单点击“我的主页”）进入 `/users/1001`。核对主页展示“VIP 主页装扮 · 同济金辉”横幅与主题边框，昵称显示为 VIP 金色，刷新后保持；切换到 375px 手机宽度确认无横向溢出。
5. 由 `1001` 发帖并发表评论，检查顶部账号菜单、帖子列表、帖子详情、评论区与个人主页中的金色昵称样式一致（统一 `#91620d`）。
6. 回到 `/vip` 点击“恢复默认主页”，进入 `/users/1001` 确认装扮横幅移除且金色昵称保留。再次保存“四平樱韵”后，由 `1005` 在后台选择“立即终止 VIP”；刷新 `/users/1001` 与帖子详情，确认金色昵称和主页装扮同时停用，普通发帖／删帖权限不受影响，且已到期账号仍可提交 `{"decorationCode": null}` 清除已保存装扮。

## 契约、数据与安全边界

[OpenAPI](../../contracts/openapi.yaml) 和[接口说明](../../contracts/api-reference.md) 的两个操作均使用当前会话，要求账号状态正常，路径前缀 `/api/v1`。

| 接口 | 正常行为 | 拒绝与边界 |
| --- | --- | --- |
| `GET /membership/decorations` | 返回平台内置装扮目录，按 `code` 升序排列；普通与 VIP 账号均可读取 | 匿名返回 401，受限返回 403 `ACCOUNT_RESTRICTED`，附带额外查询参数返回 400 |
| `PUT /membership/me/decoration` | 校验 CSRF 与当前会话；有效 VIP 保存目录内 `decorationCode`，所有正常账号均可传 `null` 清除，返回最新 `MembershipView` | 缺少 `decorationCode` 字段、未知字段、查询参数、空白、超长或含 HTML/CSS 语法返回 400；普通／到期／无 VIP 的管理账号设置非空装扮返回 403 `VIP_REQUIRED`；未知目录代码返回 404 |

- [V16](../../backend/src/main/resources/db/migration/V16__membership_decorations.sql) 向 V3 已创建的 `membership_decoration` 表写入四项平台内置静态装扮（`jiading-lake`、`siping-sakura`、`tongji-gold`、`wutong-autumn`，`vip_only = TRUE`），预览路径指向同源静态 SVG（`frontend/public/decorations/*.svg`）。正式迁移不写入测试账号或会员权益。
- [MembershipDecorationService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipDecorationService.java) 沿用与续费和人工改期一致的 `app_user -> membership_entitlement` 锁顺序；校验 `now < expires_at` 后写入 `selected_decoration_code`，传 `null` 仅清空装扮选择而不修改 `expires_at`；遇到瞬时数据库并发异常最多重试三次，写失败整体回滚并保留原选择。
- [DecorationChoice](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/DecorationChoice.java) 要求显式提供 `decorationCode` 属性，非空值严格限制为 `^[a-z0-9][a-z0-9-]{0,39}$`，从输入端拦截任意 HTML、CSS 或外链地址；前端 [decorations.ts](../../frontend/src/modules/membership/decorations.ts) 仅映射内置安全主题与 `/decorations/*.svg` 路径，不渲染任意样式或 HTML。
- 前端共享 [VipNickname.vue](../../frontend/src/modules/membership/VipNickname.vue) 统一论坛（帖子列表／详情／评论）、私聊、个人主页、编辑账号与顶部菜单的金色昵称展示，并与 [membershipTime.ts](../../frontend/src/modules/membership/membershipTime.ts) 配合在浏览器到达 `expiresAt` 时同步撤除缓存的金名与主页装扮样式；最终权限仍由服务端实时判定。

## 自动化验证

- 后端在隔离测试 MySQL 运行 `.\mvnw.cmd -B -ntp verify`。[DecorationChoiceTest](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/DecorationChoiceTest.java)、[MembershipDecorationIT](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipDecorationIT.java) 和 [MembershipDecorationFailureIT](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipDecorationFailureIT.java) 覆盖内置目录读取、有效 VIP 保存／切换／清除、帖子／评论／个人主页读侧一致、普通／到期边界／无 VIP 版主与管理员 `403 VIP_REQUIRED`、过期账号清除保留期限、未知代码 `404`、HTML/CSS/未知字段/缺 CSRF/受限账号拒绝、管理员终止后停用与恢复，以及瞬时锁冲突重试与失败回滚。
- 前端在 `frontend/` 运行 `pnpm api:generate`、`pnpm api:check`、`pnpm format:check`、`pnpm typecheck`、`pnpm test --maxWorkers=2` 和 `pnpm build`。[DecorationPicker.test.ts](../../frontend/src/modules/membership/DecorationPicker.test.ts)、[PublicProfilePage.test.ts](../../frontend/src/modules/user/PublicProfilePage.test.ts) 和 [client.test.ts](../../frontend/src/api/client.test.ts) 覆盖装扮预览／保存／清除、防重复提交、非 VIP 禁用、`403 VIP_REQUIRED` 竞态刷新、到期毫秒级撤除金名与装扮、不安全路径与 HTML 转义、以及切换账号隔离。
- 浏览器在独立 dev 后端启动后运行 `pnpm test:e2e membership.spec.ts --workers=1 --trace=off`，包含 US-25 全链路真实接口场景及桌面／375px 手机截图验证。

US-25 浏览器用例先记录 `1001` 的会员状态和期限。到期账号的装扮代码在临时开通后才可读取；清理时按原值恢复装扮和已有期限。若原来没有会员记录，管理接口只能立即终止临时会员，不能删除记录或将到期时间还原为 `null`。

## 2026-12-25 本地验证记录

使用 Windows、Java 21.0.12、MySQL 8.4.8、Node.js 22.23.1、pnpm 10.32.1 与本地 Chrome，所有测试均连接隔离数据库。

- 后端：因工作区路径含连续感叹号，使用经过 SHA-256 逐文件校验（178 个文件）的临时目录执行 `.\mvnw.cmd -B -ntp -o verify`。**52 项单元测试、229 项 MySQL 集成测试全部通过**（0 失败、0 跳过），打包成功。JaCoCo 统计 `membership` 包行覆盖率 **178/180（98.9%）**、分支 **95/98（96.9%）**，`membership.api` 行 **16/16（100%）**、分支 **9/10（90.0%）**。
- 数据库迁移：
  - 空库正式迁移（非 dev 配置）`V1 -> V16`：成功写入 4 项内置装扮与 4 个校园板块，0 测试用户、0 演示套餐；
  - 增量升级 `V15 -> V16`：已有账号、板块及既有 `membership_entitlement` 期限完整保留，新增 4 项内置装扮。
- 前端：`api:generate`、`api:check`、`format:check`、`typecheck`、`build` 全部通过；**23 个测试文件共 195 项 Vitest 用例通过**（含新增 5 项 `DecorationPicker`、2 项 `PublicProfilePage`、1 项 `client` 用例）。
- 浏览器：
  - 专项 `membership.spec.ts` **5/5 通过**（含新增 US-25 真实多账号全流程用例）；
  - 全站回归首轮 **43/44 通过**，仅既有 `forum.spec.ts` 的 `US-06 跨账号发表评论` 发生一次已知登录导航中断（未改动论坛测试断言或超时），单独复测 `1/1` 通过；
  - 已核对桌面端及 375px 手机端截图（VIP 装扮区、个人主页桌面／手机展示、帖子与评论金色昵称一致），无横向溢出。

本次实现、测试与文档由 Antigravity（Gemini）辅助编写并执行本地验证。人工复核建议对照浏览器请求与页面截图，重点检查非 VIP 及无 VIP 管理账号的 403 拒绝、主页装扮刷新与到期停用、以及帖子／评论／主页金色昵称的一致性；远端 CI、非作者评审与合并待提交 PR 后确认。
