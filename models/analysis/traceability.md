# 需求与分析模型追溯矩阵

依据[用例与场景说明](../../docs/requirements/use-cases-and-scenarios.md)和[SRS 1.0](../../docs/requirements/software-requirements-specification.md)。每行的顺序图以该行用例为主场景。状态列列出与该用例直接相关的生命周期片段。

| 需求 ID／用户故事 | 用例 | 类及职责 | 相关状态 | 独立顺序图 |
| --- | --- | --- | --- | --- |
| FR-01／[US-01](../../docs/requirements/user-stories.md#us-01)<a id="fr-01"></a> | UC-01 使用 QQ 登录 | [登录上下文.校验并占用回调()、渠道身份.定位或建立账号映射()、本站会话.建立本站会话()](class-account-forum.puml) | [等待授权回调 → 已完成／失败](state-login.puml) | [图源](sequence-uc-01.puml) · [预览](sequence-uc-01.svg) |
| FR-02／[US-02](../../docs/requirements/user-stories.md#us-02)<a id="fr-02"></a> | UC-02 维护个人资料 | [个人资料.更新本人昵称与校区()](class-account-forum.puml) | — | [图源](sequence-uc-02.puml) · [预览](sequence-uc-02.svg) |
| FR-03／[US-03](../../docs/requirements/user-stories.md#us-03)<a id="fr-03"></a> | UC-03 浏览板块帖子 | [板块.列出可见帖子()、公开内容.判断是否可见()](class-account-forum.puml) | [公开可见](state-content.puml) | [图源](sequence-uc-03.puml) · [预览](sequence-uc-03.svg) |
| FR-04／[US-04](../../docs/requirements/user-stories.md#us-04)<a id="fr-04"></a> | UC-04 发布帖子 | [帖子.发布帖子()、公开内容.发布时间](class-account-forum.puml) | [发布 → 公开可见](state-content.puml) | [图源](sequence-uc-04.puml) · [预览](sequence-uc-04.svg) |
| FR-05／[US-05](../../docs/requirements/user-stories.md#us-05)<a id="fr-05"></a> | UC-05 查看帖子详情 | [公开内容.判断是否可见()、帖子.判断是否开放评论()、评论.正文](class-account-forum.puml)；[VIP 权益.判断当前是否有效()](class-membership.puml) | [公开可见／治理隐藏／已删除](state-content.puml) | [图源](sequence-uc-05.puml) · [预览](sequence-uc-05.svg) |
| FR-06／[US-06](../../docs/requirements/user-stories.md#us-06)<a id="fr-06"></a> | UC-06 发表评论 | [帖子.判断是否开放评论()、评论.发表到帖子()](class-account-forum.puml) | [评论发布 → 公开可见](state-content.puml) | [图源](sequence-uc-06.puml) · [预览](sequence-uc-06.svg) |
| FR-07／[US-07](../../docs/requirements/user-stories.md#us-07)<a id="fr-07"></a> | UC-07 编辑本人帖子 | [帖子.编辑本人帖子()、公开内容.可见性](class-account-forum.puml) | [公开可见 → 公开可见](state-content.puml) | [图源](sequence-uc-07.puml) · [预览](sequence-uc-07.svg) |
| FR-08／[US-08](../../docs/requirements/user-stories.md#us-08)<a id="fr-08"></a> | UC-08 删除本人内容 | [公开内容.由作者删除()、帖子和评论共同继承公开内容](class-account-forum.puml) | [公开可见／治理隐藏 → 已删除](state-content.puml) | [图源](sequence-uc-08.puml) · [预览](sequence-uc-08.svg) |
| FR-09／[US-09](../../docs/requirements/user-stories.md#us-09)<a id="fr-09"></a> | UC-09 搜索与筛选帖子 | [帖子.标题、正文、校区标签，公开内容.判断是否可见()](class-account-forum.puml) | [公开可见](state-content.puml) | [图源](sequence-uc-09.puml) · [预览](sequence-uc-09.svg) |
| FR-10／[US-10](../../docs/requirements/user-stories.md#us-10)<a id="fr-10"></a> | UC-10 发起私聊 | [一对一会话.取得双方唯一会话()、拉黑关系.判断双方能否发送()](class-chat.puml) | [无有效拉黑](state-conversation.puml) | [图源](sequence-uc-10.puml) · [预览](sequence-uc-10.svg) |
| FR-11／[US-11](../../docs/requirements/user-stories.md#us-11)<a id="fr-11"></a> | UC-11 查看会话与历史 | [一对一会话.读取可见历史()、会话成员与账号的参与关系](class-chat.puml) | [单向或双向拉黑时保留历史](state-conversation.puml) | [图源](sequence-uc-11.puml) · [预览](sequence-uc-11.svg) |
| FR-12／[US-12](../../docs/requirements/user-stories.md#us-12)<a id="fr-12"></a> | UC-12 收发文本消息 | [文本消息.按原请求确认或保存()、发送尝试.保留未确认请求()](class-chat.puml) | [等待保存确认 → 已确认保存／结果未确认](state-message.puml) | [图源](sequence-uc-12.puml) · [预览](sequence-uc-12.svg) |
| FR-13／[US-13](../../docs/requirements/user-stories.md#us-13)<a id="fr-13"></a> | UC-13 查看未读与标记已读 | [会话成员.统计本人未读()、推进已读位置()](class-chat.puml) | — | [图源](sequence-uc-13.puml) · [预览](sequence-uc-13.svg) |
| FR-14／[US-14](../../docs/requirements/user-stories.md#us-14)<a id="fr-14"></a> | UC-14 拉黑与解除拉黑 | [拉黑关系.发起拉黑()、解除本人拉黑()](class-chat.puml) | [无有效拉黑 ↔ 单向拉黑 ↔ 双向拉黑](state-conversation.puml) | [图源](sequence-uc-14.puml) · [预览](sequence-uc-14.svg) |
| FR-15／[US-15](../../docs/requirements/user-stories.md#us-15)<a id="fr-15"></a> | UC-15 提交举报 | [举报.原因、状态，举报与举报证据的组合关系](class-governance.puml) | [创建 → 待处理](state-report.puml) | [图源](sequence-uc-15.puml) · [预览](sequence-uc-15.svg) |
| FR-16／[US-16](../../docs/requirements/user-stories.md#us-16)<a id="fr-16"></a> | UC-16 处理板块举报 | [版主授权.判断板块管理范围()、举报.按理由完成处置()、管理审计.记录管理结果()](class-governance.puml) | [待处理 → 已处理；拒绝时保留待处理](state-report.puml) | [图源](sequence-uc-16.puml) · [预览](sequence-uc-16.svg) |
| FR-17／[US-17](../../docs/requirements/user-stories.md#us-17)<a id="fr-17"></a> | UC-17 管理平台与举报 | [管理员授权.判断平台管理权限()、举报.分派待处理举报()、管理审计.记录管理结果()](class-governance.puml)；[板块.更新板块配置()、账号.调整账号限制()](class-account-forum.puml)；[VIP 套餐.更新套餐配置()、充值订单](class-membership.puml) | [分派保持待处理，完成处置转已处理](state-report.puml) | [图源](sequence-uc-17.puml) · [预览](sequence-uc-17.svg) |
| FR-18／[US-18](../../docs/requirements/user-stories.md#us-18)<a id="fr-18"></a> | UC-18 重试并确认消息结果 | [发送尝试.使用原标识重试()、文本消息.按原请求确认或保存()](class-chat.puml) | [结果未确认／保存失败，可重试 → 等待保存确认](state-message.puml) | [图源](sequence-uc-18.puml) · [预览](sequence-uc-18.svg) |
| FR-19／[US-21](../../docs/requirements/user-stories.md#us-21)<a id="fr-19"></a> | UC-19 使用微信登录 | [登录上下文.校验并占用回调()、渠道身份.定位或建立账号映射()、本站会话.建立本站会话()](class-account-forum.puml) | [等待授权回调 → 已完成／失败](state-login.puml) | [图源](sequence-uc-19.puml) · [预览](sequence-uc-19.svg) |
| FR-20／[US-22](../../docs/requirements/user-stories.md#us-22)<a id="fr-20"></a> | UC-20 选择套餐并创建订单 | [VIP 套餐.生成在售套餐快照()、充值订单与订单快照的组合关系](class-membership.puml) | [创建 → 待支付／等待核验结果](state-order.puml) | [图源](sequence-uc-20.puml) · [预览](sequence-uc-20.svg) |
| FR-21／[US-23](../../docs/requirements/user-stories.md#us-23)<a id="fr-21"></a> | UC-21 使用支付宝充值 | [充值订单.核对购买人和绑定渠道()、已核验支付结果.判断交易是否成功()](class-membership.puml) | [待支付 → 待一致保存 → 已发放](state-order.puml) | [图源](sequence-uc-21.puml) · [预览](sequence-uc-21.svg) |
| FR-22／[US-24](../../docs/requirements/user-stories.md#us-24)<a id="fr-22"></a> | UC-22 使用微信支付充值 | [订单快照.核对金额与币种()、已核验支付结果.判断交易是否成功()](class-membership.puml) | [待支付 → 待一致保存 → 已发放](state-order.puml) | [图源](sequence-uc-22.puml) · [预览](sequence-uc-22.svg) |
| FR-23／[US-25](../../docs/requirements/user-stories.md#us-25)<a id="fr-23"></a> | UC-23 使用金色昵称与主页装扮 | [VIP 权益.判断当前是否有效()、主页装扮选择.保存本人可用装扮()、取得当前展示装扮()](class-membership.puml) | [VIP 有效／VIP 已到期](state-vip.puml) | [图源](sequence-uc-23.puml) · [预览](sequence-uc-23.svg) |
| FR-24／[US-26](../../docs/requirements/user-stories.md#us-26)<a id="fr-24"></a> | UC-24 续费及按期限使用权益 | [VIP 权益.按购买时长续期()、权益发放记录.按订单登记唯一发放()](class-membership.puml) | [VIP 有效 → VIP 已到期 → VIP 有效](state-vip.puml) | [图源](sequence-uc-24.puml) · [预览](sequence-uc-24.svg) |
| FR-25／[US-27](../../docs/requirements/user-stories.md#us-27)<a id="fr-25"></a> | UC-25 查看订单与会员期限 | [充值订单.核对购买人和绑定渠道()、订单快照.金额、VIP 权益.到期时刻](class-membership.puml) | [等待核验／已发放](state-order.puml) | [图源](sequence-uc-25.puml) · [预览](sequence-uc-25.svg) |
| FR-26／[US-28](../../docs/requirements/user-stories.md#us-28)<a id="fr-26"></a> | UC-26 核验支付结果并发放权益 | [已核验支付结果.判断交易是否成功()、权益发放记录.按订单登记唯一发放()、充值订单.确认支付并登记发放()](class-membership.puml) | [待一致保存 → 支付成功且权益已发放](state-order.puml) | [图源](sequence-uc-26.puml) · [预览](sequence-uc-26.svg) |

## 从类反查需求

课堂上可从任一类出发，点击需求编号跳到上表，再打开对应顺序图。四张分图共定义 26 个类，[系统总类图](class-overview.svg)汇集这些类及其关系。标为 `<<引用>>` 的类沿用其所属视图的定义。

### 登录与论坛

[类图预览](class-account-forum.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 登录上下文 | 将回调绑定到发起浏览器、应用和渠道，一次授权只占用一次。 | 渠道身份 | [FR-01／UC-01](#fr-01)、[FR-19／UC-19](#fr-19) |
| 渠道身份 | 以渠道、应用和渠道用户标识定位原账号，首次登录建立映射。 | 登录上下文、账号 | [FR-01／UC-01](#fr-01)、[FR-19／UC-19](#fr-19) |
| 本站会话 | 记录登录成功后的有效会话，后续访问据此识别账号。 | 账号 | [FR-01／UC-01](#fr-01)、[FR-19／UC-19](#fr-19) |
| 账号 | 区分正常与受限状态，确定访问资格和资源归属。 | 本站会话、个人资料、管理员授权 | [FR-02／UC-02](#fr-02)、[FR-17／UC-17](#fr-17) |
| 个人资料 | 只更新当前账号的昵称和校区。 | 账号 | [FR-02／UC-02](#fr-02) |
| 公开内容 | 为帖子和评论统一保存作者、发布时间和可见性。 | 账号、帖子、评论 | [FR-05／UC-05](#fr-05)、[FR-08／UC-08](#fr-08)、[FR-16／UC-16](#fr-16) |
| 帖子 | 归属一个板块，记录校区标签，校验作者编辑及评论开放条件。 | 板块、评论 | [FR-04／UC-04](#fr-04)、[FR-06／UC-06](#fr-06)、[FR-07／UC-07](#fr-07) |
| 评论 | 将有作者和时间的正文发布到允许评论的帖子下。 | 帖子、公开内容 | [FR-05／UC-05](#fr-05)、[FR-06／UC-06](#fr-06) |
| 板块 | 组织可见帖子，并接受获授权的配置变更。 | 帖子、版主授权 | [FR-03／UC-03](#fr-03)、[FR-17／UC-17](#fr-17) |

### 一对一私聊

[类图预览](class-chat.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 一对一会话 | 为同一对账号保留唯一会话，从中读取双方可见的历史。 | 会话成员、文本消息 | [FR-10／UC-10](#fr-10)、[FR-11／UC-11](#fr-11) |
| 会话成员 | 记录本人的已读位置，仅向前推进，并统计对方发来的未读消息。 | 一对一会话、账号、文本消息 | [FR-11／UC-11](#fr-11)、[FR-13／UC-13](#fr-13) |
| 文本消息 | 按发送者和请求标识保存一次，重试可取回同一消息编号。 | 会话成员、发送尝试 | [FR-12／UC-12](#fr-12)、[FR-18／UC-18](#fr-18) |
| 拉黑关系 | 记录谁拉黑了谁，发送前检查双方两个方向。 | 账号、一对一会话 | [FR-10／UC-10](#fr-10)、[FR-14／UC-14](#fr-14) |
| 发送尝试 | 确认丢失时保留原标识和原文，恢复后重试。 | 一对一会话、文本消息 | [FR-12／UC-12](#fr-12)、[FR-18／UC-18](#fr-18) |

### 举报与治理

[类图预览](class-governance.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| 版主授权 | 限定版主可以处置的板块和公开举报。 | 账号、板块、举报 | [FR-16／UC-16](#fr-16) |
| 管理员授权 | 判断操作人是否具有平台管理资格。 | 账号、举报、管理审计 | [FR-17／UC-17](#fr-17) |
| 举报 | 保存对象和原因，记录分派、处置理由和处理状态。 | 举报证据、管理审计 | [FR-15／UC-15](#fr-15)、[FR-16／UC-16](#fr-16)、[FR-17／UC-17](#fr-17) |
| 举报证据 | 保留选定的最小证据，按举报和处理授权提供。 | 举报、文本消息、公开内容 | [FR-15／UC-15](#fr-15)、[FR-17／UC-17](#fr-17) |
| 管理审计 | 记录管理操作人、对象、时间、理由和结果。 | 账号、举报 | [FR-16／UC-16](#fr-16)、[FR-17／UC-17](#fr-17) |

### VIP 订单与权益

[类图预览](class-membership.svg)

| 类 | 业务职责 | 协作对象 | 代表性需求与用例 |
| --- | --- | --- | --- |
| VIP 套餐 | 提供在售价格、币种和时长，创建订单时生成快照。 | 充值订单、订单快照 | [FR-17／UC-17](#fr-17)、[FR-20／UC-20](#fr-20) |
| 充值订单 | 绑定购买者和渠道，记录支付结果及发放状态。 | 账号、订单快照、权益发放记录 | [FR-20／UC-20](#fr-20)、[FR-25／UC-25](#fr-25)、[FR-26／UC-26](#fr-26) |
| 订单快照 | 保留下单时的金额、币种和时长，供支付核对与续期使用。 | VIP 套餐、充值订单 | [FR-20／UC-20](#fr-20)、[FR-22／UC-22](#fr-22)、[FR-24／UC-24](#fr-24) |
| 已核验支付结果 | 表示可采信的平台交易结果，供订单判断支付是否成功。 | 充值订单 | [FR-21／UC-21](#fr-21)、[FR-22／UC-22](#fr-22)、[FR-26／UC-26](#fr-26) |
| 权益发放记录 | 每笔订单至多有一条发放记录，保存本次计入时长与新期限。 | 充值订单、VIP 权益 | [FR-24／UC-24](#fr-24)、[FR-26／UC-26](#fr-26) |
| VIP 权益 | 按服务端时间判断有效性，从原期限与发放时间的较晚者续期。 | 账号、权益发放记录 | [FR-23／UC-23](#fr-23)、[FR-24／UC-24](#fr-24) |
| 主页装扮选择 | 保存本人选择的平台装扮，按当前会员资格展示。 | 账号、VIP 权益 | [FR-23／UC-23](#fr-23) |

## 跨用例的质量需求

| 需求 ID／验收场景 | 用户故事 | 用例与模型元素 |
| --- | --- | --- |
| NFR-01／NFC-01 权限隔离 | [US-19](../../docs/requirements/user-stories.md#us-19) | UC-11 会话参与资格、UC-16 板块管理范围、[UC-17 举报证据授权](sequence-uc-17.puml)、UC-23 有效会员校验、[UC-25 订单归属](sequence-uc-25.puml) |
| NFR-02／NFC-02 消息性能与可靠性 | [US-20](../../docs/requirements/user-stories.md#us-20)、[US-18](../../docs/requirements/user-stories.md#us-18) | [UC-12 保存确认及接收端显示](sequence-uc-12.puml)、UC-11 历史补齐、[UC-18 原标识重试](sequence-uc-18.puml)。SRS 的 P95 时延及完整性指标由负载测试验收。 |
| NFR-03／NFC-03 外部故障与恢复 | [US-01](../../docs/requirements/user-stories.md#us-01)、[US-21](../../docs/requirements/user-stories.md#us-21)、[US-23](../../docs/requirements/user-stories.md#us-23)、[US-24](../../docs/requirements/user-stories.md#us-24)、[US-27](../../docs/requirements/user-stories.md#us-27)、[US-28](../../docs/requirements/user-stories.md#us-28) | [UC-01](sequence-uc-01.puml) 与 UC-19 登录失败后重新授权；UC-21、UC-22 渠道失败；UC-25 查单重试；[UC-26 发放中断后恢复](sequence-uc-26.puml) |
