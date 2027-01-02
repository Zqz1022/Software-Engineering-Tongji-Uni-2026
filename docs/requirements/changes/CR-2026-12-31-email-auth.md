# CR-2026-12-31：邮箱认证替代第三方授权登录

日期：2026-12-31。需求提出人：张启政。依据：团队决定使用本站邮箱验证码注册，规避 QQ／微信网页应用审核对当前账号上线的阻塞；确认开发邮箱注册、密码登录及密码找回。本变更不修改已发布 SRS v1.0 标签中的历史文件。

## 需求与验收变更

| 故事 | 当前范围 | 验收标准 |
| --- | --- | --- |
| US-01 | 邮箱验证码注册及邮箱密码登录，替代 QQ 登录 | 正确且未过期的注册码建立一个普通账号并自动登录；重复注册不建第二个账号，之后邮箱密码进入同一账号；未验证邮箱、错误密码、验证码重放、客户端角色注入均不能获得会话或权限 |
| US-21 | 邮箱验证找回密码，替代微信登录 | 已注册邮箱收到重置码后可更换密码；注册码不能用于重置；过期／错误／用尽码拒绝；成功后旧密码及全部旧会话失效，新密码进入原账号，资料、会员和角色保留 |
| US-19 | 认证与会话安全 | 继续要求 CSRF、会话轮换、Cookie 安全、账号限制及逐次资源授权；补充验证码限流、尝试次数和密码安全存储 |
| US-02 | 资料编辑 | 重登及重置后保留头像、昵称、校区、会员和授权。编辑资料不能改变登录邮箱、认证凭据、会员或管理权限 |

QQ／微信 OAuth 不再是当前交付依赖，原 planned 登录端点与类型从当前 OpenAPI 移除。US 编号及负责人保留，用本记录解释语义变化，远端 [#12](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/12)、[#13](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/13)、#18 及 #8 已通过 [变更 Issue #91](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/91) 同步。支付宝／微信支付独立于登录，需求保持原样。

[US-02 原 Issue #14](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/14) 的“第三方身份映射”沿用旧方案。现按 [#91](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/91)、[头像变更](CR-2026-12-11-us02-avatar.md)和[现行故事](../user-stories.md#us-02)核对资料与凭据的边界。

## 影响与实现依据

新增 [邮箱认证说明](../../development/email-auth.md)、OpenAPI 1.1.0 四个邮箱写接口、V19 邮箱凭据／验证码／限流表，以及登录页三个操作入口。生产使用服务端 SMTP（当前选 QQ 邮箱），授权码只存部署环境；公开协议改为告知邮箱及密码哈希处理。未启用 SMTP 时保留密码登录，暂不开放注册和密码重置。

本变更不迁移已有开发账号为真实密码账号、不授予任何生产管理员、不提供账号改绑；已有用户业务主键不变。新用户后续角色授予仍走既有管理机制。现行 SRS 1.1、RAS-1.2、HLD-1.1、DDD-1.1 及图源／预览同步邮箱认证；历史 OAuth 方案保留于发布标签、调研来源、旧草稿、既有变更／评审记录和原 ADR 取舍中，不再作为当前开发要求。

验证包括单元、MySQL 集成、前端表单和浏览器回归；真实邮件送达需维护者私下配置授权码后验证。不得用 Mock 邮件通过替代真实送达证据。

## 申请、评审和关闭追溯

实现 [PR #90](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/90) 已合入 c6dd621，获非作者 review；#91 随后补录变更申请与当前验收标准。需求与模型修订已于 2027-01-02 经 [PR #92](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/92) 合入 `88161f1`。两条故事的需求／模型／提交／测试链及关闭步骤见[邮箱认证追溯](../../development/email-auth-traceability.md)。

2027-01-02 跟进。首次管理员初始化原先依赖 `external_identity`，邮箱账号无法通过。[PR #93](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/93) 已合入 `66ad9e6`，改为核验 `email_credential`。授权仍需由维护者单独执行，注册只创建普通账号。隔离库回归见 [US-17](../../development/us17-administration.md#邮箱账号首次管理员修复验证2026-12-31)。真实 SMTP 投递、注册及找回的部署证据仍由 #12、#13 跟踪。
