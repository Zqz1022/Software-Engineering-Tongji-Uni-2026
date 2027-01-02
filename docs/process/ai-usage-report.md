# AI 使用报告

版本 1.0，2026-12-31。AI 使用负责人：李灏文；项目负责人：张启政。本文依据仓库已有文件、提交与 PR 汇编，后续增量继续更新，不代替成员对本人工作的理解与答辩。

## 工具与使用环节

| 工具 | 使用环节与范围 | 产出依据 |
| --- | --- | --- |
| OpenAI Codex | 课程材料分析，调研材料整理，SRS、用例、CRC、追溯、设计、接口、协作和部署文档；框架与认证、资料、治理、管理功能及测试辅助 | 各文档 AI 说明、功能 PR 和评审记录；不把其他成员所有工作归因为 AI |
| architecture-diagram skill | 分层架构与系统边界图的 HTML／SVG 绘制、此次 SMTP 边界同步 | [架构图源](../../models/design/application-architecture.html)、[边界图源](../../models/design/architecture.html) |
| diagram-design skill（ER／Blueprint） | ER 实体、基数、技术附录和预览绘制与检查 | [设计图目录](../../models/design/README.md)及 SQL／迁移对应关系 |

PlantUML、GitHub Actions、JUnit、Vitest、Playwright、gh api 是建模、验证或取证工具；自动化通过不是人工审核，也不能证明邮件或支付真实接入。

## 人工审核方式与实际修改

| 人工检查 | 问题与采纳的修改 | 可追溯证据 |
| --- | --- | --- |
| 张启政在本地操作邮箱注册、登录与找回 | 已注册邮箱需要明确反馈，找回入口需放在密码框下；改为 409 EMAIL_REGISTERED、不发邮件和独立找回页面 | [f1efbb1](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/f1efbb1)、[PR #90 的 AI 使用及验证说明](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90) |
| 非作者成员通过 GitHub review 核对实现 | PR #90 收到 yunhaishang 的 APPROVED，随后合并 | [评审记录](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90#pullrequestreview-6572353880)；空评审正文不被扩写为具体检查结论 |
| 课程设计按评审单记录问题、处理和复核 | 分析模型、概要设计及后续详细设计的意见和签字分别保存；只证明对应当时版本 | [第 5 课](../reviews/lesson05-analysis-review.md)、[第 6 课](../reviews/lesson06-design-review.md)、[第 7 课](../reviews/lesson07-design-review.md) |

邮箱认证文档由 Codex 对照评分标准和已合并代码辅助整理，见 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92)。需求变更 #91 保留先实现、后补录的实际时间顺序。

2027-01-02，Codex 对照 #91、#12、#13、#18 和 #8 校订邮箱认证的用户故事、用例场景、需求追溯及接口目录，并按 OpenAPI 比对方法、路径和操作编号。人工复核可从 SC-01-02、SC-19-04 分别核对重复注册码申请和重置前后的会话，在获准的部署环境记录真实邮件送达与登录结果。此处未代填执行结果或签署意见。

## 责任边界与证据保存

项目范围、认证改为邮箱等业务决定由项目组提出和确认。AI 辅助生成或执行不等于需求批准；人工对需求、实现、测试范围、合并和发布负责。真实邮件送达与支付联调由拥有配置权限的成员验证，授权码、密码、验证码及支付密钥不进入仓库记录。

四人各自使用工具的更多情况应由本人依据实际记录补充，本文不推断未留痕的工具名称、提示词或审核行为。最终答辩可以沿“问题反馈→f1efbb1→自动化回归→非作者 review”解释 AI 产出的人工修改过程。
