# 私聊、历史与可靠性实现

负责人：revival-of-hope（周禹佟）。对应总任务 #10、US-10/#26、US-11/#27、US-12/#28、US-13/#29、US-14/#30、US-18/#31、US-20/#32。

US-02 PR #50 已于 2026-12-14 合入 main。根据 #51 的拆分评审及作者最多五个 PR 的安排，原有整体实现整理为五个有依赖的功能 PR：#56 后端领域、V5 迁移与 HTTP，#57 WebSocket，#58 前端客户端与状态同步，#59 聊天页面与作者入口，#60 浏览器/性能验收与文档。第一条基于 main，其余条目以紧邻的上一条分支为 base，依次合并并调整到 main；每条只展示自身改动。原 #51 保留讨论记录，由这五条替代，不重复合并。Issue 保持开放，完整功能与最终跨模块验收应按实际完成情况区分。

## 功能与接口

沿用现有 AppLayout、Pinia 会话和公共 CSRF 客户端。`/chat` 显示本人会话，`/chat/:conversationId` 显示历史和发送区；`/users/:userId` 提供最小公共资料与私聊入口，主页装扮仍由 US-25 负责。`StartChatButton.vue` 接收 `targetUserId`，供论坛作者和评论入口复用；论坛负责人接入真实帖子作者后，才能完成 US-10 的最终跨模块验收。

OpenAPI 中 chat 的 11 个操作标记为 implemented，并重新生成前端类型。创建/读取会话、历史、消息发送、已读、拉黑列表与拉黑解除、一次性票据、只读 WebSocket 均已实现。数据迁移为 `V5__reliable_chat.sql`，新增 chat 模块六张表；依赖 #50 的 V3/V4，不改写既有迁移。

- 会话按排序后的双方 ID 唯一，接收者离线仍可创建；自聊、受限账号和双向拉黑拒绝。非参与者读取/发送/标读统一 404。
- 发送保留原文，按 Unicode 码点限制 1—2000，拒绝纯空白。发送者取会话身份，不能指定 senderId。CSRF 与未知字段由现有安全链/JSON 策略验证。
- 账号锁按 ID 升序取得，再锁会话。私聊写事务使用 READ_COMMITTED，避免等待账号锁前创建的旧快照破坏并发去重；瞬时数据库异常最多尝试三次。
- `(sender_id,client_request_id)` 全局唯一；同键同会话同原文返回原消息，不同内容/会话 409。重试仍先验证当前发送权限。sequence、永久消息、双方 outbox 同事务，失败回滚，不把未提交写入当成功。
- 已读位置单调前进，不能超过会话当前 sequence，只统计对方消息。拉黑只删除本人方向的关系，双方存在任一方向拉黑就不能发新消息，原历史保留。
- 后台收取不标读；仅当前会话已渲染且页面可见时确认已读。跨标签读取服务端权威计数，不能用最新50条本地窗口推算完整未读数；旧响应、旧连接与旧错误受账号 generation 隔离。
- `ChatAccess.canOpen` 供作者入口判定；`ChatEvidence.snapshotReceived` 仅返回本人收到的 1—20 条指定消息，限同一发送者/会话，不提供任意整段会话读取。US-15 已通过聊天页的「举报消息」入口接入，证据只包含用户勾选的收到消息，见[举报开发说明](us15-reports.md)。

## 实时推送与恢复

沿用 [chat-events.md](../../contracts/chat-events.md) 的事件格式：HTTP 保存确认，WebSocket 只推送；客户端业务文本/二进制帧关闭 1008。握手要求已登录 SESSION、有效账号、准确 Origin、`campus-chat.v1`、绑定同一用户和 HTTP 会话的30秒一次性随机票据；数据库仅存票据与会话 ID 的 SHA-256。

outbox 每200ms处理，事件 ID 保持不变；每帧重新读取持久 HTTP 会话、账号与参与关系，退出/过期4401、受限4403；20秒心跳不保存或延长 HTTP 会话。已投递事件24小时后清理，永久消息不删除。Nginx 访问日志省略查询字符串，避免记下握手票据。

客户端握手后监听并缓冲事件，再按 id ASC 扫描全部会话；已加载会话从最后连续 sequence 分页补齐，固定首轮 highWatermark，合并后去重。见到7而缺6不会把恢复游标推进到7。首次仅取最新窗口，旧历史通过 beforeSequence 继续加载；每30秒补齐末条遗漏，不能把这个轮询作为 US-20 正常延迟达标依据。断线按1/2/4/8/16/30秒加抖动重连，45秒静默主动重建连接，online 可立即尝试。

单实例连接注册表和 outbox 是本增量边界；不能直接启动多实例假设连接共享。生产需 `APP_PUBLIC_ORIGIN` 精确匹配实际 HTTPS 来源，已同步 deploy/compose.yaml、.env.example 和说明。改本地前端端口时也应设置该变量。

## 本地演示步骤（可直接复制到后续 PR comment）

1. 按 README 启动 MySQL、dev 后端和前端；窗口 A 登录开发用户一，窗口 B 用独立浏览器上下文登录开发用户二。
2. A 访问 `/users/1002`，点击「私聊」，记录 `/chat/{id}`；重复从同一入口打开仍为同一会话。本人主页禁用自聊，直接请求也拒绝。
3. B 进入聊天；A 发中文、换行和 emoji，B 在线显示。刷新、退出再登录，历史仍在；HTML 字符串只显示文字，不执行。
4. B 留在会话列表，A 发消息，查看未读；B 打开会话并完成显示后未读清除，另一标签同步更新。后台收取不清空未读。
5. B 拉黑 A，双方输入区禁用，直接 HTTP 发送也拒绝，历史可见；B 解除后恢复。双方都拉黑时仅解除一方仍不能发送。
6. 用浏览器测试注入 HTTP 确认丢失，固定键重试只产生一条消息；接收者离线期间发送超过一页，重连后按序补齐且无重复。另以第三账号请求同一会话，服务端返回404。
7. 保留桌面/手机截图、实际命令输出和负载原始报告，附在后续 PR comment；不得用本文步骤文字代替实际结果。

## 检查与复现

常规检查沿用 README：后端 `./mvnw verify`；前端 `pnpm format:check`、`pnpm api:check`、`pnpm typecheck`、`pnpm test`、`pnpm build`；后端运行后 `pnpm test:e2e`。本机已有 Chrome 时可设置 `PLAYWRIGHT_CHANNEL=chrome`，CI 默认保持 Playwright Chromium。测试包含真实 MySQL 并发、事务故障回滚、HTTP权限、真实 WebSocket 握手与会话撤销；前端覆盖旧账号响应/错误/连接、乱序和分页窗口未读竞态。

US-20 需另行完整运行，短运行只能调试，脚本不会把短运行标为验收通过。先停用占用8080的普通后端，并确保3308是本项目的隔离 `campus_forum_test`，不要与集成测试同时运行。

PowerShell 终端一在 backend：

```powershell
./mvnw.cmd test-compile dependency:build-classpath '-Dmdep.outputFile=target/test-classpath.txt' '-DincludeScope=test'
$testClasspath = 'target/test-classes;target/classes;' + (Get-Content target/test-classpath.txt -Raw).Trim()
$env:TEST_DB_URL = 'jdbc:mysql://127.0.0.1:3308/campus_forum_test?connectionTimeZone=UTC'
java -cp $testClasspath cn.edu.tongji.campusforum.ChatLoadHarness --server.port=8080
```

此 main 只存在于 test classpath，先于 Flyway 校验数据库 URL 和实际库名，只接受本地3308测试库；建立20个独立普通账号与持久会话，输出 `backend/target/chat-load-sessions.json`。该文件含测试会话，禁止提交或作为报告发布；没有增加 HTTP 登录入口，也不改变 dev/prod 登录策略。

终端二在 frontend 启动 `pnpm dev`，终端三同目录执行 `pnpm test:chat-load`。默认20用户、5条/秒、300秒。`CHAT_LOAD_SECONDS` 可用于短调试；正式验收必须300。`CHAT_LOAD_OUTPUT` 可以指定报告目录；正常输出到 `docs/development/evidence/chat-load/`。

测量统一使用控制器单调时钟：HTTP发送前→接收页 DOM 插入、双动画帧和消息可见区域检查；保留失败、超时及未显示样本，不能只统计成功请求。报告含1500条原始样本、P95、HTTP失败、历史丢失/重复与DOM重复核对、环境信息和接收页面截图。实际结果见生成的 summary.json；尚未运行或失败时不得填写达标。

## 合并前协作与关闭条件

1. 负责人已自行完成 PR #50 的 approve；本功能仍需非作者成员评审，不把 AI 静态审查当作人工验收。
2. 向组长报告 AccountPolicy.lockUsers 依赖缺口及本次最小补齐；管理授权仍待治理故事。与成员确认 V5 号及 `/users/:userId` 主页路由接入方式。
3. #50 已合入；本系列从最新 main 开始，不重新提交 US-02。按 #56→#57→#58→#59→#60 顺序评审/合并；若使用 squash 合并，应先将后续分支重放到更新后的 main 再调整 base，避免重复显示前置改动。
4. 与论坛负责人用真实帖子/评论作者接入 StartChatButton、ChatAccess；与治理负责人联调 ChatEvidence/举报。邮箱注册及重置后的会话／私聊版本校验按[认证追溯](email-auth-traceability.md)回归。
5. 功能 PR 按上面的操作步骤提供 comment 和截图，记录真实测试结果、CI及AI使用；未完成跨模块验收时使用 `Refs #26 ... #32`。非作者评审、必需 CI 和合并均完成后才关闭对应 Issue；本地测试通过不等于 Issue 已完成关闭。

AI 使用：OpenAI Codex 辅助实现、测试、审查与整理；人工复核应覆盖权限、迁移和实际双窗口操作，不把 AI 审查伪称本人已完成手工测试。2026-12-11 的原始验证结果保留如下；2026-12-14 拆分后的检查以各条 PR 的实际运行记录与 Checks 为准，不把旧性能数据描述成重新压测。

## 本次本地验证记录（2026-12-11）

- Java 21.0.10，Node 22.23.1，pnpm 10.32.1，MySQL 8.4.8，Chrome 158.0.8127.108。
- 后端完整 verify：15 项单元测试、63 项 MySQL/WebSocket 集成测试，零失败、零跳过，打包成功。
- 前端：30 项单元测试；format:check、api:check、typecheck、build 通过。
- 浏览器：7 项通过，含桌面/手机、作者资料入口、拉黑、确认丢失重试、105 条离线补齐及多标签同步。
- 空库 V1→V5、带原用户资料的 V2→V5、Flyway validate 均通过。
- US-20：20 个独立用户，5 条/秒，300 秒，1500 条；接收页面显示 P95 **256.66 ms**；失败 0、丢失 0、持久重复 0、DOM 重复 0。1500 条均持久保存且接收页面显示。
- 原始环境及样本：[summary.json](evidence/chat-load/summary.json)、[samples.json](evidence/chat-load/samples.json)。测量方法及单实例、本机网络边界见上文；这不是远端部署性能或真实渠道认证的验收。
- 本功能通过独立 PR 提交评审，Issue 保持开放。真实论坛作者入口仍待其他成员实现后联调，远端 CI 以 PR Checks 为准，非作者人工评审与合并另行完成。

## 浏览器演示截图

图中为 dev/test 模拟账号及自动化验收文本；HTML 字符串按纯文本显示。

![桌面私聊与历史](evidence/chat-flow/chat-desktop.png)

![手机私聊布局](evidence/chat-flow/chat-mobile.png)
