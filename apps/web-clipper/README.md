# VaultFlow Web Clipper（Chrome / Edge Manifest V3）

一键把网页文章、微信公众号、X / 推文、即刻帖子提取为 Markdown，调用 AI 总结后通过 MCP 存入 VaultFlow。

## 安装
1. Chrome / Edge 打开 `chrome://extensions`（Edge 为 `edge://extensions`）。
2. 开启「开发者模式」→「加载已解压的扩展程序」→ 选择本目录 `apps/web-clipper`。
3. 固定扩展图标（快捷键 `Alt+Shift+V`，或右键页面「剪藏到 VaultFlow」）。

## 配置
在 VaultFlow 桌面端「设置 → 外部 AI 接入 → 个人访问令牌（PAT）」创建令牌：
- 勾选 `read` + `write`（写笔记与 AI 总结需要 Pro 权益）。
- 若只需剪藏到指定笔记本，设置 `folder_scope`。

在扩展弹窗填写：
- 后端地址：默认 `http://127.0.0.1:8090`（Cloud 版填公网 HTTPS 地址）。
- PAT：`vf_pat_` 开头，仅保存在浏览器扩展存储中。
- `folderId`（默认 `clippings`）与标签（默认 `剪藏`）。

## 数据流
`content.js` 提取正文 → `popup.js` 预览/编辑 → MCP `summarize_content` 生成 Markdown 摘要 → MCP `create_note` 落库。
PAT 仅能访问 `/mcp` 端点，不接触账号 API；所有内容经服务端内容安全审核。
