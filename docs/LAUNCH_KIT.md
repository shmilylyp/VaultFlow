# 免费放量首波素材与领码问卷（v1.3.2）

## 1. 社区首发帖（可直接发布到 GitHub Discussions / V2EX / 即刻 / 技术社区）

**标题**：VaultFlow 免费放量与轻量数据采集：本地优先的 AI 知识工作台，三档全免费领码

**正文**：

做了一款本地优先的 AI 知识与发布工作台 **VaultFlow**，现在开始免费放量，**三档全部 ¥0，暂不收费**，填一份 5 题以内的问卷就能限时领码，想听听真实使用反馈。

它解决的是「记录 → AI 总结/问答 → 剪藏 → 多平台发布」这条链路来回切工具的问题：

- **Local-First**：Markdown + Vditor 三栏工作台，草稿先落在本机；离线可用，支持 Obsidian / flomo 一键导入与全量导出（Markdown + 附件 ZIP）。
- **五源同步适配器**：S3 / GitHub / Gitee / GitLab / WebDAV，冲突双栏对比三选一，绝不静默覆盖；`FREE_PRO` 限时试用。
- **MCP / Claude 体验**：内置 MCP Server + 细粒度 PAT，WorkBuddy、Claude Code、Cursor、豆包、千问都能直接读写笔记；`CLAUDE_TRIAL` 开放全量 MCP 工具与外部 AI 接入指引，自带模型 Key（BYOK），服务端不代付 LLM/OCR/ASR。
- **Web Clipper**：Chrome / Edge MV3 扩展，公众号、X、即刻与网页文章一键剪藏 + AI 总结 + MCP 落库。
- **多平台排版**：公众号 / 知乎 / 掘金 / CSDN 内联样式草稿与发布前六项检查。
- **合规**：本地敏感词与微信内容安全双模式、协议勾选、自助彻底注销。

**三档免费体验**：
| 档位 | 边界 | 领码批次 |
| :--- | :--- | :--- |
| `FREE_BASE` | 本地基础、单源同步、全量导出、基础只读 MCP | `FREE-BASE` |
| `CLAUDE_TRIAL` | 全量 MCP 工具 + 外部 AI 接入指引 + 自带 Key | `CLAUDE-TRIAL` |
| `FREE_PRO` | 五源同步适配器限时试用 + 冲突三选一 | `FREE-PRO` |

**隐私边界（重要）**：遥测只上报 6 类枚举事件（`app_start`、`license_activated`、`sync_result`、`clip_result`、`publish_result`、`mcp_call`）、耗时与错误码，保留 90 天，可随时关闭；**绝不采集笔记正文、附件内容、BYOK 明文密钥或敏感凭据**。领码问卷只收邮箱摘要与场景标签，用于幂等发码。

桌面端：「设置 → 权益与许可 → 免费领取体验码」；官网：<https://github.com/shmilylyp/VaultFlow>；隐私政策与注销入口见 `docs/PRIVACY.md`。

欢迎提 Issue 或来讨论区反馈冲突提示、MCP 一键配置、剪藏兼容与续领流程。

---

## 2. 领码问卷草案（5 题以内，对应 `POST /api/license/claim`）

| # | 题目 | 字段 | 必填 | 选项 / 校验 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | 邮箱（仅存 SHA-256 摘要，用于幂等发码与领码回执） | `email` | 是 | 标准邮箱格式，≤128 字符 |
| 2 | 主要使用场景 | `scene` | 否 | 写作与知识整理 / 公众号内容生产 / 开发者文档 / 研究资料归档 / 其他 |
| 3 | 主力客户端 | `primaryClient` | 否 | VaultFlow 桌面端 / Claude / WorkBuddy / Cursor / 豆包 / 千问 / 微信小程序 / 浏览器剪藏 |
| 4 | 想优先体验的免费档位 | `batchCode` | 是 | `FREE-BASE` / `CLAUDE-TRIAL` / `FREE-PRO` |
| 5 | 昵称或社区来源（选填） | `nickname` | 否 | 中英文/数字/下划线/连字符，≤32 字符；不关联笔记内容 |

问卷不收集笔记正文、附件、API Key、同步凭据或自由文本长描述；同一邮箱 + 同一批次重复提交幂等返回原兑换码。

---

## 3. 数据回收口径（Task 5 输入）

- **激活率**：`license_activated` / `app_start`（按日、按 `planCode`）。
- **首日成功率**：`sync_result`、`clip_result`、`publish_result`、`mcp_call` 中无 `errorCode` 占比。
- **Top 5 错误码**：按 `errorCode` 聚合，仅修复高 ROI 阻塞项（冲突提示、MCP 一键配置复制、站点剪藏兼容、续领流程）。
- **问卷高频诉求**：按 `scene` / `primaryClient` 维度统计，不读取任何笔记内容。
- **禁止扩张**：留存未验证前不引入云端转码队列、向量库或服务端代付 AI。

---

## 4. 零成本发布清单

- 静态官网：`node scripts/build-site.mjs` → `site/`，可直接托管 GitHub Pages / Cloudflare Pages（零外部 CDN 依赖）。
- 后端：单机 Docker Compose，默认 `8090` + `vaultflow-data` 卷，`VF_CRYPTO_KEY` / `VF_JWT_SECRET` / `APP_MAIL_*` 仅从 `.env` 注入，见 `docs/DEPLOYMENT.md`。
- 安装包：`.github/workflows/desktop-release.yml` 签名 Secrets 按需注入，未配置证书不阻断打包；未签名拦截绕过步骤已附在 Release 说明并见 `docs/CODE_SIGNING.md`。
- 回归门禁：提交前运行 `pnpm regression` + JDK 21 `mvn test`，并执行密钥扫描。
