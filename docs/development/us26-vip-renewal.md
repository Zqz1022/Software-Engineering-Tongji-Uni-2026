# US-26 会员续费与到期

李灏文负责 [#37](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/37)，关联 [#11](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/issues/11)。对应 FR-24、UC-24、BR-11 至 BR-14 和[验收矩阵](acceptance-matrix.md)。本地分支 `feat/us26-vip-renewal` 依赖 [#72](https://github.com/Zqz1022/Software-Engineering-Tongji-Uni-2026/pull/72) 的 V11 订单快照。合并前核对迁移编号和共享文件。

## 本轮范围

- `GET /api/v1/membership/me` 从当前会话取得用户，要求账号正常。返回现有 MembershipView。未开通时 active=false、expiresAt=null。过期后保留原期限，金名关闭、生效装扮为空，保存的装扮选择继续保留。普通交流及独立管理授权不随 VIP 变化。
- VIP 页显示状态、北京时间及续费规则，窗口重新获得焦点和到期时重新读取服务端状态。论坛、私聊和公开主页会移除已到期的缓存金名样式。浏览器计时只影响展示。服务端复用 MembershipReader 和 Clock，以 now < expiresAt 判断。
- [V12](../../backend/src/main/resources/db/migration/V12__membership_renewals.sql) 新增已核验成功交易与逐单权益发放记录，保留 V3 权益表及 V11 订单。US-26 不提供模拟付款或管理员入口；合并后的 [US-17](us17-administration.md)另提供有审计的人工改期，与本服务共享锁顺序，不修改支付事实。
- [MembershipRenewalService](../../backend/src/main/java/cn/edu/tongji/campusforum/membership/MembershipRenewalService.java) 仅供会员模块内部调用，要求上游在同一事务写入可信交易并调用 applyVerifiedOrder。按用户、权益、订单顺序锁定，复核订单归属、交易渠道、金额及币种。首次发放取原期限与发放时刻的较晚者，加上订单快照天数乘以 24 小时。相同订单返回当次期限，其他订单各自累加。发放记录、总期限与订单状态原子更新。
- 真实渠道校验和交易写入仍依赖 US-23、24、28。当前仅测试代码构造已核验交易。创建待支付订单不会续费。跨渠道联调完成前使用 Refs #37 并保留 Issue。

## 复核步骤

以下通用命令在 **已包含 US-26 文件的工作区根目录** 用 PowerShell 执行。先按[开发指南](README.md)准备 Java 21、Node 22.23.1 或兼容的 22.x、pnpm 10.32.1 及独立 MySQL 测试库。只有 US-22 的工作区不包含下列用例。Windows 下路径含连续感叹号时，请将后端构建输入复制到无感叹号的目录后再使用 Maven Wrapper。

前端不需要数据库。首次安装依赖后可省略 install。

```powershell
if (!(Test-Path .\frontend\src\modules\membership\MembershipStatus.test.ts)) { throw 'US-26 frontend missing' }
pnpm.cmd --dir frontend install --frozen-lockfile
pnpm.cmd --dir frontend test src/modules/membership --maxWorkers=2
```

后端默认连接本机 3308 的 campus_forum_test。使用其他实例时，运行前在当前终端配置 TEST_DB_URL、TEST_DB_USERNAME 和 TEST_DB_PASSWORD。以下命令会执行常规单元测试，并将集成测试限定为本故事。

```powershell
if (!(Test-Path .\backend\src\test\java\cn\edu\tongji\campusforum\membership\MembershipRenewalIT.java)) { throw 'US-26 backend missing' }
Push-Location .\backend
try { .\mvnw.cmd -B -ntp verify "-Dit.test=MembershipRenewalIT" } finally { Pop-Location }
```

1. 检查[集成用例](../../backend/src/test/java/cn/edu/tongji/campusforum/membership/MembershipRenewalIT.java)覆盖快照、拒绝无交易或金额不符、同单重放、过期续费、并发及回滚。
2. 验证到期前 1 毫秒、到期时和之后 1 毫秒。仅第一种保留金名和装扮。确认版主仍可浏览板块并保留原权限，已保存装扮可随续期恢复。
3. 核对 VIP 页的加载、错误、长周期定时和到期回读，确认已打开页面中的金名到期失效。
4. 使用已迁移至 V12 的 dev 后端和当前分支前端进行联调。以普通账号进入 VIP，展开续费规则，创建订单后复查本人资料。原账号权益应保持不变。

本轮已用 Java 21 编译主源码和新增集成测试，执行 OpenAPI 类型生成和 Vue 类型检查。未执行单元测试、数据库迁移、浏览器测试或真实支付联调。OpenAI Codex 辅助实现、用例和文档，人工复核重点为已核验交易来源、时间边界、并发结果及授权独立性。
