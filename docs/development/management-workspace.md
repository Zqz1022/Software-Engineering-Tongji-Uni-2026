# 用户界面与管理工作台

## 1. 布局与账号

前端仍为一个 Vue 工程，共用登录、本站会话、API client 和 Spring Boot 后端。版主是拥有板块授权的用户，管理员拥有全站管理授权。进入工作台不重新登录，也不创建另一套账号。

- AppLayout：广场、聊天、VIP、系统消息、个人资料和我的举报。
- ManagementLayout：版主与管理员共用的管理工作台，提供独立管理导航、授权范围、账号菜单和返回论坛入口。
- AuthenticatedLayout：两种布局的共同父级，维护聊天连接和系统消息订阅；切换布局不重建连接或清空未读状态，退出登录统一清理。

版主头像菜单显示“版主工作台”，管理员显示“管理后台”；同时具有两种授权时优先显示管理员入口。普通用户和仅有 VIP 权益的用户不显示管理入口。论坛中的“管理帖子／管理评论”保留，仍按板块授权展示与执行。

## 2. 路由与导航

| 页面 | 布局 | 访问条件 | 交付状态 |
| --- | --- | --- | --- |
| /reports、/reports/:reportId 我的举报 | AppLayout | 正常登录账号，仅本人记录 | US-15 已实现 |
| /moderation 公开举报队列 | ManagementLayout | 正常版主或管理员；版主限授权板块，管理员全站 | US-16 已实现 |
| /moderation/reports/:targetType/:targetId 举报详情 | ManagementLayout | 后端另核验该对象当前所属板块 | US-16 已实现 |
| /moderation/actions 处理记录；/moderation/content/:targetType/:targetId 内容详情与恢复 | ManagementLayout | 版主限当前授权板块，管理员全站公开内容 | US-16 已实现 |
| /admin 管理概览；/admin/users、boards、message-reports、audit | ManagementLayout | 正常管理员；私信详情核验正常管理员权限 | US-17 第一阶段已实现 |
| /admin/membership/plans、/admin/membership/orders 套餐与订单 | ManagementLayout | 正常管理员，订单仅只读 | US-17 会员运营增量已实现 |
| /forbidden 无权访问 | AppLayout | 正常登录账号 | 本次新增 |

版主工作台提供公开举报和处理记录；管理员工作台另提供管理概览，复用相同的公开举报、处理记录及恢复页面。板块范围来自 /auth/permissions；名称由 /boards 匹配，停用或无法读取名称时显示板块编号，不能据此推断授权消失。

US-17 第一阶段已增加 /admin/users、/admin/boards、/admin/message-reports（及 /:reportId 详情）、/admin/audit，复用 ManagementLayout。用户与角色页支持查看和调整 VIP 期限；套餐维护与充值订单查询已接入导航，详见 [会员运营增量](us17-membership-operations.md)。私信证据限正常管理员；公开举报页面不加载私信证据。接口、联调账号和验收见 [US-17](us17-administration.md)。

## 3. 权限与异常行为

进入受保护路由时刷新会话、资料与权限。未登录／会话失效进入登录页；正常账号无对应管理权限时进入“无权访问”页。版主不能直接访问 /admin；管理员无需额外板块授权即可访问公开举报队列。

管理页面收到服务端 401／403 后清除失效权限及相关证据。共同父布局观察会话与权限：失去登录状态返回登录页，失去当前区域权限进入“无权访问”页并卸载管理页面。每次导航重新取权限；浏览器后退或刷新同样执行检查。权限变更最终以每个后端请求的授权结果为准。

布局与前端路由不是安全边界。后端继续逐次检查账号状态、板块范围与私信证据授权，并执行原有 CSRF、事务和审计规则。布局调整本身不更改接口；后续处理记录与恢复能力按[变更记录](../requirements/changes/CR-2026-12-22-us16-content-history.md)扩展公开治理接口，US-17 平台管理及私信接口、V13/V14 迁移见 [实施说明](us17-administration.md)。

## 4. 验收

1. 普通用户、仅有 VIP 权益的用户无管理入口；直达管理路由被拒绝，管理接口仍由后端拒绝越权。
2. 版主进入独立布局，只看到本人授权范围；举报队列、详情、处置与手机布局可用，帖子详情的快捷管理保留。
3. 管理员看到概览及全站公开举报、套餐维护和充值订单查询入口，没有无效菜单。
4. 返回论坛恢复普通导航；工作台可编辑本人账号、查看本人举报与退出；切换布局不重复启动聊天或通知订阅。
5. 权限撤回后导航被拒绝；管理接口返回权限错误时清理证据并离开工作台；退出后后退／直达管理地址均要求登录。

以下 2026-12-22 记录对应最初的 US-16 布局交付；US-17 业务和会员运营验证分别见上述开发说明。

## 5. 验证记录（2026-12-22）

- Node 22.23.1，pnpm 10.32.1；前端 `pnpm test` 通过 143 项测试（含新增 11 项布局与权限测试）；`pnpm build`、`pnpm api:check`、`pnpm format:check` 通过。
- Playwright 的 bootstrap、management、moderation、reports 共 9 个场景通过。使用 Chrome、临时前端 5183／后端 8082 和独立 MySQL 库；验证结束后已停止临时服务并清理临时库。
- 管理员浏览器场景仅以拦截 /auth/permissions 响应构造前端权限夹具，用于验证入口、布局和降权导航，不宣称验证 US-17 后端能力；普通用户及版主场景连接真实后端，未更改开发账号授权。
- 已查看桌面和 390px 手机截图；工作台布局无横向溢出，账号菜单、返回论坛、原举报流程与系统消息正常。新增浏览器场景位于 frontend/e2e/management.spec.ts。
