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
| AI | Spring AI / LangChain4j + MCP Server |
| 存储 | SQLite(本地) / MySQL+Redis+S3/Git |

## 目录

```
apps/
  desktop/      # Tauri 2 + Vue 3
  miniprogram/  # uni-app 小程序 / App / H5
  server/       # vaultflow-server（Spring Boot 3 同步网关）
packages/
  shared-types/ # @vaultflow/shared-types
  api-sdk/      # @vaultflow/api-sdk
  markdown-core/# @vaultflow/markdown-core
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

后端见 `apps/server/README.md`。

## Docker 一键部署（第 15 周）

```bash
cp .env.example .env
# 必填：VF_CRYPTO_KEY / VF_JWT_SECRET 用随机串替换（openssl rand -hex 32）
docker compose up -d --build
```

服务默认 `http://localhost:8080`，数据落在 `vaultflow-data` 卷（文件型 H2 + 上传分片目录）。
安全配置：接口限流（`APP_RATE_*`）、JWT 鉴权、BYOK 密钥 AES-GCM 落库加密、凭据仅环境变量注入。

## 进度

见 `PROGRESS.md`。路线图原文见 `DEVELOPMENT_PLAN.md`。
