# 邮箱认证需求、实现与测试追溯

版本 1.0，2026-12-31，2027-01-02 补充验收范围与合并记录。变更申请 [#91](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/91)，实现 [PR #90](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90) 已合入。本文用于走查 US-01、US-21，不替代全模块的[分析矩阵](../../models/analysis/traceability.md)和[测试计划](test-plan.md)。

## 稳定编号与证据链

| 故事与 Issue | 当前需求／场景 | 分析、设计与接口 | 实现提交 | 可执行测试 |
| --- | --- | --- | --- | --- |
| [US-01／#12](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/12) | [FR-01](../requirements/software-requirements-specification.md#fr-01-邮箱验证码注册与密码登录)、[UC-01／SC-01](../requirements/use-cases-and-scenarios.md#31-uc-01-注册与密码登录) | [顺序图](../../models/analysis/sequence-uc-01.puml)、[类图](../../models/analysis/class-account-forum.puml)、[账号 ER](../../models/design/er-account.html)、[ADR-006](../design/architecture-decisions.md#adr-006)；requestEmailCode、registerEmailAccount、loginWithEmail | [1dcd20f 初版](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/1dcd20f)、[f1efbb1 交互修复](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/f1efbb1) | [EmailAuthIT](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/EmailAuthIT.java)：registersOrdinaryUserAndRotatesSessionAndCsrfWithoutLeakingEmailOrPassword、registeredEmailGetsExplicitConflictWithoutAnotherCodeOrAccount、concurrentRegistrationConsumesCodeOnlyOnce、logsInWithoutOverwritingProfileAndRejectsRestrictedAccounts |
| [US-21／#13](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/13) | [FR-19](../requirements/software-requirements-specification.md#fr-19-邮箱验证找回密码)、[UC-19／SC-19](../requirements/use-cases-and-scenarios.md#32-uc-19-邮箱验证找回密码) | [顺序图](../../models/analysis/sequence-uc-19.puml)、[验证码状态](../../models/analysis/state-login.puml)、[认证辅助 ER](../../models/design/appendix/er-infrastructure.html)；requestEmailCode、resetEmailPassword | [1dcd20f](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/1dcd20f)、[f1efbb1](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/commit/f1efbb1) | [EmailAuthIT](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/EmailAuthIT.java)：unknownResetTargetGetsGenericReceiptWithoutCreatingAccount、resetsPasswordRevokesAllSessionsAndPreventsCodeReplay、rejectsStaleSessionEvenIfSavedAfterPasswordReset |

[OpenAPI 1.1.0](../../contracts/openapi.yaml)为接口字段与错误码依据。[EmailAuthController](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/EmailAuthController.java)接收四种写请求；[EmailAuthService](../../backend/src/main/java/cn/edu/tongji/campusforum/auth/EmailAuthService.java)实现验证、事务和密码规则；[V19](../../backend/src/main/resources/db/migration/V19__email_authentication.sql)定义持久化结构。

## 共享安全、界面与邮件测试

- [EmailAuthIT](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/EmailAuthIT.java)：错码五次、用途隔离、过期、重发、发信失败回滚、CSRF、持久化限流、密码及会话版本。覆盖 NFR-01／03 的认证部分；US-19 的论坛、私聊、治理、会员越权仍按各模块验收。
- [SmtpEmailCodeSenderTest](../../backend/src/test/java/cn/edu/tongji/campusforum/auth/SmtpEmailCodeSenderTest.java)：邮件内容及异常脱敏，使用替身，不证明真实送达。
- [LoginPage.test.ts](../../frontend/src/modules/auth/LoginPage.test.ts)：注册、密码登录、确认密码、限流、禁用验证码时保留登录、重复邮箱提示、找回入口位置及独立页面。
- [email-auth.spec.ts](../../frontend/e2e/email-auth.spec.ts)：手机注册布局、验证码错误、找回成功跳转、已注册邮箱提示；这些页面测试拦截 API，不等同真实邮件端到端验收。
- [bootstrap.spec.ts](../../frontend/e2e/bootstrap.spec.ts)：真实隔离后端的基本会话和导航；开发会话不替代正式邮箱注册。

## 评审与关闭条件

实现已由 [yunhaishang 批准](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90#pullrequestreview-6572353880)，并通过[合并后 CI](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/actions/runs/52936320370)。需求、模型与设计修订已由 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) 合入。邮箱账号首次管理员初始化修复见 [PR #93](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/93) 和[隔离库回归](us17-administration.md#邮箱账号首次管理员修复验证2026-12-31)。旧签字不自动覆盖新文档。

按[邮箱认证细化用例](../requirements/use-cases-and-scenarios.md#3-邮箱认证细化用例)逐项核对 16 个场景。SC-19-05 中的旧版本拒绝已有模拟延迟保存的自动化测试，真实并发和私聊连接撤销仍须按本轮结果登记。SC-19-06 需另核对头像、校区、会员和角色，不能从重登保留昵称推断其余项目通过。

关闭 #12／#13 前，在相应 Issue 记录部署提交、测试时间、实际收码及注册／重登／重置／旧会话撤销结果和复核人。脱敏证据不得含邮箱全值、验证码或密钥。两条故事验收留证后，在 #91 写明处理结论与相关 PR，再关闭需求变更。本文不代填这些实际结果。

需求申请在实现之后补录的时间顺序见 #91；不修改历史以制造事前评审记录。实际执行与覆盖率口径见[测试报告](../testing/email-auth-report.md)。
