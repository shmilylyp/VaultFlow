# VaultFlow API 参考（v1.0）

## 1. 通用约定

- Base URL：`http://localhost:8090`。
- 除标注「公开」的接口外，均需 `Authorization: Bearer <JWT>`；外部 AI 工具可用 `Authorization: Bearer <PAT>`（`vf_pat_` 开头），但 PAT 仅限 `/mcp` 与 `/api/tools/*`，不能调用账号 API。
- 响应包装：`{ "code": 0, "message": "ok", "data": ..., "timestamp": 1730000000000 }`；`code != 0` 为业务错误。
- 错误：401 登录过期、403 无权限、429 限流、5xx 服务端异常。
- 限流：进程内 60s 滑动窗口，默认 auth 10 / ai 30 / write 120 次。
- 共享 SDK：`@vaultflow/api-sdk` 提供 `ApiClient`，桌面端与小程序共用，可注入 `fetcher` / `fileUploader` / `streamFetcher`。

## 2. 版本与鉴权

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| GET | `/api/version` | 公开；返回 `{version, releaseUrl, notes}` |
| POST | `/api/auth/register` | 公开；注册 |
| POST | `/api/auth/login` | 公开；返回 JWT 与用户信息 |
| POST | `/api/pairing/code` | 需 JWT；桌面端生成 6 位配对码（10 分钟有效，单账号单码） |
| GET | `/api/pairing/status?code=` | 需 JWT；桌面端轮询配对码是否已被手机领取 |
| POST | `/api/pairing/claim` | 公开；手机端凭码领取一次性配对令牌（15 分钟，单码限 5 次尝试） |
| POST | `/api/pairing/exchange` | 公开；用一次性令牌换取正式 JWT，等同登录，令牌用后即焚 |

## 3. 笔记与同步

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| GET | `/api/notes?page=&size=` | 分页列表 |
| GET | `/api/notes/{id}` | 详情 |
| POST | `/api/notes` | 新建；`tags` 为逗号字符串 |
| PUT | `/api/notes/{id}` | 更新（带 version 乐观校验） |
| DELETE | `/api/notes/{id}` | 删除 |
| GET | `/api/sync/status` | 公开；同步状态 |
| POST | `/api/sync/test` | 连通性测试 |
| GET | `/api/sync/providers` | 同步源列表 |
| POST | `/api/sync/provider/{type}/switch` | 运行时切换 |
| POST | `/api/sync/provider/{type}/test` | 指定源连通性测试 |
| GET | `/api/sync/pull?cursor=` | 增量拉取 |
| POST | `/api/sync/push` | 增量推送 `{changes:[...]}` |

## 4. AI / 知识库 / Agent

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| GET/POST/DELETE | `/api/ai/providers` | BYOK 配置管理（不返回 Key） |
| POST | `/api/ai/chat` | 普通对话 `{prompt}` |
| POST | `/api/ai/chat/stream` | SSE：`delta` / `done` / `error` |
| POST | `/api/ai/ocr` / `/api/ai/asr` | multipart `file` |
| POST | `/api/ai/{ocr\|asr}/uploaded` | 大文件合并后识别 |
| GET | `/api/knowledge/search?q=&topK=` | 全文检索 + 轻量重排 |
| POST | `/api/knowledge/ask` | `{question, topK}` → `{answer, sources}` |
| GET/POST/DELETE | `/api/agent/configs` | Agent 配置 CRUD |
| POST | `/api/agent/auto-tag` | 自动打标签 |
| POST | `/api/agent/weekly-report` | 生成周报笔记 |
| GET | `/api/agent/billing` | 计费视图 |
| POST | `/api/agent/billing/mode` | 切换 `AUTO`/`BYOK`/`HOSTED` |
| GET | `/api/agent/call-logs?page=&size=` | 调用审计 |

## 5. 上传 / 分享 / 发布 / MCP

| 方法 | 路径 | 说明 |
| :--- | :--- | :--- |
| POST | `/api/upload/init` | 分片初始化 |
| POST | `/api/upload/{uploadId}/chunk/{index}` | 上传分片（multipart `file`） |
| POST | `/api/upload/{uploadId}/complete` | 合并分片 |
| GET/POST/DELETE | `/api/share` | 分享链接管理 |
| GET | `/api/share/mine` | 我的分享 |
| GET | `/api/share/view/{shareId}?password=` | 公开；读取分享内容 |
| GET/POST | `/api/share/{shareId}/comments` | 公开；评论/回复 |
| GET | `/api/share/notifications?unreadOnly=` | 通知 |
| POST | `/api/share/notifications/{id}/read` | 标记已读 |
| GET | `/s/{shareId}` | 公开；内联 Web 阅读页 |
| GET/POST/DELETE | `/api/publish/drafts` | 草稿箱 |
| POST | `/api/publish/drafts/{id}/published` | 标记已发布 |
| GET/POST | `/api/tokens` | 个人访问令牌列表 / 创建（仅 JWT） |
| DELETE | `/api/tokens/{id}` | 撤销令牌（仅 JWT） |
| POST | `/api/tools/call` | 简化工具调用 `{name, arguments}`，JWT/PAT 均可 |
| POST | `/mcp` | MCP JSON-RPC 2.0，详见 [MCP.md](MCP.md) 与 [EXTERNAL_AI.md](EXTERNAL_AI.md) |

## 6. 返回示例

```bash
curl -X POST http://localhost:8090/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo"}'
```

```json
{
  "code": 0,
  "message": "ok",
  "data": { "token": "<JWT>", "tokenType": "Bearer", "expiresIn": 604800, "user": { "id": "..." } },
  "timestamp": 1730000000000
}
```

完整路径契约由 `pnpm regression` 自动核对 SDK 与 Java Controller，避免前后端漂移。
