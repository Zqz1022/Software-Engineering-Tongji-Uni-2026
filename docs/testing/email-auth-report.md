# 邮箱认证测试报告

TR-AUTH-1.0，2026-12-31。范围为 US-01／US-21 及关联认证安全，依据 [TP-1.1](../development/test-plan.md)、[场景目录](../requirements/use-cases-and-scenarios.md#3-邮箱认证细化用例)与[追溯表](../development/email-auth-traceability.md)。这是实际已有测试记录的汇编；本次文档修改没有重新运行应用全量测试。

## 版本与证据

实现初版 1dcd20f、交互修订 f1efbb1、合并 main c6dd621。[PR #90](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90)记录本地命令和结果；[CI #52936320370](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/actions/runs/52936320370)对应 c6dd621，2026-12-31 经 gh api 核实为 success。

| 实际验证范围 | 命令／结果 | 适用版本与限制 |
| --- | --- | --- |
| 后端全量 | backend：./mvnw --batch-mode clean verify；102 项单元、283 项集成通过，打包成功 | 初版 1dcd20f；不作为最终提交全量计数 |
| 最终认证回归 | backend：./mvnw --batch-mode -Dtest=SmtpEmailCodeSenderTest -Dit.test=EmailAuthIT verify；3 项单元、15 项 MySQL 集成通过 | f1efbb1；邮件发送器为测试替身 |
| 前端 | 初版 pnpm test：281 项；最终 pnpm test src/modules/auth/LoginPage.test.ts：9 项通过 | 区分全量初版与最终局部复测 |
| 最终静态与构建 | frontend：pnpm format:check、pnpm api:check、pnpm build，通过 | f1efbb1，构建包含类型检查 |
| 最终浏览器 | PLAYWRIGHT_CHANNEL=chrome pnpm exec playwright test e2e/email-auth.spec.ts e2e/public-pages.spec.ts；6 项通过 | 页面 API 替身，验证手机表单、错误及跳转 |
| 会话联调 | bootstrap.spec.ts 对真实隔离后端的 2 项通过 | 初版，使用开发身份 |
| 合并后 CI | Backend checks、Frontend checks、Browser checks 均 success | c6dd621；[工作流及环境](../../.github/workflows/ci.yml)，运行页提供测试报告制品 |

运行环境按工程约定使用 Java 21、Node.js 22.23.1、pnpm 10.32.1、MySQL 8.4；本地浏览器记录为 Chrome，CI 以工作流为准。MySQL 集成测试使用独立 campus_forum_test，不使用线上数据库。测试路径与方法名见追溯表。

初版 JaCoCo 七个新增认证核心类合计覆盖 149/151 行（98.7%），不含 DTO，也不是全仓覆盖率或最终提交覆盖率。需要最终覆盖数时下载上述 CI 的 backend-test-reports，以对应提交的 JaCoCo 为准，不能沿用旧比例。

## 结果及缺陷修复

| 发现与处置 | 修复证据 | 回归证据 |
| --- | --- | --- |
| 已注册邮箱申请注册码时只显示统一提示，用户不知道应登录 | f1efbb1：409 EMAIL_REGISTERED，提示登录／找回且不发邮件 | EmailAuthIT.registeredEmailGetsExplicitConflictWithoutAnotherCodeOrAccount；LoginPage 与邮箱 E2E |
| 找回入口与注册／登录并列，不符合预期操作 | f1efbb1：入口移至密码框下，独立 /forgot-password，成功回 /login | LoginPage 的入口位置／独立页测试；email-auth.spec.ts 的重置跳转 |
| 文档仍描述 OAuth，与已合并认证矛盾 | 由 #91 跟踪，本次文档分支同步需求、图件、接口说明与验收 | 文档一致性检查与本次 PR 评审；不算新的应用测试 |

## 部署验收边界

自动化结果支持本地实现正确性；真实 SMTP 投递、邮件风控和生产账号流程由部署负责人执行，并在 #12／#13 记录部署 SHA 与脱敏结果。验收顺序：收注册码→注册→退出重登→另浏览器保留旧会话→收重置码并改密→旧密码和旧会话拒绝→新密码进入原账号；另验证重复邮箱明确提示及生产开发入口关闭。

本次未获得线上投递记录，因此不把生产验收标为通过。其余模块测试结果由[测试计划](../development/test-plan.md)链接的模块记录及各提交 CI 承接；本报告不宣称全项目最终测试已定稿。
