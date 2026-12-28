# VaultFlow 开发者文档

> 面向开发者与自部署者。普通使用者请先看 [使用指南](USER_GUIDE.md) 与 [自定义 AI 账号](BYOK.md)。

## 技术栈与仓库结构

| 层 | 技术 |
| :--- | :--- |
| 桌面端 | Tauri 2.0 + Vue 3 + TS + Vite |
| 移动 / 小程序 / 网页版 | uni-app (Vue 3 + TS) |
| 共享层 | pnpm Monorepo (`packages/*`) |
| 后端 / 同步服务 | Java 21 + Spring Boot 3 + MyBatis-Plus |
| AI | OpenAI 兼容适配器（自带密钥）+ 内置 MCP Server |
| 存储 | 桌面 localStorage / H2（自部署）/ 对象存储与代码仓库备份 |

```text
apps/
  desktop/      # Tauri 2 + Vue 3
  miniprogram/  # uni-app 小程序 / App / H5
  server/       # vaultflow-server（Spring Boot 3）
  web-clipper/  # Chrome / Edge MV3 浏览器剪藏插件
packages/
  shared-types/ # @vaultflow/shared-types
  api-sdk/      # @vaultflow/api-sdk
  markdown-core/# @vaultflow/markdown-core
scripts/        # 官网生成、回归、发码、DDL 派生等工具
site/           # 独立官网 + 文档站（node scripts/build-site.mjs 生成）
```

后端 Java 根包 `com.vaultflow`；同步适配器位于 `com.vaultflow.sync.adapter`，AI/MCP 规划于 `com.vaultflow.ai`。

## 工程规范

- Author: `shmilylyp`
- 字符集：全仓库 UTF-8
- 分支策略：`main`（稳定发布）、`develop`（日常集成）、`feat/*` / `fix/*`
- JWT secret、AI 密钥等凭据仅通过环境变量注入，仓库内仅保留占位默认值
- 界面模式：`uiMode: 'simple' | 'advanced'`（默认 `simple`，持久化键 `vaultflow.uiMode.v1`）。`advanced` 下显示高级存储、服务地址、协议与开发者选项；底层字段名与协议保持兼容

## 本地启动

```bash
pnpm install
pnpm dev
```

后端见 `apps/server/README.md`。本机 JDK 21 位于 `C:/Users/GaoShuai02/.jdks/openjdk-21.0.2`，Maven 位于 `D:/maven/apache-maven-3.9.16`；编译后端须显式指定 JDK 21。

直接运行 jar 时会自动读取仓库根目录的 `.env.local`（或 `.env`）中的配置项，例如 `APP_MAIL_*` SMTP 凭据；显式环境变量优先，凭据不会打印到日志。

## Docker 自托管

```bash
cp .env.example .env
# 必填：VF_CRYPTO_KEY / VF_JWT_SECRET 用随机串替换（openssl rand -hex 32）
docker compose up -d --build
```

服务默认 `http://localhost:8090`，数据落在 `vaultflow-data` 卷（文件型 H2 + 上传分片目录）。
安全配置：接口限流（`APP_RATE_*`）、JWT 鉴权、自带密钥 AES-GCM 落库加密、凭据仅环境变量注入。

## 独立官网与文档站

```bash
node scripts/build-site.mjs
```

产出 `site/index.html`（自动识别设备下载、30 秒工作流演示、三档免费体验、FAQ、限时领码与交流群入口）与 `site/docs/*.html`（由 `docs/*.md` 生成，含侧栏搜索与代码复制）。

## 回归

```bash
pnpm regression
```

覆盖：全仓 typecheck、桌面 / 小程序三端构建、构建产物、markdown-core 与 api-sdk 行为冒烟、前后端 API 路径契约、Mapper / 建表一致性、版本一致性、密钥扫描、YAML 检查。

## 技术文档索引

- [系统说明](SYSTEM_OVERVIEW.md)：架构、目录、存储与安全
- [自定义 AI 账号（技术字段）](BYOK.md)：模型凭据、加密与调用方式
- [MCP 接入](MCP.md)：工具列表与 JSON-RPC 2.0 示例
- [外部 AI 工具接入](EXTERNAL_AI.md)：访问令牌与客户端配置
- [远程配置与其他功能](REMOTE_AND_FEATURES.md)：同步源与排障
- [API 参考](API.md)：全量端点与响应约定
- [部署手册](DEPLOYMENT.md)：Docker Compose、环境变量、备份升级
- [代码签名](CODE_SIGNING.md)：Apple Developer / Windows EV 证书与 CI Secrets

## 进度

见 `PROGRESS.md`，路线图原文见 `DEVELOPMENT_PLAN.md`。
