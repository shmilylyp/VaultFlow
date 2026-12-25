# VaultFlow 授权权益、开箱体验与数据保障

> 适用版本：v1.2.0 · 对应后端 `com.vaultflow.entitlement` / `license` / `storage` / `export` / `diagnostics`

## 1. 授权与权益控制（Entitlement & License）

### 权益模型

`t_user` 增加 `plan_type`（`FREE` / `PRO` / `CLOUD`）、`expire_at`、`quota`（权益配额：最大可绑定桌面端数量，Pro 默认 3），与原有 `quota_used` / `quota_total`（AI tokens 计费）相互独立。过期自动降级为 `FREE`。

| 能力 | FREE | PRO / CLOUD |
|---|---|---|
| 本地 Markdown 写作、一键全量导出、后端版本提示 | ✅ | ✅ |
| 基础自动同步 `/api/sync/pull`、`/api/sync/push` | ✅ | ✅ |
| 基础 MCP 只读工具（search_notes / read_note / list_notes / list_tags） | ✅ | ✅ |
| 多源同步适配器切换 / 配置 / 连通性诊断 | ❌ 403 | ✅ |
| 高级 MCP 工具（knowledge_ask / create_note / append_daily_note） | ❌ 403 | ✅ |

拦截实现：`EntitlementInterceptor` 统一拦截 `/api/sync/config` 写操作与 `/api/sync/provider/*/{switch,test,diagnose}`，`McpService` 按工具名校验高级工具；权益不足返回 HTTP 403 + `code:403`，桌面端自动跳转「系统设置 → 权益与许可」。

### License Key 激活与管理

- 兑换码明文只在生成/导入时返回一次，数据库仅存 `code_hash`（SHA-256）与 `code_hint`（掩码）。
- 激活 `POST /api/license/activate` 校验兑换码状态、设备数量上限（默认 3 台），重复激活同一账号可叠加有效期；设备指纹由客户端首次生成随机种子后取 SHA-256 并持久化。
- 解绑：`DELETE /api/license/devices/{deviceId}`；在线期间 `POST /api/license/device/heartbeat` 刷新设备活跃时间。
- 离线凭证：后端以 RSA-2048 / SHA256withRSA 签发 `base64url(payload).base64url(signature)`，`payload` 含 `sub/plan/exp/quota/dev/iat/jti`；客户端从 `GET /api/license/public-key` 获取 PEM 后用 WebCrypto 验签，缓存到 localStorage，**断网 30 天宽限期内**维持 Pro 权益。签名密钥优先级：`APP_LICENSE_PRIVATE_KEY` / `APP_LICENSE_PUBLIC_KEY` 环境变量 > `${user.home}/.vaultflow/license-keys/` 自动生成。私钥绝不入库。

### 后台批量发码

管理员邮箱通过环境变量注入（逗号分隔）：

```bash
APP_ADMIN_EMAILS=owner@example.com
```

登录管理员账号后，可在桌面端「系统设置 → 权益与许可 → 后台发码管理」批量生成或导入外部平台（面包多 / 爱发电 / Gumroad）兑换码，也可用 CLI：

```bash
VF_API=http://localhost:8090 VF_TOKEN=<管理员JWT> node scripts/license-keys.mjs generate 50 --batch 面包多-2026 --out codes.txt
VF_API=http://localhost:8090 VF_TOKEN=<管理员JWT> node scripts/license-keys.mjs import codes.txt --days 365
VF_API=http://localhost:8090 VF_TOKEN=<管理员JWT> node scripts/license-keys.mjs list
```

## 2. 「零配置」开箱体验与基础运维

### 首次启动引导（Onboarding）

第一次打开桌面端展示三选项：**纯本地使用（免费）** / **我有 License / 自部署** / **登录官方云端（开箱即用）**。选择结果存 `vaultflow.onboarding.v1`，之后进入常规登录页，无需手动编辑 `.env.local`。

### 自动更新（Tauri 2 Updater）

- `tauri.conf.json` 已启用 `plugins.updater`，公钥已内置，endpoint 指向 `https://github.com/shmilylyp/VaultFlow/releases/latest/download/latest.json`；Rust 入口注册 `tauri_plugin_updater`。
- 桌面端启动时调用 `check()`，发现新版本弹出横幅与「一键更新」按钮；非 Tauri 环境自动降级为后端 `/api/version` 提示。
- **发版签名**：本地已生成 minisign 密钥对，私钥保存在 `C:\Users\GaoShuai02\.vaultflow\updater\vaultflow.key`（不入库）。需在 GitHub 仓库 Settings → Secrets 配置 `TAURI_SIGNING_PRIVATE_KEY`（私钥全文）与 `TAURI_SIGNING_PRIVATE_KEY_PASSWORD`（留空）。CI 检测到 Secret 后自动签名并生成 `latest.json`；未配置时正常构建安装包，仅自动更新降级为手动下载。

### 数据库与对象存储（面向 Cloud 版）

| 场景 | 环境变量 |
|---|---|
| 自部署默认 H2 | 无需配置 |
| PostgreSQL | `APP_DB_URL=jdbc:postgresql://host:5432/vaultflow` `APP_DB_DRIVER=org.postgresql.Driver` `APP_DB_USERNAME=...` `APP_DB_PASSWORD=...` `APP_SQL_INIT_MODE=once` `APP_SCHEMA_LOCATIONS=classpath:db/postgresql-schema.sql` |
| MySQL 8 | `APP_DB_URL=jdbc:mysql://host:3306/vaultflow?useUnicode=true&characterEncoding=utf8` `APP_DB_DRIVER=com.mysql.cj.jdbc.Driver` `APP_SQL_INIT_MODE=always`（首次）/ `never`（之后） `APP_SCHEMA_LOCATIONS=classpath:db/mysql-schema.sql` |
| 附件 S3 兼容（Cloudflare R2 / 阿里云 OSS / AWS S3） | `APP_STORAGE_PROVIDER=S3` `S3_ENDPOINT=...` `S3_REGION=...` `S3_BUCKET=...` `S3_ACCESS_KEY=...` `S3_SECRET_KEY=...` `S3_FORCE_PATH_STYLE=true` |

`db/postgresql-schema.sql` 与 `db/mysql-schema.sql` 由 `node scripts/generate-db-ddl.mjs` 从 `db/schema.sql` 派生。分片上传合并后由 `ObjectStorageService` 写入对象存储；`GET /api/upload/attachments` 与 `GET /api/upload/{id}/file` 统一屏蔽 LOCAL / S3 差异。

## 3. 最低限度的安全与数据保障

- **一键全量导出**：桌面端「导出中心 → 一键全量备份（含附件）」及「权益与许可」入口，将本机全部笔记（标准 Markdown + YAML 元数据）、`attachments/` 附件、`README.md`、`manifest.json` 打包为 ZIP；Markdown 中的附件链接自动改写为相对路径。服务端另提供 `GET /api/export/full` 直接导出服务端全量备份。产物不依赖 VaultFlow，可直接导入 Obsidian / Typora / Joplin。
- **脱敏诊断**：桌面端 `src/diagnostics.ts` 环形缓冲 200 条错误/警告，自动过滤密钥、令牌、邮箱与十六进制串，不采集笔记正文；「一键复制诊断信息」可随时复制反馈。匿名崩溃上报默认关闭，用户勾选后才调用 `POST /api/diagnostics/report`，服务端二次脱敏并仅存错误类型、短消息与堆栈哈希。
