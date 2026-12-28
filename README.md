# VaultFlow · 墨流

> 离线可用 · 存在本机的 AI 笔记工作台。打开就能写，想备份、同步或让 AI 帮忙整理时再按需开启。

## 3 步快速开始

1. **下载安装**：到 [官网下载页](https://shmilylyp.github.io/VaultFlow/)（或 [Release 页面](https://github.com/shmilylyp/VaultFlow/releases/latest)），页面会自动识别 Windows / Mac / 手机，点一个按钮即可。
2. **打开就写**：无需注册登录，进入「全部笔记」直接打字；内容自动保存在这台电脑上，断网照常用，还附带一篇入门示例笔记。
3. **按需备份**：点左侧「设置 → 云同步与备份 → 一键备份到本地」，把全部笔记与附件打包带走；想手机电脑同步时，按页面推荐开启云同步即可。

**只用一台电脑记笔记，到此就够了。** 账号、云同步、AI 都可以以后再配。

## 四件最常做的事

| 能力 | 能帮你做什么 |
| :--- | :--- |
| 离线可写 | 免登录、免配置，断网照常写；笔记先存在自己的电脑上 |
| 手机电脑同步 | 电脑与手机保持同一批笔记，支持拍照识图、录音转文字与随手速记 |
| AI 帮整理 | 总结、扩写、润色、翻译，还能向自己的笔记库提问并标出出处 |
| 一键导出 | 整本打包成 ZIP / Markdown，或排好公众号 / 知乎 / 掘金 / CSDN 的版式 |

## 更多使用说明

- [使用指南](docs/USER_GUIDE.md)：怎么写、怎么备份、怎么连手机、怎么配 AI
- [自定义 AI 账号](docs/BYOK.md)：3 步接入自己的 AI 服务
- [常见问题与文档中心](https://shmilylyp.github.io/VaultFlow/docs/)
- [用户讨论区](https://github.com/shmilylyp/VaultFlow/discussions) · [隐私政策](docs/PRIVACY.md) · [用户协议](docs/TERMS.md)

<details>
<summary>开发者与自部署（技术栈、环境变量、Docker、MCP、回归）</summary>

- [开发者文档](docs/DEVELOPER.md)：技术栈、目录结构、工程规范、本地启动、Docker 自托管、`.env` 配置与官网构建
- [API 参考](docs/API.md) · [MCP 接入](docs/MCP.md) · [部署手册](docs/DEPLOYMENT.md) · [系统说明](docs/SYSTEM_OVERVIEW.md)
- 本地开发：`pnpm install && pnpm dev`；全链路回归：`pnpm regression`
- Slogan：Local-first notes, pluggable sync, BYOK AI Agents, and one-click multi-platform publishing. / 离线可用的极简笔记工作台，支持云同步、自定义 AI 账号与多平台分发。

按 `DEVELOPMENT_PLAN.md` 分周期推进；进度真相源见 `PROGRESS.md`。

</details>
