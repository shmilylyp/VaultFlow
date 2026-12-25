# VaultFlow · 墨流

> 本地优先的 AI 知识与发布工作台。

**Slogan**

- EN: Local-first notes, pluggable sync, BYOK AI Agents, and one-click multi-platform publishing.
- 中文: 本地优先的极简笔记工作台，支持多源同步、自带 AI Agent/MCP 接入与多平台分发。

按 `DEVELOPMENT_PLAN.md` 分周期自动推进开发。每日子任务读取 `PROGRESS.md`，推进开发单元并 commit/push。

## 技术栈

| 层 | 技术 |
| :--- | :--- |
| 桌面端 | Tauri 2.0 + Vue 3 + TS + Vite |
| 移动/小程序 | uni-app (Vue 3 + TS) |
| 共享层 | pnpm Monorepo (`packages/*`) |
| 后端/同步网关 | Java 21 + Spring Boot 3 + MyBatis-Plus |
| AI | OpenAI 兼容适配器（BYOK）+ 内置 MCP Server |
| 存储 | 桌面 localStorage / H2（自部署）/ S3 · GitHub · Gitee · GitLab · WebDAV 同步 |

## 目录

```
apps/
  desktop/      # Tauri 2 + Vue 3
  miniprogram/  # uni-app 小程序 / App / H5
  server/       # vaultflow-server（Spring Boot 3 同步网关）
  web-clipper/  # Chrome / Edge MV3 浏览器剪藏插件
packages/
  shared-types/ # @vaultflow/shared-types
  api-sdk/      # @vaultflow/api-sdk
  markdown-core/# @vaultflow/markdown-core
site/           # 独立官网 + 文档站（node scripts/build-site.mjs 生成）
```

后端 Java 根包 `com.vaultflow`；同步适配器位于 `com.vaultflow.sync.adapter`，AI/MCP 规划于 `com.vaultflow.ai`。

## 工程规范

- Author: `shmilylyp`
- 字符集：全仓库统一 UTF-8
- 分支策略：`main`（稳定发布）、`develop`（日常集成）、`feat/*` / `fix/*`
- JWT secret 等凭据仅通过环境变量注入，仓库内仅保留占位默认值

## 本地启动

```bash
pnpm install
pnpm dev
```

后端见 `apps/server/README.md`。本地直接运行 jar 时会自动读取仓库根目录的 `.env.local`（或 `.env`）中的配置项，例如 `APP_MAIL_*` SMTP 凭据；显式环境变量优先，凭据不会打印到日志。

## Docker 一键部署（第 15 周）

```bash
cp .env.example .env
# 必填：VF_CRYPTO_KEY / VF_JWT_SECRET 用随机串替换（openssl rand -hex 32）
docker compose up -d --build
```

服务默认 `http://localhost:8090`，数据落在 `vaultflow-data` 卷（文件型 H2 + 上传分片目录）。
安全配置：接口限流（`APP_RATE_*`）、JWT 鉴权、BYOK 密钥 AES-GCM 落库加密、凭据仅环境变量注入。

## 独立官网与文档站（v1.3.0）

```bash
node scripts/build-site.mjs
```

产出 `site/index.html`（30 秒工作流演示动图、三档免费体验表、FAQ、限时领码与交流群入口）与 `site/docs/*.html`（由 `docs/*.md` 生成，含 BYOK / MCP / EXTERNAL_AI 友好渲染、侧栏搜索与代码复制）。

## 文档

- [合规、剪藏与官网说明](docs/COMPLIANCE_AND_ECOSYSTEM.md)：内容安全、账号注销、Web Clipper、发布工作流与官网
- [代码签名采购与配置](docs/CODE_SIGNING.md)：Apple Developer / Windows EV 证书与 CI Secrets
- [隐私政策](docs/PRIVACY.md) · [用户服务协议](docs/TERMS.md)
- [用户指南](docs/USER_GUIDE.md)：桌面端 / 小程序 / 同步 / AI / 分享 / 发布
- [远程配置与其他功能使用说明](docs/REMOTE_AND_FEATURES.md)：五种同步源配置、看板、编辑、多格式导出、AI、分享与常见问题
- [系统说明](docs/SYSTEM_OVERVIEW.md)：产品定位、架构、目录、存储、安全与工程规范
- [部署手册](docs/DEPLOYMENT.md)：Docker Compose、环境变量、备份升级
- [BYOK 配置](docs/BYOK.md)：密钥加密、 providers、OCR/ASR/LLM
- [MCP 接入](docs/MCP.md)：七工具与 JSON-RPC 示例
- [外部 AI 工具接入](docs/EXTERNAL_AI.md)：WorkBuddy / 豆包 / 千问的 PAT 与 MCP / HTTP 插件配置
- [API 参考](docs/API.md)：全量端点与响应约定
- [发布说明](docs/RELEASE_NOTES.md)：v1.0 能力与验证结论
- [发布后说明](docs/POST_RELEASE.md)：发布信息、交付范围、仓库状态与后续维护

## 回归

```bash
pnpm regression
```

覆盖：全仓 typecheck、桌面/小程序三端构建、构建产物、markdown-core 与 api-sdk 行为冒烟、前后端 API 路径契约、Mapper/建表一致性、版本一致性、密钥扫描、YAML 检查。

## 进度

见 `PROGRESS.md`。路线图原文见 `DEVELOPMENT_PLAN.md`。
