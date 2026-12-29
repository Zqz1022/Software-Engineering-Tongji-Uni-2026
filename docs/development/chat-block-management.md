# 私聊拉黑管理

关联 US-14／#30。私聊页的“拉黑管理”进入 `/chat/blocks`，读取已有的本人拉黑列表接口，每页 100 条。这里只解除本人发起的关系，不修改对方关系，也不删除消息。

## 操作与预期

1. 在私聊会话中拉黑对方，打开“拉黑管理”，查看账号和资料入口；超过 100 条时可翻页。
2. 点击“解除拉黑”并确认。成功后刷新列表与会话状态，最后一页清空时回到仍存在的页。
3. 若对方也拉黑了本人，解除本人方向后仍不能发送。会话发送资格始终取服务端结果。
4. 请求失败保留账号和错误提示，可重新加载或重试；取消确认不发送请求。离页、退出或换号后不接纳旧列表响应。

## 本地验证（2026-12-29）

- Vitest 全量 28 个文件、264 项通过，其中拉黑管理组件测试 6 项。
- `vue-tsc --noEmit`、`api-types.mjs --check`、Prettier 全量检查、Vite 生产构建及 `git diff --check` 通过。
- Playwright 的 `chat-blocks.spec.ts`：1 项通过，覆盖加载失败重试、两页列表、解除、空页回退、手机布局及服务端仍拒绝发送时的 UI。
- 本地使用 Node 22.23.1、Chrome 和仓库 Playwright 设置；通过仓库外配置将 Vite 启动命令换为直接调用 Node，避免本机 pnpm 自动下载限制。正式 CI 仍用原配置。

浏览器场景明确使用接口替身，不修改共享开发账号；它验证前端请求及显示，不替代后端的拉黑权限集成测试。本机 Docker 引擎不可用，本次未重跑 Maven、真实双账号联测或正式负载，远端 CI 另行核对。

证据：[Playwright 原始报告](evidence/chat-blocks/playwright.json)、[桌面列表](evidence/chat-blocks/chat-blocks-desktop.png)、[手机空列表](evidence/chat-blocks/chat-blocks-mobile.png)。未修改后端、契约或数据库迁移。OpenAI Codex 辅助实现、测试及整理记录。
