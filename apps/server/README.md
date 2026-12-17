# VaultFlow Server（Spring Boot 3 同步网关）

Java 21 + Spring Boot 3.3 + MyBatis-Plus + H2(开发) / MySQL(生产)。

## 启动

```bash
mvn spring-boot:run
# 或
java -jar target/vaultflow-server-0.1.0.jar
```

默认端口 8080，H2 内存库自动执行 `db/schema.sql`。生产用 `application-local.yml` 覆盖数据源与 `JWT_SECRET`。

Java 根包 `com.vaultflow`，同步适配器位于 `com.vaultflow.sync.adapter`（`S3SyncAdapter`、`GitHubSyncAdapter`）；后续按规范扩展 `GiteeSyncAdapter`、`GitLabSyncAdapter`、`DbSyncAdapter` 及 `com.vaultflow.ai`。全仓库 UTF-8，Author `shmilylyp`。

## 接口
- `POST /api/auth/register` 注册
- `POST /api/auth/login` 登录，返回 JWT
- `GET/POST/PUT/DELETE /api/notes` 笔记 CRUD（需 Bearer Token）
- `GET /api/sync/status` 同步状态（无需登录）
- `POST /api/sync/test` 远端连通性测试
- `GET /api/sync/pull?cursor=xxx` 增量拉取
- `POST /api/sync/push` 增量推送，body `{changes:[{noteId,op,note,version,updatedAt}]}`

## 同步配置（第 3 周）

环境变量注入，仓库内不含任何真实密钥：

| 变量 | 说明 |
| :--- | :--- |
| `SYNC_PROVIDER` | `S3` 或 `GITHUB`，默认 `NONE`（关闭同步） |
| `SYNC_PATH_PREFIX` | 远端目录前缀，默认 `notes` |
| `S3_ENDPOINT` / `S3_REGION` / `S3_BUCKET` | S3 兼容存储地址、区域、桶 |
| `S3_ACCESS_KEY` / `S3_SECRET_KEY` | S3 凭据 |
| `GITHUB_REPO` / `GITHUB_BRANCH` / `GITHUB_TOKEN` | `owner/repo`、分支、Token（需 contents 读写权限） |

远端以 `manifest.json` 记录递增 `revision`，客户端保存游标即可增量拉取；`S3SyncAdapter` 与 `GitHubSyncAdapter` 共用同一份清单协议。

## BYOK AI（第 6 周）

接口（均需 Bearer Token）：

- `GET/POST/DELETE /api/ai/providers` 提供者配置列表/新增/删除（响应永不返回 Key 明文或密文）
- `POST /api/ai/ocr` multipart `file` → `{markdown}`
- `POST /api/ai/asr` multipart `file` → `{text}`
- `POST /api/ai/chat` body `{prompt}` → `{text}`

配置字段：`capability`(LLM/OCR/ASR)、`baseUrl`、`apiKey`、`modelName`、`isDefault`。
API Key 经 AES-GCM 加密后落库，主密钥仅由环境变量 `APP_CRYPTO_KEY` 注入（默认值为占位符，生产必须替换）；调用时解密后注入适配器，不落日志。
适配器 `com.vaultflow.ai.OpenAiCompatibleAdapter` 兼容 OpenAI / DeepSeek / Qwen 等。

## 后续
第 7 周：移动端拍照/录音采集；第 11 周：MCP Server。
