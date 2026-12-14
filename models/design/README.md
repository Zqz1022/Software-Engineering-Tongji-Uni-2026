# 概要设计模型

配套 [HLD-0.1 概要设计规约](../../docs/design/outline-design-specification.md)，用于第 6 课课前讲解。架构图表达系统与模块边界，四个 ER 视图表达同一目标数据库；跨视图的同名表不是副本。图源和 SVG 同步评审，决策依据见 [ADR](../../docs/design/architecture-decisions.md)。

| 模型 | 说明 | 图源 | 预览 |
| --- | --- | --- | --- |
| 逻辑架构 | 浏览器、访问入口、单应用分层、数据库与外部渠道 | [PlantUML](architecture.puml) | [SVG](architecture.svg) |
| 模块依赖 | 公共服务调用、展示组装与同事务领域事件 | [PlantUML](module-dependencies.puml) | [SVG](module-dependencies.svg) |
| 账号、论坛及会话基础 ER | 9 张账号／论坛／辅助表及 2 张 Spring Session 表 | [PlantUML](er-account-forum.puml) | [SVG](er-account-forum.svg) |
| 私聊 ER | 6 张会话、消息、已读、拉黑、票据及 outbox 表 | [PlantUML](er-chat.puml) | [SVG](er-chat.svg) |
| 会员支付 ER | 6 张套餐、订单、交易、发放、期限及装扮表 | [PlantUML](er-membership.puml) | [SVG](er-membership.svg) |
| 治理 ER | 3 张举报、证据与审计表，以及跨域引用 | [PlantUML](er-governance.puml) | [SVG](er-governance.svg) |

ER 采用乌鸦脚多重性：圆圈为可选、竖线为一个、分叉为多个。实线是外键，虚线是应用级逻辑关联；PK／FK／UK 分别标识主键、外键与唯一键，问号表示可空。表中只展示键及关键字段，完整定义见[数据设计](../../docs/development/data-design.md)。数据库可允许零条子记录，而“正式账号有一个渠道身份”“会话恰有两名成员”“举报至少一份证据”等业务条件还由事务服务保证。

模型覆盖完整目标设计；实际建表与升级以 [Flyway 迁移](../../backend/src/main/resources/db/migration)为准。分析类与表不要求一一对应，例如个人资料并入 app_user、订单快照嵌入 membership_order、发送尝试属于浏览器状态。

使用 Java、PlantUML 1.2025.10、Graphviz 与可显示中文的字体，在仓库根目录执行：

```sh
plantuml -charset UTF-8 -failfast2 -tsvg models/design/*.puml
```

也可将 plantuml 换成 java -jar /path/to/plantuml-1.2025.10.jar。样式复用分析模型的 Noto Sans SC 字体设置；渲染环境须具有可用的中文字体或对应回退字体。更改图源后同步生成预览，签署入口见[设计评审单](../../docs/reviews/lesson06-design-review.md)。

图源由 OpenAI Codex 辅助整理，关系与关键字段按现有数据设计交叉核对；模型语法与渲染检查不替代人工架构和接口确认。
