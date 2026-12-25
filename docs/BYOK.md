# BYOK AI 配置指南（v1.0）

BYOK（Bring Your Own Key）：用户自带 OpenAI 兼容服务凭据，服务端只做加密存储与代理转发。

## 1. 主密钥

```bash
export APP_CRYPTO_KEY="$(openssl rand -hex 32)"
```

- API Key 通过 AES-GCM 加密落库；查询接口永不返回明文或密文。
- 更换主密钥会导致已有密文不可解，需重新配置 providers。
- Docker 部署时对应 `VF_CRYPTO_KEY`。

## 2. 添加提供者

```bash
TOKEN="<登录得到的 JWT>"

curl -X POST http://localhost:8090/api/ai/providers \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "capability": "LLM",
    "baseUrl": "https://api.deepseek.com/v1",
    "apiKey": "<你的 API Key>",
    "modelName": "deepseek-chat",
    "isDefault": true
  }'
```

字段说明：

| 字段 | 取值 | 说明 |
| :--- | :--- | :--- |
| `capability` | `LLM` / `OCR` / `ASR` | 用途；同一服务可配置多条 |
| `baseUrl` | URL | **含 `/v1` 前缀**，适配器会拼接 `/chat/completions` 或 `/audio/transcriptions` |
| `apiKey` | string | 仅写入时传入，响应不返回 |
| `modelName` | string | LLM/OCR 用聊天模型名；ASR 用转写模型名 |
| `isDefault` | boolean | 同 capability 的默认项 |

示例 Base URL：OpenAI `https://api.openai.com/v1`、DeepSeek `https://api.deepseek.com/v1`、通义千问兼容模式 `https://dashscope.aliyuncs.com/compatible-mode/v1`。

## 3. 调用方式

- `POST /api/ai/chat`：普通对话，body `{prompt}`。
- `POST /api/ai/chat/stream`：SSE 流式，body `{prompt, scene, providerId}`；`scene` = `SUMMARY`/`EXPAND`/`POLISH`/`TRANSLATE`；事件 `delta` / `done` / `error`。
- `POST /api/ai/ocr`：multipart `file`，返回 `{markdown}`（视觉模型走 `/chat/completions`）。
- `POST /api/ai/asr`：multipart `file`，返回 `{text}`（走 `/audio/transcriptions`）。
- 大文件：`POST /api/upload/init` → `POST /api/upload/{uploadId}/chunk/{index}` → `POST /api/upload/{uploadId}/complete` → `POST /api/ai/{ocr|asr}/uploaded`。

## 4. 官方托管（可选）

```bash
export APP_HOSTED_ENABLED=true
export APP_HOSTED_BASE_URL=https://api.openai.com/v1
export APP_HOSTED_API_KEY="<服务端统一凭据>"
export APP_HOSTED_MODEL=gpt-4o-mini
export APP_DEFAULT_QUOTA=1000000
```

Agent 计费模式 `AUTO` 会按用户是否配置 BYOK 自动选轨；`HOSTED` 按 tokens 扣额度。官方凭据只允许环境变量注入，仓库不保存。

## 5. 故障排查

- 401 / 模型不存在：检查 `baseUrl` 是否含 `/v1`、`modelName` 是否匹配供应商。
- OCR 空结果：视觉模型需支持 `image_url` 输入。
- ASR 失败：确认模型支持 `audio/transcriptions` 与上传的 mime 类型。
- 解密失败：主密钥被更换，重新提交 provider 配置即可。
