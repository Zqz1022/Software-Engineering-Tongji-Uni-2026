# US-02：头像、昵称与校区资料

本功能从 main（de82e63）创建 feat/us02-profile，实现[US-02](../requirements/user-stories.md#us-02) 的本人资料编辑。使用已有 dev/test 会话开发；当前 US-01／US-21 已改为邮箱注册登录与找回，见[认证变更](../requirements/changes/CR-2026-12-31-email-auth.md)。本次未新增密码注册，也未改写 SRS 发布基线。

## 使用与验收

按根目录 README 启动数据库、dev 后端和前端。选择任一开发账号进入论坛，点击右上角头像 → 编辑账号：

1. 页面加载本人昵称及已保存校区；首次校区可以为空。
2. 输入昵称并选择四平路、嘉定、沪西或沪北，点击“保存资料”。昵称首尾空白被去除，长度按 Unicode 码点计算，必须为 2—40；修改时校区必选。
3. 保存成功后页面及右上角昵称更新；刷新页面、退出后使用同一开发账号登录，资料保持。
4. “撤销修改”恢复最近一次读取或保存成功的值；保存过程中禁止重复提交。失败保留输入，不提示成功；会话失效返回登录页。

校区选项来自 GET /api/v1/campuses，前端没有单独维护代码与中文映射。2026-12-11 经组长确认扩展头像维护，需求依据见 [SRS 1.0 后续变更记录](../requirements/changes/CR-2026-12-11-us02-avatar.md)。简介编辑不在本次范围。

选择 JPEG 或 PNG 头像后先预览，点击“保存头像”才上传并更新顶部显示；“取消选择”恢复已保存头像。头像独立保存，无需先选校区，也不会丢失尚未保存的昵称输入。限制为 2 MiB、宽高各 4096 像素，服务端居中裁剪并缩小至最大 512×512 PNG。缺少头像或加载失败显示默认图标。

## 接口和协作边界

| 操作 | 行为 |
| --- | --- |
| GET /users/me/profile | 读取本人的公开资料与当前展示权益 |
| PATCH /users/me/profile | 请求只含 displayName、campus，两字段必须同时提交；用户 ID 从会话取得 |
| GET /users/{userId}/profile | 登录账号读取公开资料；受限作者的历史公开身份保留；不存在用户返回 404 |
| GET /campuses | 四个校区的固定顺序与中文名称，供个人资料和论坛共用 |
| PUT /users/me/avatar | multipart/form-data，仅一个 file；校验真实格式、MIME、大小、尺寸后替换本人头像，返回新 avatarUrl |
| GET /users/{userId}/avatar?v=版本 | 正常登录账号读取当前版本 PNG；旧版本/不存在均 404，响应 no-store |

以上路径均以 /api/v1 为前缀，已在 OpenAPI 标为 implemented。所有接口重新核验当前账号状态，旧 Cookie 不能绕过账号限制。PATCH 要求当前会话的 CSRF token；未知字段及数字冒充枚举等无效输入返回 400。没有修改他人资料的路由。

资料 PATCH 只更新 app_user.display_name、campus、updated_at，仍拒绝客户端直接指定 avatarUrl。头像 PUT 在事务外解码与重编码图片，再锁本人行重新核验账号状态；user_avatar 图片和 app_user.avatar_url 在同一事务替换。两类操作均不会更新登录邮箱、密码凭据、账号状态、会员或管理授权。GET /auth/me 保持原 User 响应结构，前端 session store 同时读取资料接口以恢复顶部头像。请求错误仍按 code/message/status 返回，账号受限使用 ACCOUNT_RESTRICTED。

- UserDirectory 位于 user/api，提供 get/getBatch，返回 UserBasic；批量查询省去列表逐条查用户，缺失 ID 从批量结果省略，单个缺失返回 NOT_FOUND。
- MembershipReader 位于 membership/api，提供 get/getBatch，从数据库读取真实权益；缺少记录返回普通权益，数据库错误正常向上传递，不伪装成非 VIP。到期边界为 now < expiresAt，有效期外不返回金名或生效装扮。
- ProfileController 组装两个模块的结果；user 核心资料服务不依赖会员 Mapper。共享 Clock 可由后续模块复用。
- 本次仅新增 membership_entitlement、membership_decoration 的读取基础，未提供充值、权益发放或装扮选择入口。李灏文实现相关故事时沿用这些表和 MembershipReader，避免重复建表。本次不代表 US-25 完整验收。
- AccountPolicy 的管理授权、版主范围等完整公共服务仍由治理故事实现；当前账号正常性检查沿用 UserService。

## 历史迁移协调（不再执行）

V3__user_profiles.sql 为当前 main 的下一个迁移，新增头像、校区、更新时间以及资料展示所需的两张会员表；不改写 V1/V2，不修改原有用户和开发账号昵称。正式迁移不创建测试身份或会员权益。

头像扩展新增 V4__user_avatars.sql；V3 保持原校验和。每个用户只保留一张经过重编码的图片，替换不累积旧文件；图片位于 MySQL 中，沿用现有数据库卷和备份，不需要另外配置上传目录。重启后端会自动迁移，正在运行的旧后端需要重启才能使用上传端点。

尚未合并的 feat/us01-qq-login 也有 V3__qq_login.sql，并已添加 avatar_url。两个分支合并时必须协调：

- 若 US-02 先合入，QQ 分支同步 main 后，将其尚未用于共享环境的迁移改为 V5（或当时的下一版本），并去除重复添加 avatar_url 的语句。
- 若 QQ 先合入，对本分支尚未用于共享环境的迁移做相应改号和去重。
- 本地已跑过另一分支 V3 的数据库不要直接混用；使用独立开发数据库，或在确认无需保留数据后重建。不要用 flyway repair 掩盖两个不同 V3。
- 已用于共享环境的迁移不能直接改名或覆写，需要基于实际部署历史制定后续迁移。

QQ 分支的 QqLoginConfiguration 还定义了 applicationClock；合并时统一使用本分支 common/TimeConfiguration 的 Clock，移除重复 Bean，避免注入歧义。保留 QQ 分支中的首次身份映射流程和本站昵称不被后续登录覆盖的规则。

## 验证方式

后端在独立 MySQL 测试库运行 `./mvnw verify`，覆盖保存与再次登录、2—40 码点边界、非法校区和未知字段、CSRF、过期会话、登录后受限、公开字段边界及头像/会员数据不被覆盖。会员读取单测覆盖到期瞬间与数据库故障传播。

前端运行 `pnpm test`、`pnpm build`、`pnpm api:check`、`pnpm format:check`；使用当前项目的 Node 22，不需要修改全局 nvm 默认版本。`pnpm test:e2e` 在独立测试数据库对应的 dev 后端运行，覆盖资料保存、刷新/再次登录、手机输入校验、越权字段和 CSRF 拒绝。测试会修改测试账号昵称及校区，不应连接需要保留的数据库。

本文件与实现由 OpenAI Codex 辅助编写。人工评审、远端 CI 和真实邮箱注册及重登联调独立记录；用户故事编号不等于 GitHub Issue 编号，PR 关联实际 Issue。

### 初版资料功能执行记录（2026-12-11，头像扩展前）

| 验证 | 结果 |
| --- | --- |
| 后端 clean verify | 7 项单元测试、36 项 MySQL 集成测试通过；打包和 JaCoCo 报告生成成功 |
| 前端 test / build | 12 项测试通过；TypeScript 检查和生产构建成功 |
| OpenAPI / 格式 | api:check 与 format:check 通过；生成类型与契约一致，原有类型字段无需变化 |
| 浏览器 | 4 项通过，包含原导航回归及新增资料流程；桌面和手机截图已检查 |
| 空库迁移 | 独立测试容器从空库应用 V1/V2/V3 和开发 fixture，资料集成测试通过 |
| V2 → V3 升级 | 独立 schema 先迁移至 V2 并插入用户，再升级至 V3；旧用户昵称、状态与四个板块保留，新增校区/头像为空，更新时间有效 |

本机尚未安装当前 Playwright 所需的 Chromium，下载较慢后中止。本轮浏览器检查使用已安装的 Chrome，经 /tmp 临时配置指定 channel；仓库 Playwright 配置与 CI 安装 Chromium 的步骤未改动。该记录不代表远端 CI 已通过。

### 头像扩展验证（2026-12-11）

- 后端 verify：10 项单元测试、42 项 MySQL 集成测试通过，含真实 HTTP 的 2 MiB 文件／3 MiB 请求上限、图片重编码、权限、旧图保留和事务回滚；构建及 JaCoCo 报告成功。
- 前端：18 项测试、TypeScript 检查、生产构建通过；头像预览／取消、保存成功后同步共享状态、失败保留原图及默认图恢复均有验证。
- Playwright：本机 Chrome 下 5 项通过，包含头像预览、取消、上传、顶部与资料页一致、刷新／再次登录保留、退出后读取拒绝及手机布局；独立 5174/8081 服务和测试库，不使用开发库。
- 迁移：空库 V1—V4 成功；另建 V3 数据库保存原昵称、校区及外部头像后升级 V4，原值保留；V3 文件未改写。
- 部署：项目指定 nginx:1.28-alpine 的 nginx -t 通过，头像专用请求上限已配套调整。

本分支同时将默认开发数据库主机改为 127.0.0.1，与 Compose 的 IPv4 端口绑定一致。手动测试先确保 db 服务健康，再重启 dev 后端以执行 V4。当时的头像端到端验收使用开发会话，上文 OAuth 分支协调仅保留过程记录。

按[邮箱认证变更](../requirements/changes/CR-2026-12-31-email-auth.md)，新注册账号默认显示头像图标。EmailAuthIT 覆盖密码重登保留昵称和重置撤销旧会话。头像、校区、会员期限和管理授权的完整对照按[找回密码场景 SC-19-06](../requirements/use-cases-and-scenarios.md#32-uc-19-邮箱验证找回密码)另行核验。
