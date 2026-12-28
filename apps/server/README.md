# VaultFlow Server（Spring Boot 3 同步网关）

Java 21 + Spring Boot 3.3 + MyBatis-Plus + H2(开发) / MySQL(生产)。

## 启动

```bash
mvn spring-boot:run
# 或
java -jar target/vaultflow-server-1.0.0.jar
```

默认端口 8090，文件型 H2（`~/.vaultflow/data/notes.mv.db`，可用 `APP_DB_URL` / `APP_DATA_DIR` 覆盖）自动执行 `db/schema.sql`，重启不丢账号与同步配置。生产用 `application-local.yml` 覆盖数据源与 `JWT_SECRET`。

Java 根包 `com.vaultflow`，同步适配器位于 `com.vaultflow.sync.adapter`（`S3SyncAdapter`、`GitHubSyncAdapter`、`GiteeSyncAdapter`、`GitlabSyncAdapter`、`WebDavSyncAdapter`），AI 位于 `com.vaultflow.ai`，知识库 `com.vaultflow.knowledge`，MCP `com.vaultflow.mcp`。全仓库 UTF-8，Author `shmilylyp`。

## 接口
- `GET /api/version` 公开版本信息（`/api/version` → `{version, releaseUrl, notes}`），供桌面端启动检查更新
- `POST /api/auth/register` 注册
- `POST /api/auth/login` 登录，返回 JWT
- `GET/POST/PUT/DELETE /api/notes` 笔记 CRUD（需 Bearer Token）
- `GET /api/sync/status` 同步状态（无需登录）
- `POST /api/sync/test` 远端连通性测试
- `GET /api/sync/pull?cursor=xxx` 增量拉取
- `POST /api/sync/push` 增量推送，body `{changes:[{noteId,op,note,version,updatedAt}]}`

## 同步配置（第 3 / 8 周）

环境变量注入，仓库内不含任何真实密钥：

| 变量 | 说明 |
| :--- | :--- |
| `SYNC_PROVIDER` | `S3` / `GITHUB` / `GITEE` / `GITLAB` / `WEBDAV`，默认 `NONE`（关闭同步） |
| `SYNC_PATH_PREFIX` | 远端目录前缀，默认 `notes` |
| `S3_ENDPOINT` / `S3_REGION` / `S3_BUCKET` | S3 兼容存储地址、区域、桶 |
| `S3_ACCESS_KEY` / `S3_SECRET_KEY` | S3 凭据 |
| `GITHUB_REPO` / `GITHUB_BRANCH` / `GITHUB_TOKEN` | `owner/repo`、分支、Token（需 contents 读写权限） |
| `GITEE_REPO` / `GITEE_BRANCH` / `GITEE_TOKEN` / `GITEE_API_ROOT` | Gitee 仓库、分支、Token、API 根地址 |
| `GITLAB_PROJECT` / `GITLAB_BRANCH` / `GITLAB_TOKEN` / `GITLAB_API_ROOT` | GitLab 项目路径、分支、Token、API 根地址 |
| `WEBDAV_URL` / `WEBDAV_USERNAME` / `WEBDAV_PASSWORD` | WebDAV 目录与 Basic 凭据 |

远端以 `manifest.json` 记录递增 `revision`，客户端保存游标即可增量拉取；所有适配器共用该清单协议。
第 8 周新增：`GET /api/sync/providers` 查看各源配置/连通状态，`POST /api/sync/provider/{type}/switch` 运行时切换，`POST /api/sync/provider/{type}/test` 连通性测试（切换仅内存态，重启回到 `SYNC_PROVIDER`）。

## AI 与知识库（第 9 / 10 周）

- `POST /api/ai/chat/stream`：SSE 流式对话。body `{prompt, scene, providerId}`，事件 `delta`（增量文本）/ `done` / `error`。`scene` 可取 `SUMMARY`/`EXPAND`/`POLISH`/`TRANSLATE`，注入不同 system prompt。
- `GET /api/knowledge/search?q=&topK=`：全文检索（DB LIKE 粗筛 + 词频/标题加权重排），返回命中片段。
- `POST /api/knowledge/ask`：个人笔记库问答，body `{question, topK}`，返回 `{answer, sources}`，答案中 `[n]` 对应 `sources[n-1]`。

## MCP Server（第 11 周）

单端点 `POST /mcp`，JSON-RPC 2.0（Streamable HTTP 风格），Bearer JWT 鉴权，与笔记 API 共用账号。
方法：`initialize`、`ping`、`tools/list`、`tools/call`。
工具：`search_notes`、`read_note`、`create_note`、`append_daily_note`、`list_tags`。
Cursor / Claude 等客户端配置示例：

```json
{
  "mcpServers": {
    "vaultflow": {
      "url": "http://localhost:8090/mcp",
      "headers": { "Authorization": "Bearer <你的 JWT>" }
    }
  }
}
```

所有工具仅能访问当前 JWT 用户自己的笔记。

## BYOK AI（第 6 周）

接口（均需 Bearer Token）：

- `GET/POST/DELETE /api/ai/providers` 提供者配置列表/新增/删除（响应永不返回 Key 明文或密文）
- `POST /api/ai/ocr` multipart `file` → `{markdown}`
- `POST /api/ai/asr` multipart `file` → `{text}`
- `POST /api/ai/chat` body `{prompt}` → `{text}`

配置字段：`capability`(LLM/OCR/ASR)、`baseUrl`、`apiKey`、`modelName`、`isDefault`。
API Key 经 AES-GCM 加密后落库，主密钥仅由环境变量 `APP_CRYPTO_KEY` 注入（默认值为占位符，生产必须替换）；调用时解密后注入适配器，不落日志。
适配器 `com.vaultflow.ai.OpenAiCompatibleAdapter` 兼容 OpenAI / DeepSeek / Qwen 等。

## 安全与性能（第 15 周）

- 接口限流：`APP_RATE_LIMIT_ENABLED` / `APP_RATE_AUTH` / `APP_RATE_AI` / `APP_RATE_WRITE`，进程内滑动窗口（60s），超限返回 HTTP 429。
- 分片上传：`POST /api/upload/init` → `POST /api/upload/{uploadId}/chunk/{index}` → `POST /api/upload/{uploadId}/complete`；完成后可用 `POST /api/ai/{ocr|asr}/uploaded`（body `{uploadId}`）识别大文件。
- 数据源支持环境变量覆盖（`SPRING_DATASOURCE_URL` 等），Docker Compose 用文件型 H2 落卷持久化。

## 路线图
v1.0 已完成第 1~16 周：全链路回归、用户/API 文档、版本检查机制与正式发版。详见根目录 `docs/`。
