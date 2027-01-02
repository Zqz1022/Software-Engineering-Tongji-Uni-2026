# 需求与分析模型追溯矩阵 v1.2

本次认证修订依据 [CR-2026-12-31](../../docs/requirements/changes/CR-2026-12-31-email-auth.md)，文档与模型已通过 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) 合入。第 5 课及 US-02 的评审签字只对应当时版本。

版本 v1.2，2026-12-31；配套[需求分析规约 RAS-1.2](../../docs/requirements/requirements-analysis-specification.md)同步修订；历史头像签署版本见[增量评审单](../../docs/reviews/us02-document-sync-review.md)。

依据[用例与场景说明](../../docs/requirements/use-cases-and-scenarios.md)、[SRS 1.1](../../docs/requirements/software-requirements-specification.md)及[US-02 头像变更](../../docs/requirements/changes/CR-2026-12-11-us02-avatar.md)。每行的顺序图以该行用例为主场景。状态列列出与该用例直接相关的生命周期片段。

| 需求 ID／用户故事 | 用例 | 类及职责 | 相关状态 | 独立顺序图 |
| --- | --- | --- | --- | --- |
| FR-01／[US-01](../../docs/requirements/user-stories.md#us-01)<a id="fr-01"></a> | UC-01 邮箱注册与密码登录 | [邮箱验证码.校验并消费()、邮箱凭据.验证密码或建立凭据()、本站会话.建立本站会话()](class-account-forum.puml) | [可验证 → 已消费／失效](state-login.puml) | [图源](sequence-uc-01.puml) · [预览](sequence-uc-01.svg) |
| FR-02／[US-02](../../docs/requirements/user-stories.md#us-02)<a id="fr-02"></a> | UC-02 维护个人资料 | [个人资料.更新本人昵称与校区()、校验并保存本人头像()](class-account-forum.puml) | — | [图源](sequence-uc-02.puml) · [预览](sequence-uc-02.svg) |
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
| FR-19／[US-21](../../docs/requirements/user-stories.md#us-21)<a id="fr-19"></a> | UC-19 邮箱验证找回密码 | [邮箱验证码.校验并消费()、邮箱凭据.重置密码并撤销旧会话()、本站会话.判断会话是否有效()](class-account-forum.puml) | [可验证 → 已消费／失效](state-login.puml) | [图源](sequence-uc-19.puml) · [预览](sequence-uc-19.svg) |
| FR-20／[US-22](../../docs/requirements/user-stories.md#us-22)<a id="fr-20"></a> | UC-20 选择套餐并创建订单 | [VIP 套餐.生成在售套餐快照()、充值订单与订单快照的组合关系](class-membership.puml) | [创建 → 待支付／等待核验结果](state-order.puml) | [图源](sequence-uc-20.puml) · [预览](sequence-uc-20.svg) |
| FR-21／[US-23](../../docs/requirements/user-stories.md#us-23)<a id="fr-21"></a> | UC-21 使用支付宝充值 | [充值订单.核对购买人和绑定渠道()、已核验支付结果.判断交易是否成功()](class-membership.puml) | [待支付 → 待一致保存 → 已发放](state-order.puml) | [图源](sequence-uc-21.puml) · [预览](sequence-uc-21.svg) |
| FR-22／[US-24](../../docs/requirements/user-stories.md#us-24)<a id="fr-22"></a> | UC-22 使用微信支付充值 | [订单快照.核对金额与币种()、已核验支付结果.判断交易是否成功()](class-membership.puml) | [待支付 → 待一致保存 → 已发放](state-order.puml) | [图源](sequence-uc-22.puml) · [预览](sequence-uc-22.svg) |
| FR-23／[US-25](../../docs/requirements/user-stories.md#us-25)<a id="fr-23"></a> | UC-23 使用金色昵称与主页装扮 | [VIP 权益.判断当前是否有效()、主页装扮选择.保存本人可用装扮()、取得当前展示装扮()](class-membership.puml) | [VIP 有效／VIP 已到期](state-vip.puml) | [图源](sequence-uc-23.puml) · [预览](sequence-uc-23.svg) |
| FR-24／[US-26](../../docs/requirements/user-stories.md#us-26)<a id="fr-24"></a> | UC-24 续费及按期限使用权益 | [VIP 权益.按购买时长续期()、权益发放记录.按订单登记唯一发放()](class-membership.puml) | [VIP 有效 → VIP 已到期 → VIP 有效](state-vip.puml) | [图源](sequence-uc-24.puml) · [预览](sequence-uc-24.svg) |
| FR-25／[US-27](../../docs/requirements/user-stories.md#us-27)<a id="fr-25"></a> | UC-25 查看订单与会员期限 | [充值订单.核对购买人和绑定渠道()、订单快照.金额、VIP 权益.到期时刻](class-membership.puml) | [等待核验／已发放](state-order.puml) | [图源](sequence-uc-25.puml) · [预览](sequence-uc-25.svg) |
| FR-26／[US-28](../../docs/requirements/user-stories.md#us-28)<a id="fr-26"></a> | UC-26 核验支付结果并发放权益 | [已核验支付结果.判断交易是否成功()、权益发放记录.按订单登记唯一发放()、充值订单.确认支付并登记发放()](class-membership.puml) | [待一致保存 → 支付成功且权益已发放](state-order.puml) | [图源](sequence-uc-26.puml) · [预览](sequence-uc-26.svg) |

## 从类反查需求

[CRC 卡](crc-cards.md)集中维护 26 个类的职责、协作对象及反向需求链接。按卡片中的 FR／UC 链接返回本矩阵，再打开对应顺序图；四张领域分图中的引用类不重复计数。

## 跨用例的质量需求

| 需求 ID／验收场景 | 用户故事 | 用例与模型元素 |
| --- | --- | --- |
| NFR-01／NFC-01 权限隔离 | [US-19](../../docs/requirements/user-stories.md#us-19) | [UC-01](sequence-uc-01.puml) 验证码与凭据校验、登录轮换会话，[UC-19](sequence-uc-19.puml) 重置后拒绝旧会话，UC-11 会话参与资格、UC-16 板块管理范围、[UC-17 举报证据授权](sequence-uc-17.puml)、UC-23 有效会员校验、[UC-25 订单归属](sequence-uc-25.puml) |
| NFR-02／NFC-02 消息性能与可靠性 | [US-20](../../docs/requirements/user-stories.md#us-20)、[US-18](../../docs/requirements/user-stories.md#us-18) | [UC-12 保存确认及接收端显示](sequence-uc-12.puml)、UC-11 历史补齐、[UC-18 原标识重试](sequence-uc-18.puml)。SRS 的 P95 时延及完整性指标由负载测试验收。 |
| NFR-03／NFC-03 外部故障与恢复 | [US-01](../../docs/requirements/user-stories.md#us-01)、[US-21](../../docs/requirements/user-stories.md#us-21)、[US-23](../../docs/requirements/user-stories.md#us-23)、[US-24](../../docs/requirements/user-stories.md#us-24)、[US-27](../../docs/requirements/user-stories.md#us-27)、[US-28](../../docs/requirements/user-stories.md#us-28) | [UC-01](sequence-uc-01.puml) 与 UC-19 邮件失败后重试；已有密码登录不依赖发信；UC-21、UC-22 渠道失败；UC-25 查单重试；[UC-26 发放中断后恢复](sequence-uc-26.puml) |

## 版本与变更覆盖

| 版本 | 日期 | 变化 |
| --- | --- | --- |
| v1 | 2026-12-14 | 固定 SRS 1.0 分析基线；汇总 FR-01～26、NFR-01～03 的模型追溯，CRC 独立成册 |
| v1.1 | 2026-12-14 | 纳入 CR-2026-12-11，更新本人头像职责、UC-02 及重复 QQ／微信登录保留资料的模型说明 |
| v1.2 | 2026-12-31 | 邮箱认证替代 OAuth；同步 UC-01／19、凭据和验证码类、状态及顺序图；实现和测试见[认证追溯](../../docs/development/email-auth-traceability.md) |

2027-01-02 校订 UC-19 和 NFC-01 的职责追溯。按[邮箱认证变更](../../docs/requirements/changes/CR-2026-12-31-email-auth.md)，UC-02 维护头像、昵称与校区，UC-01 重登和 UC-19 重置密码均保留资料。UC-19 成功后撤销旧会话并返回登录页，随后由 UC-01 校验新密码并建立会话。详见[找回密码场景](../../docs/requirements/use-cases-and-scenarios.md#32-uc-19-邮箱验证找回密码) SC-19-01、04～06。

CON-01～08 的分析落点见[需求分析规约第 6 节](../../docs/requirements/requirements-analysis-specification.md#6-非功能需求与约束的分析落点)。工程约束继续由设计、变更与评审材料承接，不增加伪业务用例。
