# US-22 选择 VIP 套餐与创建订单

李灏文负责 [Issue #33](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/33)，归入 [VIP 分工 #11](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/11)。验收依据为 [US-22](../requirements/user-stories.md#us-22)、[FR-20、BR-10 和 CON-06](../requirements/software-requirements-specification.md#fr-20-选择套餐并创建订单)、[UC-20](../requirements/use-cases-and-scenarios.md) 以及[验收清单](acceptance-matrix.md)。分支 `feat/us22-vip-orders` 从合入 #71 后的 `main`（`79a2ee5`）创建。

本轮交付到生成本人待支付订单。调用支付平台、查单与发放权益由后续故事接入。管理端套餐维护和授权查单仍需与 [US-17](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/17) 协作。

## 手动验收

按[开发指南](README.md)启动独立 MySQL、dev 后端和前端。使用全新联调库及默认模式开关。不要在共享库或部署环境运行测试。

1. 用普通联调账号 1001 登录，从顶部进入“VIP”。页面显示[演示套餐](../../backend/src/main/resources/db/dev/R__membership_plans.sql)的价格和时长。未选渠道时不能提交。
2. 选择季度会员和支付宝，确认账号、90 天和 ¥27.00。点击“创建订单”，核对网络请求只含 `planId`、`channel`、`clientRequestId`。响应为 201，页面显示同一个订单号、服务端套餐快照及相差 30 分钟的北京时间。状态为“待支付 · 权益未发放”。
3. 点击“返回套餐”，用手机宽度选择月度会员与微信支付，再次提交。应得到新订单，金额 ¥10.00，时长 30 天。两次下单均不会扣款或改变会员资格。
4. 读取[本人资料](us02-profile.md) `GET /api/v1/users/me/profile`，普通账号的 `membership.active` 仍为 false，`membership.expiresAt` 仍为空。订单的支付截止时间与账号的会员到期时间相互独立。
5. 在独立联调库按回执中的订单号核对归属和快照。改价、下架、并发、未登录和篡改场景由下方集成测试验证。

```sql
SELECT buyer_id, channel, plan_name, price_fen, currency, duration_days,
       payment_status, grant_status, created_at, expires_at
FROM membership_order WHERE id = '<回执中的订单号>';
```

## 契约和一致性

[OpenAPI](../../contracts/openapi.yaml) 和[接口说明](../../contracts/api-reference.md)的三个操作均使用现有会话，并要求账号正常。路径前缀为 `/api/v1`。

| 接口 | 正常行为 | 拒绝与边界 |
| --- | --- | --- |
| `GET /membership/plans` | 只返回在售套餐，按 ID 升序排列 | 空目录时页面提供刷新，不能下单 |
| `GET /membership/payment-options` | 分别返回支付宝、微信支付的桌面和移动能力 | 页面宽度不超过 760 像素时用移动模式，切换后清除已不可用的选项 |
| `POST /membership/orders` | 会话决定购买人，写请求校验 CSRF，首次创建和同参重试均返回 201 | 额外字段、查询参数或无效输入返回 400，无会话或受限分别返回 401 或 403，套餐不存在或下架返回 404，渠道两种模式均关闭返回 503 |

- [V11](../../backend/src/main/resources/db/migration/V11__membership_plans_and_orders.sql) 在 V10 后增加 `membership_plan` 和 `membership_order`。演示数据仅随 dev/test 加载，保留已有同 ID 套餐。四个[模式开关](external-integrations.md)可独立关闭。部署环境默认全部关闭，真实适配器交付前显式启用会拒绝启动。
- [下单服务](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipOrderService.java)在事务中先锁定购买人并复核状态，再按购买人和规范化 UUID 查重。同键改套餐或渠道返回 409。同参重试优先读取原单，后续调价、下架或停用渠道都不改写原单。数据库唯一键限制同一购买人的同一请求只能生成一行。
- 新订单对在售套餐加共享锁，将名称、人民币分、币种和按固定 24 小时计算的天数复制到订单。时间以 UTC 毫秒记录，初始状态为 `PENDING` 和 `NOT_GRANTED`。写入或回读失败时回滚，遇到瞬态数据库错误时按原键最多尝试三次。
- [前端](../../frontend/src/modules/membership/useVipOrder.ts)在提交期间禁用重复操作。网络中断或服务端结果不明时，当前标签页按账号保存三个请求字段。刷新后需用户点击“重试原请求”，不会自动重新下单。禁止浏览器存储时仅支持当前页面内重试。“放弃重试，重新选择”只清除本地请求，已创建的订单仍然保留。

## 自动化验证

- 在 `backend/` 执行 `.\mvnw.cmd -B -ntp verify`。[会员测试](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/)覆盖合法输入、受限账号、CSRF、伪造价格或购买人、下架与调价、不同购买人复用请求号、并发去重、数据库约束、写后回滚和有限重试。
- 在 `frontend/` 依次执行 `pnpm install --frozen-lockfile`、`pnpm api:generate`、`pnpm api:check`、`pnpm format:check`、`pnpm typecheck`、`pnpm test --maxWorkers=2` 和 `pnpm build`。[组件测试](../../frontend/src/modules/membership/VipPage.test.ts)覆盖选项、分币展示、加载和错误、账号切换与迟到响应。
- dev 后端启动后，在 `frontend/` 执行 `pnpm test:e2e membership.spec.ts --workers=1 --trace=off`。[浏览器专项](../../frontend/e2e/membership.spec.ts)包含服务端已创建订单但浏览器丢失响应的场景，刷新后重试应取回相同订单。极限尺寸用例替换套餐及渠道列表，其余下单请求均连接实际后端。截图生成在 `frontend/test-results/`。

## 2026-12-22 本地记录

使用 Windows、Java 21、MySQL 8.4.8、Node.js 22.23.1、pnpm 10.32.1 和 Chrome 159。集成测试、浏览器和升级检查使用各自独立的数据库。

- 本机工作区路径含连续感叹号，Maven 在原路径解析资源失败。将后端构建输入复制到不含感叹号的临时目录，逐文件核对 SHA-256 后执行 `.\mvnw.cmd -B -ntp -o verify`。39 项单元测试和 183 项集成测试通过，打包成功。JaCoCo 在 `membership` 和 `membership.api` 两个包合计覆盖 86/86 行和 54/54 个分支。
- 验证空库迁移、V10 升至 V11 及仅使用正式迁移的 V2 升至 V11。升级后保留原有用户和四个板块，正式迁移未写入演示套餐或订单。
- 前端格式、契约、类型检查及生产构建通过。18 个测试文件共 163 项 Vitest 用例通过。
- 独立联调库中，账号 1001 的支付宝和微信支付订单各一行，两笔均为待支付且未发放，截止时间均为创建后 30 分钟。依次登录 1001 至 1004，资料接口均返回 `membership.active=false`、`expiresAt=null`。另有集成用例核对已有会员下单不会延长期限。
- 在另一联调库用账号 1001 的两个独立会话并发提交。同一请求号、套餐和渠道得到两次 201，返回的订单完全一致。再用一个新请求号同时提交两种渠道，得到一次 201 和一次 409，错误码为 `IDEMPOTENCY_CONFLICT`。资料仍显示会员无效。
- 首轮双进程全站回归通过 37/39，私聊离线同步超时，US-08 在清除 Cookie 后重新登录时导航中断。第二轮单进程通过 38/39，US-06 重登时发生同类中断。三项分别复测通过。保留原有断言与超时设置，未修改论坛和私聊代码。
- 最终在空库迁移后，设置 `PLAYWRIGHT_CHANNEL=chrome` 和 `API_PROXY_TARGET=http://127.0.0.1:8087`，运行 `pnpm test:e2e --workers=1 --trace=off`。39 项全部一次通过，包含 4 项 US-22。已核对桌面及 375 像素手机截图，320、375、768 像素边界用例通过。报告位于 `frontend/playwright-report/index.html`。

OpenAI Codex 辅助梳理需求、实现、测试和整理证据。人工复核建议对照浏览器请求、响应和数据库记录，重点核对购买人、价格来源与重试后的订单数。本地验证未连接真实支付平台，也未执行远端 CI 或非作者评审。
