# 同济大学校园论坛与站内私聊系统分析模型

本次认证修订依据 [CR-2026-12-31](../../docs/requirements/changes/CR-2026-12-31-email-auth.md)，文档与模型已通过 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) 合入。第 5 课及 US-02 的评审签字只对应当时版本。

版本 1.2，2026-12-31；配套[需求分析规约 RAS-1.2](../../docs/requirements/requirements-analysis-specification.md)、[CRC 卡](crc-cards.md)与[追溯矩阵 v1.2](traceability.md)，历史头像增量评审见[US-02 文档同步评审单](../../docs/reviews/us02-document-sync-review.md)，第 5 课基线评审记录独立保留。

以 [SRS 1.1](../../docs/requirements/software-requirements-specification.md)、[邮箱认证变更](../../docs/requirements/changes/CR-2026-12-31-email-auth.md)、[US-02 头像变更](../../docs/requirements/changes/CR-2026-12-11-us02-avatar.md)、[用例与场景说明](../../docs/requirements/use-cases-and-scenarios.md)和[用例图源](../requirements/use-cases.puml)为依据。类图展开领域对象、关系及约束。状态图追踪对象或规则的状态变化，顺序图描述参与者、界面、控制与领域对象之间的交互。

## 类图与用例

总类图按四个业务域展示 26 个类的属性、操作和域内、跨域关系。四张分图分别标注各域的业务约束，合计覆盖 UC-01 至 UC-26。标为 `<<引用>>` 的类复用其他视图中的定义，例如私聊和充值中的账号、治理中的公开内容与文本消息。普通权限由正常账号和有效本站会话获得，VIP 权益、版主授权和管理员授权分别建模。

| 用例 | 视图 | PlantUML | SVG |
| --- | --- | --- | --- |
| UC-01～UC-26 | 系统总类图 | [图源](class-overview.puml) | [预览](class-overview.svg) |
| UC-01～UC-09、UC-19 | 登录、账号与论坛 | [图源](class-account-forum.puml) | [预览](class-account-forum.svg) |
| UC-10～UC-14、UC-18 | 一对一私聊 | [图源](class-chat.puml) | [预览](class-chat.svg) |
| UC-15～UC-17 | 举报与治理 | [图源](class-governance.puml) | [预览](class-governance.svg) |
| UC-20～UC-26 | VIP 订单与权益 | [图源](class-membership.puml) | [预览](class-membership.svg) |

## 状态图

| 用例 | 状态主体 | PlantUML | SVG |
| --- | --- | --- | --- |
| UC-01、UC-19 | 邮箱验证码 | [图源](state-login.puml) | [预览](state-login.svg) |
| UC-03～UC-09、UC-16、UC-17 | 公开内容可见性 | [图源](state-content.puml) | [预览](state-content.svg) |
| UC-10～UC-14、UC-18 | 会话的拉黑限制 | [图源](state-conversation.puml) | [预览](state-conversation.svg) |
| UC-12、UC-18 | 发送端的发送尝试 | [图源](state-message.puml) | [预览](state-message.svg) |
| UC-15～UC-17 | 举报 | [图源](state-report.puml) | [预览](state-report.svg) |
| UC-20～UC-26 | 充值订单支付与发放 | [图源](state-order.puml) | [预览](state-order.svg) |
| UC-23、UC-24、UC-26 | 账号 VIP 权益 | [图源](state-vip.puml) | [预览](state-vip.svg) |

## 顺序图与需求追溯

UC-01 至 UC-26 各有一张独立顺序图。按编号打开[需求追溯矩阵](traceability.md)，可查看每个用例的图源、SVG、用户故事、承担职责的类及相关状态。

## 生成预览

使用 Java、PlantUML 1.2025.10、Graphviz 和 Noto Sans SC。在仓库根目录执行：

```sh
plantuml -charset UTF-8 -failfast2 -tsvg "models/analysis/*.puml"
```

如使用 PlantUML JAR，将命令中的 `plantuml` 换成 `java -jar /path/to/plantuml-1.2025.10.jar`。各图通过 [style.iuml](style.iuml)共用样式，修改图源后同步生成对应 SVG。图源由 OpenAI Codex 辅助编写，涵盖领域拆分、场景转写、交叉引用检查和渲染验证。
