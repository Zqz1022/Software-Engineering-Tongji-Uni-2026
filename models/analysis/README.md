# 同济大学校园论坛与站内私聊系统分析模型

以 [SRS 1.0](../../docs/requirements/software-requirements-specification.md)、[用例与场景说明](../../docs/requirements/use-cases-and-scenarios.md)和[用例图源](../requirements/use-cases.puml)为依据。类图展开领域对象、关系及约束。状态图追踪对象或规则的状态变化，顺序图描述参与者、界面、控制与领域对象之间的交互。

## 类图与用例

类图按四个业务域组织，合计覆盖 UC-01 至 UC-26。标为 `<<引用>>` 的类复用其他视图中的定义，例如私聊和充值中的账号、治理中的公开内容与文本消息。普通权限由正常账号和有效本站会话获得，VIP 权益、版主授权和管理员授权分别建模。

| 用例 | 视图 | PlantUML | SVG |
| --- | --- | --- | --- |
| UC-01～UC-09、UC-19 | 登录、账号与论坛 | [图源](class-account-forum.puml) | [预览](class-account-forum.svg) |
| UC-10～UC-14、UC-18 | 一对一私聊 | [图源](class-chat.puml) | [预览](class-chat.svg) |
| UC-15～UC-17 | 举报与治理 | [图源](class-governance.puml) | [预览](class-governance.svg) |
| UC-20～UC-26 | VIP 订单与权益 | [图源](class-membership.puml) | [预览](class-membership.svg) |

## 状态图

| 用例 | 状态主体 | PlantUML | SVG |
| --- | --- | --- | --- |
| UC-01、UC-19 | 登录上下文 | [图源](state-login.puml) | [预览](state-login.svg) |
| UC-03～UC-09、UC-16、UC-17 | 公开内容可见性 | [图源](state-content.puml) | [预览](state-content.svg) |
| UC-10～UC-14、UC-18 | 会话的拉黑限制 | [图源](state-conversation.puml) | [预览](state-conversation.svg) |
| UC-12、UC-18 | 发送端的发送尝试 | [图源](state-message.puml) | [预览](state-message.svg) |
| UC-15～UC-17 | 举报 | [图源](state-report.puml) | [预览](state-report.svg) |
| UC-20～UC-26 | 充值订单支付与发放 | [图源](state-order.puml) | [预览](state-order.svg) |
| UC-23、UC-24、UC-26 | 账号 VIP 权益 | [图源](state-vip.puml) | [预览](state-vip.svg) |

## 顺序图

| 用例 | 场景范围 | PlantUML | SVG |
| --- | --- | --- | --- |
| UC-01、UC-19 | QQ／微信授权，回调校验，首次建号与会话建立 | [图源](sequence-login.puml) | [预览](sequence-login.svg) |
| UC-02～UC-09 | 资料维护、帖子浏览与写入、评论和搜索 | [图源](sequence-forum.puml) | [预览](sequence-forum.svg) |
| UC-10～UC-14、UC-18 | 建立会话、发送及重试、历史补齐、已读与拉黑 | [图源](sequence-chat.puml) | [预览](sequence-chat.svg) |
| UC-15～UC-17 | 最小证据、版主范围、管理员分派和处置审计 | [图源](sequence-governance.puml) | [预览](sequence-governance.svg) |
| UC-20～UC-26 | 下单、双渠道核验、幂等发放、查询与权益使用 | [图源](sequence-payment.puml) | [预览](sequence-payment.svg) |

## 生成预览

使用 Java、PlantUML 1.2025.10、Graphviz 和 Noto Sans SC。在仓库根目录执行：

```sh
plantuml -charset UTF-8 -failfast2 -tsvg "models/analysis/*.puml"
```

如使用 PlantUML JAR，将命令中的 `plantuml` 换成 `java -jar /path/to/plantuml-1.2025.10.jar`。各图通过 [style.iuml](style.iuml)共用样式，修改图源后同步生成对应 SVG。图源由 OpenAI Codex 辅助编写，涵盖领域拆分、场景转写、交叉引用检查和渲染验证。
