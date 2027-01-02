# 分析类 CRC 卡

本次认证修订依据 [CR-2026-12-31](../../docs/requirements/changes/CR-2026-12-31-email-auth.md)，文档与模型已通过 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) 合入。第 5 课及 US-02 的评审签字只对应当时版本。

版本 1.2，2026-12-31；依据 SRS 1.1 与 [US-02 头像变更](../../docs/requirements/changes/CR-2026-12-11-us02-avatar.md)。配套[需求分析规约](../../docs/requirements/requirements-analysis-specification.md)及[追溯矩阵 v1.2](traceability.md)。

CRC 指 Class（类）、Responsibility（职责）、Collaborator（协作对象）。下表每行是一张表格式 CRC 卡，共 26 张；类名与分析类图一致。沿需求链接可以找到用例、状态及顺序图；标为引用的类只在所属分析包保留一张卡。

### 登录与论坛

[类图预览](class-account-forum.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 邮箱验证码 | 按邮箱及注册／重置用途保存摘要、期限和错误次数；在锁内一次消费。 | 邮箱凭据、账号 | [FR-01／UC-01](traceability.md#fr-01)、[FR-19／UC-19](traceability.md#fr-19) |
| 邮箱凭据 | 唯一邮箱定位账号；保存加盐密码哈希和版本，重置时更新并撤销旧会话。 | 邮箱验证码、账号、本站会话 | [FR-01／UC-01](traceability.md#fr-01)、[FR-19／UC-19](traceability.md#fr-19) |
| 本站会话 | 注册或密码登录后建立会话。重置密码时撤销该账号全部旧会话，后续 HTTP 与私聊鉴权拒绝旧凭据版本。 | 账号、邮箱凭据 | [FR-01／UC-01](traceability.md#fr-01)、[FR-19／UC-19](traceability.md#fr-19) |
| 账号 | 区分正常与受限状态，确定访问资格和资源归属。 | 本站会话、个人资料、管理员授权 | [FR-02／UC-02](traceability.md#fr-02)、[FR-17／UC-17](traceability.md#fr-17) |
| 个人资料 | 分别维护本人昵称与校区、头像；合法保存才替换已有资料，取消或失败保留原值。 | 账号 | [FR-02／UC-02](traceability.md#fr-02) |
| 公开内容 | 为帖子和评论统一保存作者、发布时间和可见性。 | 账号、帖子、评论 | [FR-05／UC-05](traceability.md#fr-05)、[FR-08／UC-08](traceability.md#fr-08)、[FR-16／UC-16](traceability.md#fr-16) |
| 帖子 | 归属一个板块，记录校区标签，校验作者编辑及评论开放条件。 | 板块、评论 | [FR-04／UC-04](traceability.md#fr-04)、[FR-06／UC-06](traceability.md#fr-06)、[FR-07／UC-07](traceability.md#fr-07) |
| 评论 | 将有作者和时间的正文发布到允许评论的帖子下。 | 帖子、公开内容 | [FR-05／UC-05](traceability.md#fr-05)、[FR-06／UC-06](traceability.md#fr-06) |
| 板块 | 组织可见帖子，并接受获授权的配置变更。 | 帖子、版主授权 | [FR-03／UC-03](traceability.md#fr-03)、[FR-17／UC-17](traceability.md#fr-17) |

### 一对一私聊

[类图预览](class-chat.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 一对一会话 | 为同一对账号保留唯一会话，从中读取双方可见的历史。 | 会话成员、文本消息 | [FR-10／UC-10](traceability.md#fr-10)、[FR-11／UC-11](traceability.md#fr-11) |
| 会话成员 | 记录本人的已读位置，仅向前推进，并统计对方发来的未读消息。 | 一对一会话、账号、文本消息 | [FR-11／UC-11](traceability.md#fr-11)、[FR-13／UC-13](traceability.md#fr-13) |
| 文本消息 | 按发送者和请求标识保存一次，重试可取回同一消息编号。 | 会话成员、发送尝试 | [FR-12／UC-12](traceability.md#fr-12)、[FR-18／UC-18](traceability.md#fr-18) |
| 拉黑关系 | 记录谁拉黑了谁，发送前检查双方两个方向。 | 账号、一对一会话 | [FR-10／UC-10](traceability.md#fr-10)、[FR-14／UC-14](traceability.md#fr-14) |
| 发送尝试 | 确认丢失时保留原标识和原文，恢复后重试。 | 一对一会话、文本消息 | [FR-12／UC-12](traceability.md#fr-12)、[FR-18／UC-18](traceability.md#fr-18) |

### 举报与治理

[类图预览](class-governance.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 版主授权 | 限定版主可以处置的板块和公开举报。 | 账号、板块、举报 | [FR-16／UC-16](traceability.md#fr-16) |
| 管理员授权 | 判断操作人是否具有平台管理资格。 | 账号、举报、管理审计 | [FR-17／UC-17](traceability.md#fr-17) |
| 举报 | 保存对象和原因，记录分派、处置理由和处理状态。 | 举报证据、管理审计 | [FR-15／UC-15](traceability.md#fr-15)、[FR-16／UC-16](traceability.md#fr-16)、[FR-17／UC-17](traceability.md#fr-17) |
| 举报证据 | 保留选定的最小证据，按举报和处理授权提供。 | 举报、文本消息、公开内容 | [FR-15／UC-15](traceability.md#fr-15)、[FR-17／UC-17](traceability.md#fr-17) |
| 管理审计 | 记录管理操作人、对象、时间、理由和结果。 | 账号、举报 | [FR-16／UC-16](traceability.md#fr-16)、[FR-17／UC-17](traceability.md#fr-17) |

### VIP 订单与权益

[类图预览](class-membership.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| VIP 套餐 | 提供在售价格、币种和时长，创建订单时生成快照。 | 充值订单、订单快照 | [FR-17／UC-17](traceability.md#fr-17)、[FR-20／UC-20](traceability.md#fr-20) |
| 充值订单 | 绑定购买者和渠道，记录支付结果及发放状态。 | 账号、订单快照、权益发放记录 | [FR-20／UC-20](traceability.md#fr-20)、[FR-25／UC-25](traceability.md#fr-25)、[FR-26／UC-26](traceability.md#fr-26) |
| 订单快照 | 保留下单时的金额、币种和时长，供支付核对与续期使用。 | VIP 套餐、充值订单 | [FR-20／UC-20](traceability.md#fr-20)、[FR-22／UC-22](traceability.md#fr-22)、[FR-24／UC-24](traceability.md#fr-24) |
| 已核验支付结果 | 表示可采信的平台交易结果，供订单判断支付是否成功。 | 充值订单 | [FR-21／UC-21](traceability.md#fr-21)、[FR-22／UC-22](traceability.md#fr-22)、[FR-26／UC-26](traceability.md#fr-26) |
| 权益发放记录 | 每笔订单至多有一条发放记录，保存本次计入时长与新期限。 | 充值订单、VIP 权益 | [FR-24／UC-24](traceability.md#fr-24)、[FR-26／UC-26](traceability.md#fr-26) |
| VIP 权益 | 按服务端时间判断有效性，从原期限与发放时间的较晚者续期。 | 账号、权益发放记录 | [FR-23／UC-23](traceability.md#fr-23)、[FR-24／UC-24](traceability.md#fr-24) |
| 主页装扮选择 | 保存本人选择的平台装扮，按当前会员资格展示。 | 账号、VIP 权益 | [FR-23／UC-23](traceability.md#fr-23) |

## 场景走查方法

走查时按顺序图传递职责：当前持卡人说明自己完成什么、需要哪个协作对象；遇到异常时说明谁拒绝、哪些业务事实保持不变。以下是评审脚本，历史头像意见记录在[US-02 文档同步评审单](../../docs/reviews/us02-document-sync-review.md)。

| 场景 | 传递顺序 | 必须解释的边界 |
| --- | --- | --- |
| 邮箱注册／找回 | 邮箱验证码 → 邮箱凭据 → 账号 → 本站会话 | 验证码限时一次消费；注册创建唯一账号；重置撤销旧会话；已有账号不覆盖本站资料与权限 |
| 本人头像保存 | 本站会话 → 账号 → 个人资料 | 选择／取消由界面处理；只有合法保存才替换当前头像，不能修改他人账号或角色 |
| 发送确认丢失后重试 | 发送尝试 → 一对一会话／会话成员 → 拉黑关系 → 文本消息 | 重试仍检查当前权限；同标识同内容复用消息，结果未知时不生成新请求标识 |
| 支付重复通知与续费 | 充值订单 → 订单快照 → 已核验支付结果 → 权益发放记录 → VIP 权益 | 同一订单只加一次，不同订单分别累加；保存中断后恢复一致结果 |
| 举报私聊消息 | 文本消息 → 举报证据 → 举报 → 管理员授权 → 管理审计 | 仅保存所选且本人收到的证据；仅获授权处理该举报者可读取，不开放整段会话 |

本卡片集从原追溯矩阵的类职责与协作表整理，使用 OpenAI Codex 辅助补充头像职责和场景走查脚本；正式评审结果以人工签署记录为准。
