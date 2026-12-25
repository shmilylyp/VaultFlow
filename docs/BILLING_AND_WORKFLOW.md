# VaultFlow v1.2.0：AI 计量计费、MCP 工作流、迁移与运维后台

> 适用版本：v1.2.0 · 后端包 `com.vaultflow.ai.metering` / `billing` / `imports` / `ops` / `sync`

## 1. AI 计量网关与加油包

- 每日用量表 `t_ai_usage_daily`：按用户 + 日期统计 `tokens_in/out`、`ocr_pages`、`asr_seconds`、`call_count`。
- 充值订单表 `t_ai_topup_order`：订单号、渠道、套餐码、金额（分）、状态、支付流水号、回调时间。
- `AiMeteringInterceptor` 在 `AiService`（LLM / OCR / ASR / 流式对话）与 `AgentAiService` 调用前后执行：
  - BYOK 轨道：仅统计，不拦截；
  - HOSTED 轨道：按 `plan_type` 对应的每日限额 + 账户已购额度校验，超额抛 `AiQuotaException`（HTTP 429）并给出购买建议。
- 限额默认值（环境变量可覆盖）：免费 20 万 tokens/天、20 页 OCR/天、300 秒 ASR/天；Pro 200 万 tokens/天、200 页 OCR/天、3600 秒 ASR/天。
- 加油包：`PACK_1M`（¥19 / 100 万 tokens）、`PACK_5M`（¥69 / 500 万 tokens）、`PRO_MONTH`（¥39 / Pro 30 天 + 50 万 tokens + 自动生成一张可转赠兑换码）。

| 接口 | 说明 |
| --- | --- |
| `GET /api/billing/quota` | 当日用量、套餐限额、账户总额度 |
| `GET /api/billing/packs` | 加油包列表（公开） |
| `GET /api/billing/orders` · `POST /api/billing/orders` | 订单列表 / 创建订单 |
| `POST /api/billing/webhook/{provider}` | 支付回调，HMAC-SHA256 验签，幂等入账并升级套餐 |
| `GET /api/billing/webhook/MOCK?orderId=...` | 本地模拟支付成功（仅用于联调） |

- 真实支付回调必须配置 `APP_PAYMENT_WEBHOOK_SECRET`；未配置时仅允许 `MOCK` 渠道。真实收银台地址通过 `APP_PAYMENT_CHECKOUT_URL` 注入。
- 桌面端入口：设置 → 「AI 额度与加油包」（`TopupPanel.vue`），AI 面板同步展示当前额度。

## 2. MCP 工作流打磨与云端免穿透代理

- 配置生成器（`externalTools.ts`）：为 WorkBuddy、Cursor、Claude Code、豆包、千问生成 MCP/HTTP 插件配置与 DeepLink，一键复制。
- PAT 细粒度权限：`t_access_token` 增加 `expires_at`、`folder_scope`；令牌仅允许访问 `/mcp` 与 `/api/tools/*`，支持 `read`/`write` scope、目录范围与到期时间，SHA-256 摘要落库、可随时撤销。
- 云端 SSE 代理：`GET /mcp/sse` 下发 `endpoint` 事件，`POST /mcp` 处理 JSON-RPC；`GET /api/mcp/endpoint` 返回由 `APP_MCP_PUBLIC_URL` 推导的公开 `sseUrl` / `httpUrl`，仅当 https 且为付费套餐时 `enabled=true`，无需内网穿透。
- 详细 PAT 与工具契约见 `docs/EXTERNAL_AI.md`、`docs/MCP.md`。

## 3. 迁移工具与同步冲突三选一

- `POST /api/import/preview`：上传 ZIP 导入包（≤ 50MB），自动识别 Obsidian 仓库（Markdown + YAML frontmatter、`[[双链]]`、`![[附件]]`）、flomo（HTML/CSV 导出包）、标准 Markdown 文件夹，返回待导入笔记预览与附件清单。
- `POST /api/import/commit`：按同一 ZIP 批量落库，附件经 `UploadService` 注册并重写 Obsidian 附件链接，返回成功/跳过计数。
- 桌面端入口：设置 → 「导入与迁移」（`ImportPanel.vue`）。
- 冲突处理：`t_sync_conflict` 记录本地与远端快照；`ConflictResolver` 在 version 相同但时间戳或内容分叉时不静默覆盖，写入待处理冲突。
  - `GET /api/sync/conflicts` 列出待处理冲突（同步拉取结果也带 `conflictItems`）；
  - `POST /api/sync/conflicts/{id}/resolve` 支持 `KEEP_LOCAL` / `KEEP_REMOTE` / `SAVE_COPY` 三选一；
  - 桌面端在启动、登录后与每次「立即同步」后自动检查冲突，弹出 `ConflictModal.vue` 双栏对比，也可在「同步与本地」页手动打开待办。

## 4. 管理后台（Ops Dashboard）

- 仅 `APP_ADMIN_EMAILS` 中列出的管理员可访问，其余账号返回 403。
- 接口：`GET /api/ops/overview`、`/api/ops/users?keyword=`、`/api/ops/top-ai`、`/api/ops/alerts`、`/api/ops/license-events`，`POST /api/ops/users/{id}/ban`。
- 展示：用户与套餐分布、AI 调用排行、异常告警、兑换码事件、用户封禁/解封。
- 桌面端入口：设置 → 「运维后台」（`OpsPanel.vue`）。

## 5. 新增环境变量（均只在服务端注入，仓库内仅留占位）

| 变量 | 用途 |
| --- | --- |
| `APP_PAYMENT_WEBHOOK_SECRET` | 支付回调 HMAC-SHA256 验签密钥 |
| `APP_PAYMENT_CHECKOUT_URL` | 收银台跳转地址 |
| `APP_MCP_PUBLIC_URL` | 云端 MCP SSE 公开域名（https） |
| `APP_FREE_DAILY_TOKENS` / `APP_PRO_DAILY_TOKENS` | 免费/Pro 每日 tokens 限额 |
| `APP_FREE_DAILY_OCR_PAGES` / `APP_PRO_DAILY_OCR_PAGES` | 每日 OCR 页数限额 |
| `APP_FREE_DAILY_ASR_SECONDS` / `APP_PRO_DAILY_ASR_SECONDS` | 每日 ASR 秒数限额 |

三套 DDL（`db/schema.sql`、`db/postgresql-schema.sql`、`db/mysql-schema.sql`）均已同步新增 `t_ai_usage_daily`、`t_ai_topup_order`、`t_sync_conflict`。

## 6. 验证

- `pnpm regression`：typecheck、三端构建、共享包冒烟、API 路径契约、Mapper/建表一致性、v1.2.0 契约、版本与密钥扫描。
- JDK 21 `mvn clean package`：后端编译打包。
- 未接入真实支付网关、PostgreSQL/MySQL 实例与公网 HTTPS 域名；`MOCK` 回调与 H2 内存库已本地联调。
