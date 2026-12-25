# VaultFlow 系统说明

> 版本 v1.0.1 · 墨流 · 本地优先的 AI 知识与发布工作台。

## 0. 普通使用者先看这里

如果你只是想用软件记笔记，不需要读下面的技术内容：

- **打开就能写**：不用注册、不用联网，内容自动保存在当前浏览器里；按 `Ctrl + S` 可立即保存。
- **怕丢就做两件事之一**：点「导出」下载一份文件备份；或登录后到「左下角头像 → 系统设置 → 远程同步」配好远端。
- **同步不是必须的**：没配置时顶栏显示「同步未配置」，这是正常状态，不会报错。
- **隐私**：笔记正文不会自动上传；分享链接只在点了「分享」之后才生效；AI 密钥由你自己填、加密保存。
- **一步步怎么点**：见软件内「使用与系统说明」，或 [用户指南](USER_GUIDE.md)。

以下章节为开发者 / 部署者提供技术架构与实现说明。

## 1. 产品定位

- **中文副标**：墨流 · 本地优先的 AI 知识与发布工作台。
- **Slogan**：Local-first notes, pluggable sync, BYOK AI Agents, and one-click multi-platform publishing.
- **核心原则**：数据先落本地，远程可选；模型密钥自带（BYOK）优先；不绑定单一云服务；写作、知识沉淀与多平台分发在同一工作台完成。

## 2. 端到端架构

```
┌─────────────────────────── 客户端 ───────────────────────────┐
│  apps/desktop（Tauri 2 + Vue 3 + Vditor）  首选工作台        │
│  apps/miniprogram（uni-app → 小程序/App/H5/PWA）移动采集      │
└───────────────┬───────────────────────────────┬──────────────┘
                │ @vaultflow/api-sdk            │ localStorage 为本地真相源
                ▼                               ▼
┌─────────────────────────── 共享层 ───────────────────────────┐
│ packages/shared-types  类型契约                              │
│ packages/api-sdk       HTTP/SSE 客户端                       │
│ packages/markdown-core 纯 TS Markdown 解析与四平台内联排版    │
└───────────────┬──────────────────────────────────────────────┘
                ▼
┌─────────────────────────── 服务端 ───────────────────────────┐
│ apps/server（Java 21 · Spring Boot 3 · MyBatis-Plus · H2）   │
│  认证/JWT  笔记与冲突  同步编排   AI/MCP/Agent  分享/发布     │
│  本地文件落盘  分片上传  限流  版本检查                       │
└───────────────┬──────────────────────────────────────────────┘
                ▼
   远端同步源：Gitee / GitHub / GitLab / S3 / WebDAV（可选）
```

## 3. 技术栈与目录

| 层 | 技术 | 目录 |
| :--- | :--- | :--- |
| 桌面端 | Tauri 2 + Vue 3 + TS + Vite + Vditor | `apps/desktop` |
| 移动/H5 | uni-app (Vue 3 + TS)，PWA manifest + SW | `apps/miniprogram` |
| 共享包 | pnpm Monorepo，`@vaultflow/*` | `packages/*` |
| 后端 | Java 21 + Spring Boot 3 + MyBatis-Plus + H2 | `apps/server` |
| 部署 | Dockerfile + docker-compose + `.env.example` | 根目录 |

Java 根包 `com.vaultflow`；同步适配器 `com.vaultflow.sync.adapter`；AI/MCP/Agent/分享/发布分别在 `com.vaultflow.ai`、`mcp`、`agent`、`share`、`localfile`、`upload` 等包下。

## 4. 数据与存储

| 数据 | 存储位置 | 说明 |
| :--- | :--- | :--- |
| 笔记、目录、标签 | 桌面 `localStorage`；登录且配置远程后同步到服务端 H2 与远端仓库 | 本地优先；自动防抖保存 |
| JWT、同步游标、导出偏好、布局状态 | 桌面 `localStorage` | 键名统一 `vaultflow.*` / `workbench.*` |
| 用户、同步配置、BYOK 密钥、Agent、分享、草稿、通知 | 服务端 H2（Docker 文件型卷 `vaultflow-data`） | 凭据 AES-GCM 加密，按用户隔离 |
| 上传分片与 OCR/ASR 临时文件 | 服务端上传目录 | 分片 init/chunk/complete |
| 远端笔记 | `notes/<用户ID>/` | 由 `manifest.json` revision 与客户端游标增量同步 |

**同步触发条件**：已登录 **且** 远程同步源已配置（`status.enabled = true`）。未配置时客户端不调用拉取/推送接口，仅本地使用；冲突自动生成「冲突副本」，不静默覆盖。

## 5. 安全设计

- JWT 鉴权，`/api/auth/profile` 等用户接口必须携带 Bearer Token；公开分享 `/s/**` 单独放行。
- 同步凭据、BYOK 密钥 AES-GCM 加密落库，回读仅返回脱敏提示；明文只从界面提交一次，不写入前端缓存。
- 官方托管 AI 凭据仅通过 `APP_HOSTED_*` 环境变量注入，默认关闭。
- `RateLimitFilter` 60 秒滑动窗口限流（`APP_RATE_*`）；分片上传与文件落盘做路径穿越清洗。
- 仓库内不留真实密钥，仅占位默认值；`pnpm regression` 包含密钥硬编码扫描。

## 6. 版本与工程规范

- Author：`shmilylyp`；全仓 UTF-8；分支 `main`（发布）/ `develop`（集成）/ `feat/*` / `fix/*`。
- 统一版本 `1.0.1`，由 `scripts/regression.mjs` 校验 7 处版本声明一致。
- 后端需 **JDK 21**；若本机 `java` 为 JDK 8，编译时显式指定 JDK 21（如 `C:/Users/GaoShuai02/.jdks/openjdk-21.0.2`），勿降级 `pom.xml`。
- 前端版本 `__VAULTFLOW_VERSION__` 注入，启动检查 `/api/version` 提示更新。

## 7. 启动与回归

```bash
pnpm install
pnpm dev                 # 桌面端开发预览
pnpm regression          # 全链路静态与行为回归
cp .env.example .env     # 部署前替换随机密钥
docker compose up -d --build
```

`pnpm regression` 覆盖：全仓 typecheck、桌面/H5/微信三端构建、产物完整性、markdown-core/api-sdk 冒烟、50 个 SDK 路径与 55 个后端端点契约、12 个 Mapper 与建表一致性、版本一致、密钥扫描、YAML 检查。

## 8. 能力边界

- 官方托管 AI、Docker Compose 运行需自备服务端环境与凭据；本机未验证原生 App 打包（需 HBuilderX / DevEco Studio）。
- 同步为增量 manifest 协议，不含实时协同编辑；同一笔记双端冲突通过副本保留，需人工合并。
- 详细使用见 [远程配置与其他功能使用说明](REMOTE_AND_FEATURES.md) 与 [用户指南](USER_GUIDE.md)。
