# 私聊事件协议 v1

负责人周禹佟；对应 US-10—14、18—21、SRS BR-03、05—08。HTTP 接口见 [OpenAPI](openapi.yaml)，事件载荷见 [JSON Schema](chat-events.schema.json)，可用样例见 [examples](chat-events.examples.json)。私聊后端已实现本协议，覆盖同源建连、一次性票据、会话复核与持久事件投递；完整使用及验收见 [私聊实现说明](../docs/development/chat.md)。实现状态不代表远端合并或故事已关闭。

## 1. 建连和身份

1. 已登录客户端携带 CSRF 调用 POST /api/v1/chat/socket-tickets，获得 30 秒一次性票据。
2. 浏览器使用本站同源 wss://主机/api/v1/chat/events?ticket=…，子协议为 campus-chat.v1；本机 dev 可用 ws。握手自然携带 SESSION Cookie。反向代理保留 Upgrade、Connection 与原始 Origin。
3. 服务端同时校验会话、账号正常、Origin 与 APP_PUBLIC_ORIGIN 完全相同、票据绑定同一用户/会话且未过期未消费。校验和消费原子完成；拒绝来源为空/null、跨源、错误子协议或票据重复。HTTP 401/403 返回前不升级。
4. URL 票据只用于握手，不是可长期持有的登录 token；在代理访问日志去除 query，应用不打印完整 URL。禁止把 SESSION、密码或验证码放在 URL。

每次推送前重新检查数据库中的 SESSION/账号状态及事件目标的参与关系，不能仅靠建连时的 Principal。退出、会话过期或账号受限时关闭连接。邮箱账号还须核对凭据版本。[重置密码](../docs/requirements/use-cases-and-scenarios.md#32-uc-19-邮箱验证找回密码)后，旧连接在下次鉴权或心跳时以 4401 关闭，即使并发保存了旧会话也不能继续接收业务事件。任何业务数据都必须先校验再发送。后台 WebSocket 心跳不延长 HTTP 会话有效期。

## 2. 消息与事件

发送消息使用 HTTP POST /chat/conversations/{id}/messages，HTTP Message 响应即保存确认；保存未提交不得返回成功。WebSocket 为只读推送，不接受 send/read 等业务命令，收到客户端业务文本帧以 1008 关闭。协议 ping/pong 由库处理。

| type                 | payload                                       | 接收范围与处理                                                                                                          |
| -------------------- | --------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------- |
| message.created      | OpenAPI Message 的同形对象                    | 该会话两个参与者的有效连接；按 message.id 去重，按 conversationId+sequence 排序；发送端 HTTP 与推送谁先到都只有一条展示 |
| read.updated         | conversationId、readUpToSequence、unreadCount | 仅更新已读者本人的连接，用于多标签页同步；客户端取已读位置 max，不把乱序旧事件回退；必要时刷新会话                      |
| conversation.changed | conversationId                                | 会话参与者；创建、拉黑/解除后通知刷新 Conversation，不公开谁拉黑了谁；blockedByMe 只读自己的关系                        |
| heartbeat            | 空对象                                        | 每 20 秒发送；用于 liveness，不承载身份或业务内容                                                                       |

统一 envelope 为 eventId（UUID）、type、occurredAt（UTC）、payload。持久事件 eventId 来自 outbox，重发不改变 ID；不同接收者可有不同 outbox ID。Message 结构与 OpenAPI 同步维护，不能增加客户端可指定的 senderId 写入口。

不承诺 WebSocket 全局顺序或恰好一次；客户端按实体标识去重，旧的已读事件不覆盖新状态。未知事件 type 忽略并记不含正文的诊断，不能因此中断 HTTP 历史恢复。

## 3. 断线与历史恢复算法

会话内 sequence 从 1 连续增长，保存与分配同事务。客户端维护每个会话“已连续取得的 sequence”，不能仅把见到的最大号当成恢复游标；若收到 7 而缺少 6，游标保持 5 并触发补齐。

- 首次打开：不传 before/after，返回最新 limit（默认 50，最大 100）条，items 升序；highWatermark 为读取时最新已提交 sequence；如果存在更老记录，hasMore=true、nextBeforeSequence=本页最小 sequence。页面顶部继续取 beforeSequence，始终不把未加载的旧历史当作丢失。
- beforeSequence：取严格小于游标的最近 limit 条，再升序输出；nextBeforeSequence 仅当更早历史存在时有值；nextAfterSequence=null。空窗口两游标 null、hasMore=false。
- 重连：先完成握手、立即开始监听并缓冲新事件，再 GET 本人会话列表，按稳定 id ASC 扫描所有页。对已加载会话从最后连续位置请求 afterSequence；首次响应的 highWatermark 固定本轮上界，后续请求同时带 throughSequence=该值。
- afterSequence：取 (after,highWatermark] 内最早 limit 条，升序返回；hasMore=true 时 nextAfterSequence=本页最大 sequence，并持续请求。throughSequence 必须不小于 after 且不大于当前 lastSequence，否则 400；空会话 highWatermark=0。
- 扫描期间发现的新会话先取最新窗口，记录返回的高水位；本地已有窗口的恢复必须补齐到该会话高水位，不能用“最新 50 条”跳过长时间离线的缺口。完成历史补齐后，将缓冲事件按 sequence 合并、去重，再恢复实时显示。握手之后建立的新会话由事件提示；每次重新连接均重复扫描。
- before 历史和 after 恢复结果不替代已读确认。只有用户实际进入会话且消息已显示，才 PUT read；后台收取或心跳不清空未读。

单实例 outbox 异步轮询 200ms；数据库永久消息为最终恢复来源。若网络漏事件、出现 sequence 缺口，立即按上述 HTTP 算法补齐；即便 WebSocket 保持连接，也每 30 秒刷新会话列表，对变化的 lastSequence 补齐（不自动标读），用于修复无后续事件可触发的末条遗漏。该轮询不作为 US-20 正常时延达标手段。

## 4. 重连和关闭

连续 45 秒没有心跳或事件则主动断开；重连等待 1/2/4/8/16/30 秒并加入 0—500ms 抖动，每次重新取得票据。网络恢复立即可重试一次；不要重复复用已消费的票据。重发消息保留原 clientRequestId 和原文，只在用户发起一条新消息时生成新键。

| 关闭码    | 行为                                             |
| --------- | ------------------------------------------------ |
| 1000      | 正常离开/退出，页面不继续重连                    |
| 1008      | 不支持的业务帧或协议违规，停止循环重试并显示错误 |
| 1011/1006 | 服务或网络中断，退避重连及历史恢复               |
| 4401      | 会话无效，回登录页，不继续取得票据               |
| 4403      | 账号不可用，停止重连，显示拒绝原因               |

握手中的 401/403 按上述认证/授权失败处理。拉黑不会关闭参与者读取历史的资格；canSend=false，输入区提示不可发送。发送、拉黑、账号限制的并发先后按数据设计的用户行锁判定。

## 5. 验证

必须包含 HTTP 保存成功但响应丢失、重复推送、重连超过一页历史、事件乱序、消息 2000/2001 码点、并发读取、新拉黑、会话过期和第三人握手/读取拒绝。测试示例 JSON 仅验证载荷，不代替跨数据库/浏览器的持久化和授权测试。性能按 US-20：20 用户、5 条/秒、5 分钟，1500 条唯一消息，发送到接收页面显示 P95≤1秒，不能只测 HTTP 或 WebSocket 入队耗时。
