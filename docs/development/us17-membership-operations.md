# US-17：套餐维护与管理员订单查询

日期：2026-12-28。分支：feat/us17-membership-operations，从合入 VIP 支付、装扮、订单查询后的 main（7123b2a）创建。关联 [Issue #17](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/17)、[US-17](../requirements/user-stories.md#us-17)、[已有平台管理](us17-administration.md)及 [OpenAPI](../../contracts/openapi.yaml)。

删除增量依据：[CR-2026-12-28 删除已下架套餐](../requirements/changes/CR-2026-12-28-membership-plan-deletion.md)。

## 范围与入口

本次补齐原 US-17 保留的套餐维护与管理员订单只读查询。账号 VIP 到期时间调整继续在“用户与角色”中操作；它与购买套餐、支付和订单查询是独立能力。

| 入口 | 行为 |
| --- | --- |
| 管理后台 → VIP 套餐（/admin/membership/plans） | 展示全部套餐，包括下架项；新增、原位编辑名称/人民币价格/有效天数及上下架状态；删除已下架套餐 |
| 管理后台 → 充值订单（/admin/membership/orders） | 按下单时间及订单号倒序分页；输入完整订单号精确查询，在卡片内展开详情 |
| 用户与角色 → 查看充值订单 | 先按昵称找到账号，再查看该账号订单；可继续按订单号筛选，或切回全部订单 |
| 平台操作审计 → 对象类型 VIP 套餐 | 查看套餐操作人、时间、对象及理由 |

只有正常管理员可访问，服务端每次重新核对权限；普通用户、VIP、版主、受限管理员或已被撤权的旧会话均不能使用。前端权限失效时清除已加载的管理数据。管理员可只读查询其他管理员的订单，但既有“不能修改其他管理员账号权限及 VIP 期限”的保护不变。

## 套餐约束

- 新建表单默认下架，填写后可选择上架。名称去首尾空白后 1—60 字；人民币 0.01—1,000,000.00 元，最多两位小数，HTTP 使用整数分；时长 1—3650 天，每天沿用 24 小时定义。所有写操作必须填写 1—1000 字理由并携带 CSRF 请求头。接口拒绝缺字段、未知字段、非法币种、小数分及数值字符串。
- 管理端包含下架套餐，用户端只展示在售套餐。下架阻止创建新单；已经创建的订单，包括尚未付款的订单，继续按下单时名称、金额、币种和时长处理。相同下单请求重放仍得到原单。重新上架后新订单使用最新配置。
- 已下架套餐支持填写理由后删除；在售套餐拒绝删除（409 PLAN_NOT_DISABLED）。删除后从用户端及管理端列表移除，不可编辑或重新上架。数据库保留订单外键和历史引用，不修改账号会员期限、支付状态、已核验交易或发放记录；待支付旧订单仍可按原快照支付。重复删除返回 204，不重复记录审计；不存在的套餐返回 404。
- moderation.AdminService 编排事务，调用 membership.api.MembershipOperations，由 membership 写自己的表；不跨模块引用 Mapper。套餐写入和 CREATE_MEMBERSHIP_PLAN / UPDATE_MEMBERSHIP_PLAN / DELETE_MEMBERSHIP_PLAN 审计同事务，审计失败整笔回滚。
- 写操作按账号 → 套餐行 → 审计加锁。套餐更新用 FOR UPDATE，与下单保存快照用的 FOR SHARE 互斥；并发订单只可能取得完整旧配置或完整新配置。多个管理员的完整更新按锁序提交，后提交者生效。删除和编辑共用套餐行锁，删除后不能因旧表单重新上架；如果上架先完成，删除会被拒绝。这里不使用账号 VIP 人工改期的旧期限校验协议。

## 只读订单

GET /admin/membership/orders 接受 page、size、buyerId、orderId；默认第 1 页、20 条，每页最多 100 条。buyerId 和 orderId 精确匹配、取交集；未知、重复或非法参数拒绝，超出最后一页返回空列表及实际总条数。

返回原 Order 快照和 buyerId、buyerDisplayName（当前昵称），包含支付渠道、支付/发放状态、下单/支付截止/支付/发放时间以及本单发放后的期限。昵称经 UserDirectory.getBatch 批量取得；不返回平台交易凭据、原始回调报文或密钥。

页面详情展开在当前卡片内，显示北京时间，分页显示总页数和总条数。订单的 grantedUntil 是当时该单发放后的期限，不能当作账号当前期限；后续续费或人工改期可以使两者不同。页面没有“标记已支付”“发放会员”或支付按钮。刷新只读数据库，不触发渠道查单、订单关闭或补偿发放。

## 数据与正式部署

新增 [V17__membership_order_admin_index.sql](../../backend/src/main/resources/db/migration/V17__membership_order_admin_index.sql)，仅为全站倒序查询增加 membership_order(created_at,id) 索引。复用 V11 的套餐、订单表和按购买人索引，既有迁移保持不变。

删除增量使用 [V18__membership_plan_deletion.sql](../../backend/src/main/resources/db/migration/V18__membership_plan_deletion.sql) 增加 membership_plan.deleted_at 及“已删除套餐必须下架”的数据库约束。开发种子不会重新上架或复原已删除套餐；不改写 V11/V17。

正式迁移不插入演示套餐或开发管理员。完成真实身份接入及管理员初始化后，可在管理端创建正式套餐；真实支付渠道仍需相应商户资质、凭据和回调配置。已有管理员初始化命令的真实身份成功路径验收仍依赖 US-01/US-21 的部署接入，不能以开发身份验证替代。

## 手动验收

1. 按 README 启动 dev 服务，以开发管理员一登录，从头像菜单进入管理后台。在“VIP 套餐”创建一个下架套餐，验证普通用户的 VIP 页不可见；编辑并上架后可见。
2. 普通用户对该套餐创建待支付订单。管理员更改价格和天数并下架；普通用户不能再购买新单，已创建订单仍显示原价及原时长。旧单支付仍按原时长发放且重复通知不叠加，由下文 MembershipOperationsPaymentIT 的可信支付夹具验证；无需在页面上伪造支付成功。
3. 在“用户与角色”搜索该购买人，点击“查看充值订单”；输入旧单订单号，检查原价、支付/发放状态及全部时间。查看别的购买人和订单组合应为空，清除账号筛选后恢复全站查询。
4. 编辑卡片在原位展开，成功通知短暂显示；空订单列表仍显示共 1 页。手机宽度下表单及订单号不造成横向溢出，筛选按钮与输入框对齐。
5. 将套餐下架后点击“删除套餐”，在当前卡片填写理由并确认；套餐从列表移除，旧订单仍能查询。取消不删除；已重新上架的套餐不能被旧删除表单删除。
6. 在审计页筛选 VIP 套餐，核对操作人、创建/更新动作、对象、时间和理由。普通账号直达两个管理地址或 API 应被拒绝。

## 自动化验证入口

- MembershipOperationsQueryTest：严格筛选参数、分页上限和偏移计算。
- MembershipOperationsIT：套餐上下架、冻结历史快照、审计及故障回滚、权限/CSRF/输入校验、全站与购买人交集查询、稳定分页、纯只读，以及并发下单/套餐编辑。
- MembershipOperationsPaymentIT：套餐改价并下架之后，旧单可信支付仍按原价原时长发放；管理员读到正确成功状态；通知重放不改变原发放记录。
- AdminMembershipPages.test.ts：原位编辑、精确金额换算、无效表单、保存失败/取消、筛选/分页、撤权清理与过期异步响应隔离。
- membership-administration.spec.ts：真实前后端的套餐创建、下单、改价/下架、账号查单、审计以及桌面/手机布局。


## 初版验证记录（bd72325）

- 隔离环境：单独的 Compose 项目 see2026-us17-ops，仅启动 test-db（MySQL 8.4.8，3308），不启动或修改日常开发数据库。后端集成测试使用 campus_forum_test，浏览器另用 campus_forum_us17_browser。
- 后端在 backend 执行 ./mvnw -q -Djava.awt.headless=true verify：99 项单元测试、263 项集成测试全部通过，无失败或跳过。包含本次新增 2 项参数单元测试、6 项管理集成测试及 1 项支付跨模块集成测试。
- 前端使用 Node 22.23.1、pnpm 10.32.1，在 frontend 执行 pnpm test：27 个文件、256 项测试通过。pnpm build、pnpm typecheck、pnpm api:check、pnpm format:check 均通过。
- 浏览器临时前端 5183、后端 8082，开发身份与支付测试适配器，Chrome、2 workers、0 retries，完整套件 48 项通过。专项截图确认桌面控件对齐、390px 手机无横向溢出、原位编辑与详情展开。旧“充值订单开发中”断言已改为检查实际入口。
- 两个隔离库均从空库执行 V1—V17 及 dev/test 种子成功；V17 仅新增索引，不改写原有 V1—V16 迁移。测试使用本地支付夹具，不代表真实商户支付或真实身份初始化已完成部署验收。

## 删除增量验证记录（2026-12-28）

- 为避免占用已运行的开发数据库，本轮使用独立 Compose 项目 see2026-us17-delete，MySQL 端口 3318。V1—V18 在测试库和浏览器库迁移成功，原 3307/3308 数据库保持不变。
- 后端执行 TEST_DB_URL='jdbc:mysql://127.0.0.1:3318/campus_forum_test?connectionTimeZone=UTC' ./mvnw -q -Djava.awt.headless=true verify；修正同事务内 JdbcTemplate 撤权夹具的 MyBatis 缓存，以及 MySQL CHECK 异常类型断言后，使用 -Dit.test=MembershipOperationsIT,MembershipOperationsPaymentIT 复测，12 项专项全部通过。最终报告合计 99 项单元、268 项集成测试通过，无跳过。新增 4 项删除集成测试与 1 项删除后旧单支付测试；覆盖在售拒绝、缺理由/越权/CSRF、重复与并发删除、审计回滚、删除与上架竞争、数据库不能启用已删除行，以及历史订单和支付发放保留。
- 前端 pnpm test：27 个文件、258 项测试通过；pnpm build、pnpm api:check、pnpm format:check 通过。新增 2 项页面测试覆盖下架删除入口、原位确认、取消/必填理由、删除后移除，以及另一管理员重新上架后的冲突刷新。
- 浏览器仅复测受影响的 membership-administration.spec.ts，Chrome 1 项通过；真实前后端完成创建→下单→改价/下架→删除→查询旧单→查看审计。390px 手机删除确认截图已检查，无横向溢出。支付成功及幂等由服务端可信测试夹具验证，没有调用真实支付渠道。
