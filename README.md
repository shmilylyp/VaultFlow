# 跨端智能笔记工作台 · Local-First Notes Workbench

> 按 `DEVELOPMENT_PLAN.md` 分周期自动推进开发。
> 每日子任务读取 `PROGRESS.md`，推进一个开发单元并 commit/push。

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
  desktop/    # Tauri 2 + Vue 3
  mobile/     # uni-app
  server/     # Spring Boot 3 同步网关
packages/
  shared-types/
  api-client/
  markdown-core/
```

## 本地启动

```bash
pnpm install
pnpm dev
```

后端见 `apps/server/README.md`。

## 进度

见 `PROGRESS.md`。路线图原文见 `DEVELOPMENT_PLAN.md`。
