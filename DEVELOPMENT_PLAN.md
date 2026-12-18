# VaultFlow · 跨端智能笔记工作台（Java + Vue 生态）分周期开发文档

## 1. 项目定位与核心目标

打造一款 **Local-First（本地优先）+ 可插拔同步 + BYOK（自带密钥）+ AI Agent / MCP 生态 + 多端协作** 的新一代个人知识工作台。

* **覆盖终端**：PC 桌面端（Windows / macOS / Linux）、移动端（iOS / Android）、微信小程序 / H5。
* **核心能力闭环**：多端数据同步（Git / 对象存储 / 数据库网关）、Markdown 富媒体编辑、拍照 OCR 与语音识别采集、AI Agent 集成与开放 MCP 接入、一键多平台发布、公开分享与评论讨论。

---

## 2. 技术栈选型

| 层级 | 技术栈 | 职责说明 |
| :--- | :--- | :--- |
| **PC 桌面端** | **Tauri 2.0 + Vue 3 + TypeScript + Vite** | 界面渲染、本地 Markdown 编辑器、系统托盘与全局快捷键；Rust 底座仅做轻量文件/SQLite 桥接。 |
| **移动端 / 小程序** | **uni-app（Vue 3 + TS）** | 一套代码编译微信小程序、H5 及 App；聚焦轻量采集（拍照/录音）、阅读、分享与评论互动。 |
| **共享代码层** | **pnpm Monorepo (`packages/*`)** | 抽离共享 TS 类型定义、API 请求封装、Markdown 解析规则与工具函数。 |
| **后端与同步网关** | **Java 21 + Spring Boot 3 + MyBatis-Plus** | 多端同步调度、Git/S3/DB 适配器、用户鉴权、分享评论区、API Key 加密存储与配额计费。 |
| **AI Agent 编排** | **Spring AI / LangChain4j + MCP Server** | 对接 OpenAI 兼容接口（DeepSeek/Qwen/OpenAI 等）、视觉 OCR、语音 ASR，并暴露标准 MCP 服务。 |
| **存储与中间件** | **SQLite（本地） / MySQL or PostgreSQL + Redis + S3/OSS/Git** | 兼顾本地离线秒开与云端索引、缓存、分布式锁及可插拔文件存储。 |

---

## 3. 核心架构与抽象接口设计

### 3.1 Monorepo 目录规划
```text
workspace/
├── apps/
│   ├── desktop/          # Tauri 2.0 + Vue 3 桌面端
│   ├── miniprogram/      # uni-app (Vue 3) 小程序 / App / H5
│   └── server/           # Spring Boot 3 后端与同步网关
└── packages/
    ├── shared-types/     # 前后端/多端共享 TS 数据模型
    ├── api-sdk/          # 统一 HTTP/WebSocket 请求封装（@vaultflow/api-sdk）
    └── markdown-core/    # Markdown 解析、HTML 渲染与多平台排版引擎
```

**命名规范（VaultFlow 统一约定）**
* 后端服务：`vaultflow-server`，Java 根包 `com.vaultflow`。
* 同步适配器：`com.vaultflow.sync.adapter`（`SyncStorageAdapter`、`GitHubSyncAdapter`、`GiteeSyncAdapter`、`GitLabSyncAdapter`、`S3SyncAdapter`、`DbSyncAdapter`）。
* AI / MCP：`com.vaultflow.ai`（`ByokModelRouter`、`VisionOcrService`、`AudioAsrService`、`VaultFlowMcpServer`）。
* TS scope：`@vaultflow/*`；仓库与根包统一 `vaultflow`。
* 字符集全仓库 UTF-8；分支策略 `main`（稳定发布）/ `develop`（日常集成）/ `feat/*` / `fix/*`。

### 3.2 后端核心可插拔接口
1. **存储同步适配器 (`SyncStorageAdapter`)**
   * `pullChanges(cursor)`：拉取远端变更清单与内容。
   * `pushChanges(items)`：推送本地新增/修改/删除记录。
   * `testConnection(config)`：校验 Git Token / S3 密钥 / 网关连通性。
   * **实现类规划**：`com.vaultflow.sync.adapter` 下 `S3SyncAdapter`、`GitHubSyncAdapter`、`GiteeSyncAdapter`、`GitLabSyncAdapter`、`WebDavAdapter`、`DbSyncAdapter`。
2. **AI 能力适配器 (`AiCapabilityAdapter`)**
   * `ocrToMarkdown(imageBytes, providerConfig)`：拍照/图片转结构化 Markdown。
   * `transcribeAudio(audioBytes, providerConfig)`：语音识别转文字与摘要。
   * `chatWithKnowledge(prompt, contextDocs, modelConfig)`：基于知识库的 RAG 问答与 Agent 工具调用。

### 3.3 核心数据库表（服务端最小集合）
* `t_user`：用户基础信息、认证凭据、会员/额度状态。
* `t_note`：`id`, `user_id`, `title`, `content_md`, `folder_id`, `tags`, `version`, `content_hash`, `is_deleted`, `updated_at`。
* `t_sync_config`：`user_id`, `provider_type` (`GITHUB`/`GITEE`/`GITLAB`/`S3`/`DB`), `encrypted_config_json`, `last_sync_cursor`, `enabled`。
* `t_ai_provider_config`：`user_id`, `capability` (`LLM`/`OCR`/`ASR`), `base_url`, `encrypted_api_key`, `model_name`, `is_default`。
* `t_share_page`：`share_id`, `note_id`, `access_type` (`PUBLIC`/`PASSWORD`), `expire_at`。
* `t_comment`：`id`, `share_id`, `parent_id`, `user_id`, `content`, `created_at`（支持楼中楼讨论）。

---

## 4. 分周期开发路线图（16 周 / 4 个里程碑）

### 周期一：基础设施与 MVP 核心闭环（第 1 ~ 4 周）
**周期目标**：跑通“PC 桌面端编辑 Markdown + 后端同步网关 + 至少一种远端同步”。

| 周次 | 核心开发任务 | 交付物与验收标准 |
| :--- | :--- | :--- |
| **第 1 周** | 搭建 pnpm Monorepo 与 Spring Boot 3 骨架；完成 `shared-types`、`api-sdk` 初始化；建库建表与 JWT 登录鉴权。 | 前后端项目可本地一键启动，登录与基础 CRUD 接口联调通过。 |
| **第 2 周** | 桌面端 Tauri 2.0 + Vue 3 集成 Markdown 编辑器（推荐 Vditor 或 Tiptap/Milkdown）；实现笔记列表、目录树、标签与本地自动保存。 | PC 端可流畅新建、编辑、搜索 Markdown 笔记，支持代码高亮与基础快捷键。 |
| **第 3 周** | 后端实现 `SyncStorageAdapter` 抽象；优先打通 **S3 兼容存储** 与 **GitHub API 同步**；实现客户端增量拉取/推送。 | PC 端修改笔记后可自动推送至远端存储/仓库，换设备登录可拉取完整数据。 |
| **第 4 周** | 解决基础同步冲突：实现基于 `version` + `updated_at` 的**时间戳检测与自动保留冲突副本**策略；补齐同步状态指示器与错误重试。 | 模拟双端同时修改同一笔记时，不丢数据，能自动生成冲突副本并提示用户。 |

### 周期二：移动端/小程序接入与多模态采集（第 5 ~ 8 周）
**周期目标**：通过 `uni-app` 上线小程序与移动端轻量端，打通“拍照 OCR + 语音识别”碎片化采集链路。

| 周次 | 核心开发任务 | 交付物与验收标准 |
| :--- | :--- | :--- |
| **第 5 周** | 初始化 `apps/miniprogram`（uni-app Vue 3）；接入共享 `api-sdk` 与登录态；实现笔记列表、搜索、轻量阅读与速记（Append 追加写入）。 | 小程序与 H5 可正常浏览、检索 PC 端同步的笔记，并支持快速新建速记。 |
| **第 6 周** | 后端接入 `AiCapabilityAdapter`（BYOK 模式）：支持配置加密存储；打通视觉大模型/OCR 接口与 Whisper/SenseVoice 语音转写接口。 | 管理接口可填入自定义 `Base URL + API Key`，后端成功完成图片/音频上传与文本返回。 |
| **第 7 周** | 移动端/小程序开发**拍照识别记录**与**长语音录音转文字**页面；支持识别结果预览编辑后一键存入 Inbox 或指定目录。 | 手机端拍照/录音后 3~10 秒内生成结构化文本，PC 端刷新即可看到对应笔记。 |
| **第 8 周** | 扩展同步适配器：补齐 **Gitee / GitLab REST API** 与 **WebDAV** 配置界面及连通性测试；完成小程序分包优化与首屏加载调优。 | 用户可在设置页自由切换 GitHub/Gitee/GitLab/S3/WebDAV，小程序主包体积合规。 |

### 周期三：AI Agent 集成、MCP 生态与知识库问答（第 9 ~ 12 周）
**周期目标**：构建产品核心差异化——内置 AI 助手与开放式 MCP Server，让外部各种 Agent 也能读写笔记。

| 周次 | 核心开发任务 | 交付物与验收标准 |
| :--- | :--- | :--- |
| **第 9 周** | 后端集成 **Spring AI / LangChain4j**；实现统一的 LLM 对话流式接口（SSE）；支持用户在前端配置多套模型并按场景切换。 | 桌面端与移动端支持流式 AI 对话，可针对当前笔记进行总结、扩写、润色与翻译。 |
| **第 10 周** | 搭建轻量知识库检索（全文检索 + 可选向量索引）；实现基于个人笔记库的 **AI Q&A 问答**，回答时附带来源笔记引用链接。 | 提问个人历史记录相关问题时，AI 能精准召回相关笔记片段并生成带引用的答案。 |
| **第 11 周** | **开发内置 MCP Server**：暴露标准 MCP Tools（`search_notes`、`read_note`、`create_note`、`append_daily_note`、`list_tags`）及 Token 鉴权。 | Cursor / Claude / 其他支持 MCP 的客户端配置服务地址后，可直接检索并写入笔记。 |
| **第 12 周** | 完善 AI Agent 工作流配置（自定义 System Prompt、自动打标签、定时汇总周报）；增加 API 调用日志与 BYOK/官方托管双轨计费框架。 | 用户可创建并复用自定义 Agent 指令；官方托管模式支持按用量扣减额度。 |

### 周期四：分享讨论、一键多平台发布与稳定性打磨（第 13 ~ 16 周）
**周期目标**：打通内容分发与社区互动闭环，完成安全加固、自动化部署与公测上线。

| 周次 | 核心开发任务 | 交付物与验收标准 |
| :--- | :--- | :--- |
| **第 13 周** | 开发公开分享系统：支持生成只读/密码保护的分享链接（Web + 小程序分享卡片）；实现 `t_comment` 划词/底部评论区与消息通知。 | 分享链接可直接在外网或微信群打开阅读，读者可发表评论并形成楼中楼讨论。 |
| **第 14 周** | 开发 `markdown-core` 多平台排版引擎：一键将 Markdown 转换为适配**微信公众号、知乎、掘金、CSDN** 的样式 HTML，并提供一键复制与草稿推送接口/插件对接。 | 支持一键预览多平台排版效果，复制到公众号/知乎编辑器后格式、代码块、图片不丢失。 |
| **第 15 周** | 安全与性能专项：密钥 AES-GCM 落库加密、接口限流与防刷、大文件分片上传、PC 端与服务端 Docker Compose 一键部署脚本编写。 | 提供 `docker-compose.yml` 供用户 5 分钟私有化部署；压测下核心读写接口响应稳定。 |
| **第 16 周** | 全链路回归测试（PC / 小程序 / 多后端同步 / AI 接口异常兜底）；完善用户文档、API 文档与版本自动更新机制，正式发布 v1.0。 | 完成 v1.0 正式发版，输出部署手册、BYOK 配置指南与 MCP 接入说明。 |

---

## 5. 关键风险与应对策略

1. **多端并发冲突风险**：绝不让普通用户手动处理 Git merge conflict。统一采用**“版本校验 + 时间戳判断 + 自动生成冲突副本”**策略，移动端采集默认走**追加写入（Append）**独立 Inbox 文件，从源头规避冲突。
2. **直连数据库安全风险**：严禁客户端直连公网 MySQL/PostgreSQL。所有数据库同步均收口至用户自部署或官方提供的 **Spring Boot 同步网关**，通过 HTTPS + Token 鉴权通信。
3. **第三方 AI 接口波动与费用失控**：BYOK 模式下所有 Key 加密存储，接口调用设置超时与降级提示；官方托管模式下在 Redis 层做好**用户级 QPS 限流与日额度熔断**。
4. **小程序包体积与权限限制**：小程序仅承担轻量渲染、采集与分享互动，重型渲染/OCR/ASR/Git 同步全部上移至后端网关处理，确保主包轻盈、审核顺畅。

---

## 6. 里程碑验收清单（Checklist）

* [x] **M1（第 4 周末）**：PC 端 Markdown 编辑 + 至少 2 种同步源 + 冲突防丢失机制跑通。
* [x] **M2（第 8 周末）**：小程序/移动端可拍照 OCR 与语音转写，数据实时同步至 PC 端。
* [x] **M3（第 12 周末）**：内置 AI 助手可用，外部 Agent 可通过 MCP 协议成功读写笔记库。
* [x] **M4（第 16 周末）**：分享评论区、多平台排版分发、Docker 一键部署及 v1.0 正式发版完成。
