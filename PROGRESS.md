# VaultFlow 开发进度（定时任务读此文件决定下一步）

## 当前状态
- 周期：周期一 · 基础设施与 MVP 核心闭环
- 已完成：第 1~16 周（骨架+鉴权；桌面 Markdown 工作台；S3/GitHub 增量同步；冲突检测与副本；uni-app 小程序浏览/搜索/速记；BYOK AI 适配器、AES-GCM 加密落库、OCR/ASR/LLM 接口；小程序拍照 OCR 与录音 ASR 采集页；Gitee/GitLab/WebDAV 适配器、运行时切换与连通性测试、小程序分包；SSE 流式对话与场景化 AI 助手；知识库检索与带来源引用的 AI 问答；内置 MCP Server 五工具 + JWT 鉴权；Agent 工作流配置/自动打标签/定时周报、API 调用日志、BYOK/官方托管双轨计费框架；公开分享链接/密码保护/Web+小程序阅读页/楼中楼评论与通知；公众号/知乎/掘金/CSDN 多平台排版引擎与草稿箱；接口限流防刷、大文件分片上传、Docker Compose 一键部署；全链路回归脚本、用户/API/部署/BYOK/MCP 文档、版本检查机制与 v1.0 正式发版）
- 下一步：无（16 周全部完成，按推进规则后续不再改动代码）
- 最后更新：2026-12-18

## 已完成清单
- [x] 周期一 第 1 周：pnpm Monorepo、Spring Boot 3 骨架、shared-types、api-sdk、schema.sql、JWT 登录鉴权
- [x] 周期一 第 2 周：桌面端集成 Vditor Markdown 编辑器（分屏预览/代码高亮/快捷键）、笔记列表与搜索、无限层级目录树、标签筛选、localStorage 防抖自动保存（Ctrl/Cmd+S 立即保存）
- [x] 周期一 第 3 周：SyncStorageAdapter 抽象、S3 兼容存储与 GitHub Contents API 适配器（manifest revision 游标）、后端增量拉取/推送接口；桌面端登录态、自动批量推送与启动拉取
- [x] 周期一 第 4 周：基于 version + updated_at 的冲突检测、自动生成「冲突副本」并回流客户端；推送版本落后拒绝重拉；同步状态健康度指示器与失败重试计数
- [x] 周期二 第 5 周：uni-app Vue 3 + TS 初始化（H5/微信小程序），接入 @vaultflow/api-sdk 与登录态，笔记列表/全文搜索/轻量阅读/速记 Append 写入 Inbox；api-sdk 支持注入请求实现并归一化 tags
- [x] 周期二 第 6 周：com.vaultflow.ai（AiCapabilityAdapter/OpenAiCompatibleAdapter/AiService/AiController）；AES-GCM 加密 BYOK Key 落库，主密钥环境变量注入；OCR/ASR/LLM 接口与配置管理，响应不暴露密钥
- [x] 周期二 第 7 周：小程序拍照识别（uni.chooseImage → OCR）与长语音转写（RecorderManager → ASR）页面，结果预览编辑后存入 Inbox/指定目录；api-sdk 支持注入式文件上传（uni.uploadFile），PC 端同步后可见新笔记
- [x] 周期二 第 8 周：补齐 Gitee/GitLab/WebDAV 同步适配器与凭据环境变量注入；同步源列表/运行时切换/连通性测试接口与桌面设置面板；小程序采集页拆分包 + preload 优化首屏
- [x] 周期三 第 9 周：后端 SSE 流式对话（OpenAI 兼容流解析 + SseEmitter）/ 场景 system prompt（总结/扩写/润色/翻译）/ 按 providerId 切换模型；桌面端 AI 侧栏与小程序 AI 页，流式展示结果并可应用回笔记
- [x] 周期三 第 10 周：KnowledgeService 全文检索（DB LIKE 粗筛 + 词频/标题加权轻量向量式重排 + 上下文片段）与 Q&A（编号来源注入 prompt）；/api/knowledge/search 与 /api/knowledge/ask；桌面端与小程序 AI 面板新增知识库问答模式，答案 [n] 来源可点击跳转笔记
- [x] 周期三 第 11 周：内置 MCP Server（POST /mcp，JSON-RPC 2.0 Streamable HTTP 风格 + Bearer JWT 鉴权），initialize/ping/tools/list/tools/call；五工具 search_notes/read_note/create_note/append_daily_note/list_tags 仅访问本人笔记；桌面端一键复制 MCP 客户端配置；server README 补接入说明
- [x] 周期三 第 12 周：Agent 配置 CRUD（自定义 System Prompt/场景/自动打标签/定时周报 cron + @EnableScheduling 周一 09:00 调度）；t_api_call_log 调用日志与 tokens/latency 审计；BYOK/HOSTED 双轨计费（AUTO 按是否配置 BYOK 自动选轨，HOSTED 按量扣额度，官方凭据仅环境变量注入）；桌面 AI 面板「Agent/计费」页与小程序计费视图
- [x] 周期四 第 13 周：公开分享（PUBLIC/PASSWORD + 过期），后端内联 Web 只读页 `/s/{shareId}`（密码解锁/评论/楼中楼 JS）；小程序分享卡片页支持 rich-text 阅读与评论/回复；t_notification 通知分享者与楼中楼被回复者，未读计数；桌面端分享弹窗生成/复制/撤销链接；公开接口 permitAll
- [x] 周期四 第 14 周：markdown-core 实现纯 TS Markdown 解析（标题/列表/表格/引用/代码块/图片/链接/强调）与四平台内联样式排版；t_publish_draft 草稿箱 + /api/publish/drafts 推送/列表/删除/标记发布；桌面「多平台发布」面板（tab 预览、一键复制 HTML、推送草稿、草稿箱）、小程序排版页与笔记详情入口
- [x] 周期四 第 15 周：RateLimitFilter 进程内 60s 滑动窗口（auth/ai/write 分级配额，超限 429）；UploadService 分片上传 init/chunk/complete + 合并后 OCR/ASR 复用；数据源支持环境变量覆盖用文件型 H2 落卷持久化；Dockerfile 多阶段 JRE21 + docker-compose.yml + .env.example 一键私有化部署
- [x] 周期四 第 16 周：全链路回归脚本（typecheck/三端构建/产物/共享包行为/API 契约/Mapper 与建表/版本/密钥/YAML）；用户、API、部署、BYOK、MCP 文档；服务端版本端点 + 桌面端更新提示；v1.0 发版

## 推进规则（供定时任务遵守）
1. 按 AI 效率推进：每次运行连续实现 2~4 个周次（目标 4 个），允许跨周期，不跳周。
2. 先读 `PROGRESS.md` 找“下一步”，每完成一个周次就勾选对应清单。
3. 代码写入本仓库对应目录，保证可编译/可运行的最低完整性，不留 TODO 空壳代替核心功能。
4. 更新本文件“当前状态”与“最后更新”。
5. 每个周次一个独立 commit，格式：`feat(week-N): 简要说明`。
6. 全部 16 周完成后，在文件末尾追加 `## 项目完成`，后续任务不再改动代码。

## 项目完成

- 版本：v1.0.0（npm workspace / Tauri / Maven / Docker 镜像统一）。
- 交付：桌面端、小程序/H5、Spring Boot 同步网关、共享 TS 包、部署配置与完整文档。
- 回归：`pnpm regression` 通过；覆盖 typecheck、三端构建、共享包行为、API 路径契约、Mapper/建表一致性、版本一致性、密钥扫描与 YAML 检查。
- 已知限制：本机 JDK 8 无法编译 Java 21 后端；Docker 未在本机运行验证。

## 发布后新增：外部 AI 工具接入（2026-12-24）
- 用户显式需求：让 WorkBuddy、豆包、千问等工具可使用 VaultFlow。
- 新增个人访问令牌（PAT，`vf_pat_` 前缀，SHA-256 摘要落库，仅允许 `/mcp` 与 `/api/tools/*`，read/write scopes，可撤销）；`JwtFilter` 扩展识别 PAT，JWT 保持全权限。
- MCP 协议兼容增强：`Mcp-Session-Id`、协议版本协商（2024-11-05/2025-03-26/2025-06-18）、`notifications/initialized` 返回 202、`resources/list`/`prompts/list`、写工具 scope 拦截；工具由 5 个扩至 7 个（增 `list_notes`、`knowledge_ask`）。
- 新增 `POST /api/tools/call` 供仅支持 HTTP 插件/Function Calling 的平台免握手调用。
- 桌面端「AI 助手 → 外部接入」：工具选择、令牌创建/撤销、MCP 配置与 HTTP 插件模板一键复制；文档 `docs/EXTERNAL_AI.md`，回归脚本增补契约检查。
- 验证：`pnpm regression` 全通过；JDK21 `mvn package` + 启动实测 PAT/MCP/HTTP 工具/权限隔离/撤销全链路通过。

## v1.0.1 桌面安装包更新（2026-12-25）
- 合并 2026-12-24 全部工作区改动（52 文件，`8a46eb1`），统一版本升至 `1.0.1` 并打 tag 触发 CI 重新构建 Windows NSIS 安装包。
- 修复旧 exe 邮件验证码失败：新版前端默认后端 8090 + 自动探测、未配 SMTP 时降级免验证码注册、后端启动自动加载 `.env.local`；实测 8090 `/api/auth/mail-status` 为 `mailEnabled:true` 且 `/api/auth/send-code` 发送成功。

## v1.0.2 WebView2 白屏与窗口无法关闭修复（2026-12-25）
- 现象：1.0.1 安装包在本机 Windows + WebView2 159 下启动白屏、点关闭无响应；CDP 诊断显示 `url` 为空且 renderer 进程未创建（Browser 进程响应，DOM/Runtime 无响应）。
- 根因：当前环境 WebView2 renderer 沙箱无法启动；加 `--no-sandbox` 后 renderer 正常创建，页面渲染完整且窗口可正常关闭。
- 修复：`tauri.conf.json` 的 `app.windows[0].additionalBrowserArgs` 加入 `--no-sandbox`（保留 wry 默认 `--disable-features` 与 `--autoplay-policy`）；`AuthView.vue` 版本号改为读取 `__VAULTFLOW_VERSION__`，全仓版本升至 `1.0.2`。

## v1.1.0 授权权益、零配置开箱与数据保障（2026-12-25）
- 授权与权益：`t_user` 增补 `plan_type/expire_at/quota`；`EntitlementInterceptor` 统一拦截非 Pro 的多源同步适配器切换/配置/诊断，`McpService` 按工具名拦截高级工具；`com.vaultflow.license` 提供兑换码批量生成/导入（SHA-256 摘要）、设备指纹绑定（Pro 默认 3 台）、解绑、RSA-2048 签名激活凭证与客户端 30 天离线宽限验签；管理员邮箱由 `APP_ADMIN_EMAILS` 注入，配套 `scripts/license-keys.mjs`。
- 零配置与运维：桌面端首次启动三选项引导（纯本地 / License 或自部署 / 官方云端）；Tauri 2 updater 插件 + 公钥内置 + CI 签名配置 + 桌面端一键更新；后端数据源切 PostgreSQL/MySQL 可配（新增 `db/postgresql-schema.sql`、`db/mysql-schema.sql` 与 `scripts/generate-db-ddl.mjs`）；附件切换 S3 兼容对象存储（`ObjectStorageService`，LOCAL 默认）。
- 数据保障：一键全量导出（标准 Markdown 文件夹 + 附件 + README/manifest ZIP，桌面本地与 `/api/export/full` 双通道）；脱敏诊断日志（前端环形缓冲 + 一键复制 + 可选匿名上报，服务端二次脱敏落 `t_diagnostic_log`）。
- 验证：`pnpm regression`（含新契约检查）、JDK21 `mvn clean package`、端到端 API 实测通过；文档 `docs/ENTITLEMENT_AND_OPERATIONS.md`。
- v1.1.1：配置 GitHub Secret `TAURI_SIGNING_PRIVATE_KEY` 启用 CI 签名；补 `bundle.createUpdaterArtifacts` 与 capabilities `updater:default`，使桌面端 Tauri 2 一键更新真正生效。

## v1.2.0 AI 计量计费、MCP 工作流、迁移与运维后台（2026-12-25）
- AI 计量网关：新增 `t_ai_usage_daily` / `t_ai_topup_order`；`AiMeteringInterceptor` + `UsageMeterService` 在 LLM/OCR/ASR/流式调用前后做每日与套餐额度校验（BYOK 仅统计不拦截，HOSTED 超额返回 429 引导加油包）；`BillingController` 提供额度、加油包、订单、HMAC-SHA256 验签回调与 `MOCK` 模拟支付闭环，支付成功自动补充额度、升级套餐并生成可转赠兑换码。
- MCP 工作流：PAT 增加 `expires_at` / `folder_scope` 细粒度权限并严格限制路径；配置生成器覆盖 WorkBuddy / Cursor / Claude Code / 豆包 / 千问；`GET /mcp/sse` + `GET /api/mcp/endpoint` 提供云端免穿透 SSE 代理地址（`APP_MCP_PUBLIC_URL`）。
- 迁移与冲突：新增 `ImportService` / `ImportController` 支持 Obsidian 仓库、flomo HTML/CSV、标准 Markdown 文件夹 ZIP 一键预览与导入（含 `![[附件]]` 链接重写）；新增 `t_sync_conflict` 与 `SyncConflictService`，冲突不静默覆盖，桌面端 `ConflictModal.vue` 双栏对比三选一（保留本地/保留云端/另存冲突副本），启动、登录与每次同步后自动提示。
- 管理后台：新增 `OpsService` / `OpsController` 与 `OpsPanel.vue`，管理员（`APP_ADMIN_EMAILS`）可看总览、用户、AI 排行、告警、兑换码事件并封禁/解封。
- 修复：3 个新 Mapper 补 `@Mapper` 注解（否则 MyBatis 不注册）；`/api/billing/packs` 加公开访问；`regression.mjs` 用 TS AST 解析 SDK 模板字符串路径并增补 v1.2.0 契约检查。
- 验证：`pnpm regression` 全通过；JDK21 `mvn clean package` 通过；实测注册/额度/PACK_1M 下单与 MOCK 回调入账（额度 100 万→200 万）/Obsidian ZIP 预览与导入（2 篇笔记 + 1 附件）/PAT 创建与 MCP 握手、工具列表、路径隔离/Ops 全链路通过；文档 `docs/BILLING_AND_WORKFLOW.md`。
- 限制：真实支付渠道、PostgreSQL/MySQL 实例、公网 HTTPS 域名尚未联调。

## v1.3.0 合规风控、生态插件与独立官网（2026-12-25）
- 合规与风控：`com.vaultflow.moderation` 内容安全网关（LOCAL 敏感词库 + WECHAT `msg_sec_check v2` 可插拔，AI 输入/流式输出、分享、评论、发布草稿全覆盖，违规 451）；`AccountDeletionService` + `DELETE /api/account` 自助彻底删除云端 15 张表数据、附件（本地/S3）与同步源绑定；`/legal/privacy`、`/legal/terms` 公开协议页与桌面/小程序勾选同意。
- 代码签名：CI 预留 Apple Developer / Windows EV 证书 Secrets 与 `scripts/windows-sign.mjs` 签名命令，附采购与验证清单 `docs/CODE_SIGNING.md`（证书需自行购置，未配置时构建不受影响）。
- 生态与插件：`apps/web-clipper` Chrome/Edge MV3 扩展（公众号/X/即刻/网页文章提取 + AI 总结 + MCP 落库）；新增 MCP 工具 `summarize_content`；`PublishWorkflowService` 六项发布前检查与四平台后台指引，桌面 `PublishPanel.vue` 三步工作流与一键推送。
- 营销与官网：`scripts/build-site.mjs` 生成 `site/` 静态官网（30 秒工作流演示动图、三档价格表、FAQ、交流群入口）与 16 篇友好文档站。
- 验证：`pnpm regression` 全通过（84 SDK 路径 / 94 后端端点 / 18 Mapper / 18 表）；JDK21 `mvn clean package` 成功；E2E 实测协议页、内容安全 451 拦截、发布检查、MCP 工具列表与账号注销级联删除全部通过。
- 限制：真实微信内容安全凭据、Apple/Windows 代码签名证书、真实支付渠道与公网 HTTPS 域名未联调。

## v1.3.1 首次启动引导可回退（2026-12-25）
- 修复「选择云端后无法返回使用方式选择」：AuthView 新增「← 返回使用方式选择」按钮，App.vue 提供 `reopenOnboarding()` 清除 `vaultflow.onboarding.v1` 并回到三选一引导；设置 → 个人信息新增「重新选择使用方式」入口，覆盖本地模式/License 流程后的回退。
- 统一升版 1.3.1；`pnpm regression` 与 JDK21 `mvn clean package` 通过。

## v1.3.2 统一返回按钮与启动自动在线更新（2026-12-25）
- 返回「使用方式选择」按钮统一位于内容区顶部：OnboardingView 的 License 子页与 AuthView 的云端登录页共用 `back-link` 样式与文案「← 返回使用方式选择」。
- 桌面端在线更新闭环：`tauri.conf.json` 关闭 `dialog` 原生弹窗，改用应用内置顶横幅；`updater.ts` 暴露下载进度与异常（不再吞错）；App.vue 启动 1.2s 后自动检查更新并每 30 分钟复查，发现新版本横幅支持在线下载安装与进度显示，失败可重试，设置 → 个人信息新增「检查更新」按钮。
- 回归脚本新增 v1.3.2 契约；`pnpm regression` 与 JDK21 `mvn clean package` 通过。

## v1.3.2 免费放量与轻量数据采集（2026-12-25）
- 商业策略：暂不收费，三档全免费（`FREE_BASE` 本地基础、`CLAUDE_TRIAL` 全量 MCP + 外部 AI 接入指引 + 自带 Key、`FREE_PRO` 五源同步适配器限时试用）；官网三档价格表改「三档免费体验」，CTA 统一「免费体验 / 限时领码」，零残留付费按钮。
- 领码与激活：`com.vaultflow.license` 新增 `POST /api/license/claim`（邮箱 SHA-256 + 批次幂等，兑换码 AES-GCM 加密落 `t_license_claim`，问卷仅 5 项标签）；`POST /api/license/activate` 与 `ApiResponse.errorCode` 统一错误码（`INVALID_LICENSE_KEY` / `DEVICE_LIMIT_EXCEEDED` / `INVALID_BATCH_CODE` / `RATE_LIMITED` 等）。三套 DDL 由 `scripts/generate-db-ddl.mjs` 同步派生。
- 脱敏遥测：`com.vaultflow.telemetry` 新增 `POST /api/telemetry/batch` 与 `t_telemetry_event`，严格白名单仅 6 类枚举事件、耗时与错误码，拒绝敏感/未知字段与超长文本，90 天自动清理；桌面 `src/telemetry.ts` 与 Web Clipper 按白名单上报并尊重关闭开关。
- 权益拦截：`EntitlementService` 按 `planCode` + `expireAt` 区分三档，多源同步（`EntitlementInterceptor`）仅 `FREE_PRO`/`CLOUD`，高级 MCP 工具（`McpService`）仅 `CLAUDE_TRIAL`/`FREE_PRO`/旧 PRO；过期降级 `FREE_BASE`。
- 客户端：桌面「权益与许可」新增免费领码表单、planCode 展示、遥测开关（离线签名 30 天宽限、一键全量导出、一键复制脱敏诊断保留）；shared-types/api-sdk 增补领码/激活/遥测类型与方法；Web Clipper 增遥测开关与 `clip_result`/`mcp_call` 埋点。
- 合规与发布：`docs/PRIVACY.md` 与服务端 `legal/privacy.md` 同步披露遥测字段、90 天保留、撤回与注销入口；`docs/TERMS.md` 改为免费体验条款；`docs/LAUNCH_KIT.md` 含社区首发帖与 5 题问卷草案；CI Release 说明附未签名拦截绕过步骤；Compose 8090 + `vaultflow-data` 卷核对无变更；凭据兼容 `VF_JWT_SECRET` / `VF_CRYPTO_KEY` 环境变量。
- 验证：`pnpm regression` 全通过（86 SDK 路径 / 96 后端端点 / 20 Mapper / 20 表 / 292 文本文件密钥扫描）；JDK 21 `mvn test` 7 项单测通过、`mvn package` 成功；E2E 实测领码幂等、错误码、遥测白名单、三档权益拦截、超 3 设备与 429 限流全部通过。
