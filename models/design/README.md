# 第 6 课课前：概要设计图件

配套[概要设计草稿 HLD-0.2](../../docs/design/outline-design-specification.md)。下列 SVG 可直接在浏览器打开或插入课堂材料；PlantUML／Graphviz 源文件可编辑并重新生成。

## 架构图

| 图件 | 表达内容 | 图源 | 预览 |
| --- | --- | --- | --- |
| 系统总体架构 | 客户端、服务器与容器、数据库、外部服务、协议、端口和持久卷 | [PlantUML](architecture.puml) | [SVG](architecture.svg) |
| 应用分层架构 | 表示、接入、业务、基础设施与数据层；模块职责及调用方向 | [PlantUML](application-architecture.puml) | [SVG](application-architecture.svg) |

图中 web/backend/db 和端口可对照 [deploy/compose.yaml](../../deploy/compose.yaml) 与 [Nginx 配置](../../deploy/nginx.conf)。HTTPS 入口为服务器上的 TLS 终止配置；本次图件说明完整应用方案。

## 数据库 ER

| 图件 | 表达内容 | 图源 | 预览 |
| --- | --- | --- | --- |
| 核心业务 ER 总览 | Chen 记法：实体、属性、键、联系、基数及参与约束 | [Graphviz DOT](er-overview.dot) | [SVG](er-overview.svg) |
| 账号与论坛 | 用户、渠道身份、头像、板块、版主授权、帖子、评论（7 表） | [PlantUML](er-account-forum.puml) | [SVG](er-account-forum.svg) |
| 私聊 | 会话、消息、已读位置、拉黑、票据、outbox（6 表） | [PlantUML](er-chat.puml) | [SVG](er-chat.svg) |
| 会员与支付 | 套餐、订单、交易、发放、权益、装扮（6 表） | [PlantUML](er-membership.puml) | [SVG](er-membership.svg) |
| 举报与审计 | 举报、证据、审计（3 表） | [PlantUML](er-governance.puml) | [SVG](er-governance.svg) |
| 认证与会话基础 | 授权上下文、管理互斥行、Session、Session 属性（4 表） | [PlantUML](er-infrastructure.puml) | [SVG](er-infrastructure.svg) |

Chen 总览：矩形为实体，椭圆为属性，下划线为键，菱形为联系；1/N/M 表示基数，双线表示必须参与。总览只展开核心业务关系。完整持久化模型由五张关系表图组成，共 26 张表、36 条外键；同名引用框代表同一张表。

关系表图使用乌鸦脚：圆圈 0、竖线 1、分叉多；PK 主键、FK 外键、U1/U2 同组字段构成唯一键；星号非空，NULL 可空。蓝色表已建，黄色表属于设计新增，灰色仅展示跨图引用主键。图中每条实线都对应一条 SQL 外键，不使用代码调用或应用校验来冒充表关系。

字段及约束的完整来源为 [database-schema.sql](database-schema.sql)，事务和业务规则见[数据设计](../../docs/development/data-design.md)。SQL 是供设计核对的空库结构快照，包含既有 13 表以及规划的 13 表、一个新增字段；不会被 Flyway 自动执行。产品数据库的演进仍通过功能 PR 中的增量迁移完成。

## 修改与生成

环境：Python 3、Java、PlantUML 1.2025.10、Graphviz，以及系统可用的中文字体。图使用 Java SansSerif 的系统字体回退；在 Linux 可安装 Noto Sans CJK。

修改关系表时，先编辑 SQL 设计快照，再从仓库根目录运行下列命令。架构和 Chen 总览直接编辑对应图源。

    python3 models/design/generate-er.py
    java -Djava.awt.headless=true -jar /path/to/plantuml-1.2025.10.jar -charset UTF-8 -failfast2 -tsvg models/design/*.puml
    neato -n2 -Tsvg models/design/er-overview.dot -o models/design/er-overview.svg
    python3 models/design/generate-er.py --check
    git diff --check

生成器检查表覆盖、主键、外键目标和类型匹配，并按可空性与唯一键生成基数；CHECK、索引、默认值和排序规则保留在 SQL。使用 --check 可核对 SQL 与已提交的五张图源是否同步。

记法参考：[UML 构件／节点语法](https://plantuml.com/deployment-diagram)、[Information Engineering ER 记法](https://plantuml.com/ie-diagram)。Chen 总览使用经典实体—联系记法，配套关系表图用于核对到具体字段。

图源、SQL 及生成脚本由 OpenAI Codex 辅助编写；项目组依据课程资料、需求、迁移及接口复核。
