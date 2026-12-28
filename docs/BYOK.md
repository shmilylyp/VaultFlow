# 自定义 AI 账号：3 步配好

> 「自定义 AI 账号」就是用自己的 AI 服务密钥来总结、润色、问答。密钥加密保存，页面不会回传明文；第三方模型费用由你与 AI 服务商直接结算。

## 一、3 步接入（推荐）

1. 点顶栏「登录 / 注册」并登录，然后打开左侧「设置 → 自定义 AI 账号」。
2. ① 选择 AI 服务商（DeepSeek / 通义千问 / OpenAI / Kimi / 智谱 AI）；② 到该服务商后台「API 密钥 / Key 管理」页面创建并复制密钥，粘贴到输入框。
3. ③ 点「测试连接并保存」。看到「连接成功，AI 助手已可以使用」即可回到「AI 助手」开始用。

**不用填的内容**：服务地址与模型名称已按所选服务商自动填好，折叠在「高级参数」里，普通用户无需改动。

## 二、怎么用

- 在「AI 助手」选择「对话」：总结、扩写、润色、翻译，或把结果「应用到笔记」。
- 选择「知识库」：直接问「我的笔记里关于 XX 写了什么」，回答会带 `[编号]` 出处，点一下跳回原笔记。
- 图片识别与录音转写：在「用途」里分别选「图片识别文字」「录音转文字」，再选支持该能力的服务商密钥。

## 三、报错怎么办（中文可执行建议）

| 提示 | 怎么处理 |
| :--- | :--- |
| 密钥无效或已过期 | 到 AI 服务商后台重新复制密钥，粘贴后重试；注意不要带多余空格 |
| 服务地址或模型名不匹配 | 展开「高级参数」，核对服务地址（通常以 `/v1` 结尾）与模型名称 |
| 请求过于频繁或余额不足 | 稍后再试，或在服务商后台查看账户余量 |
| 暂时连不上 AI 服务 | 检查网络，或展开「高级参数」核对服务地址是否可访问 |
| 还没登录 | 先点顶栏「登录 / 注册」，再回来配置 |

## 四、用自己的账号还是官方额度？

- **自定义 AI 账号**：接入自己的密钥，调用走你的账号，密钥加密保存，不额外扣官方额度。
- **官方额度**：提供有限免费体验，用完后可购买加油包，或切回自己的 AI 账号。
- 切换入口：额度页的「接入自己的 AI 账号」；已接入密钥时系统会自动优先使用。

## 五、术语一句话解释

| 名称 | 一句话解释 |
| :--- | :--- |
| API Key（密钥） | 代替密码授权应用调用 AI 服务的一串字符，可在服务商后台随时撤销 |
| 服务地址（高级，Base URL / Endpoint） | AI 服务的网络入口地址，选好服务商后通常自动填好 |
| 模型（高级，Model ID） | 具体使用的 AI 模型名称，如 `deepseek-chat`、`gpt-4o-mini` |
| 加密保存 | 密钥在服务端以 AES-GCM 加密落库，查询接口不返回明文或密文 |

## 六、给开发者：接口与自部署字段

以下内容面向自部署与集成场景，普通用户无需配置。

### 主密钥

```bash
export APP_CRYPTO_KEY="$(openssl rand -hex 32)"
```

- Docker 部署时对应 `VF_CRYPTO_KEY`；更换主密钥会导致已有密文不可解，需重新提交模型配置。
- 官方托管凭据仅允许环境变量注入：`APP_HOSTED_ENABLED`、`APP_HOSTED_BASE_URL`、`APP_HOSTED_API_KEY`、`APP_HOSTED_MODEL`、`APP_DEFAULT_QUOTA`。

### 保存模型配置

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

| 字段 | 取值 | 说明 |
| :--- | :--- | :--- |
| `capability` | `LLM` / `OCR` / `ASR` | 用途；同一服务可配置多条 |
| `baseUrl` | URL | **含 `/v1` 前缀**，适配器会拼接 `/chat/completions` 或 `/audio/transcriptions` |
| `apiKey` | string | 仅写入时传入，响应不返回 |
| `modelName` | string | LLM/OCR 用聊天模型名；ASR 用转写模型名 |
| `isDefault` | boolean | 同 capability 的默认项 |

示例服务地址：OpenAI `https://api.openai.com/v1`、DeepSeek `https://api.deepseek.com/v1`、通义千问兼容模式 `https://dashscope.aliyuncs.com/compatible-mode/v1`。

### 调用与排障

- `POST /api/ai/chat`：普通对话，body `{prompt}`。
- `POST /api/ai/chat/stream`：SSE 流式，body `{prompt, scene, providerId}`；`scene` = `SUMMARY`/`EXPAND`/`POLISH`/`TRANSLATE`；事件 `delta` / `done` / `error`。
- `POST /api/ai/ocr`：multipart `file`，返回 `{markdown}`（视觉模型走 `/chat/completions`）。
- `POST /api/ai/asr`：multipart `file`，返回 `{text}`（走 `/audio/transcriptions`）。
- 大文件：`POST /api/upload/init` → `POST /api/upload/{uploadId}/chunk/{index}` → `POST /api/upload/{uploadId}/complete` → `POST /api/ai/{ocr|asr}/uploaded`。
- 401 / 模型不存在：检查 `baseUrl` 是否含 `/v1`、`modelName` 是否匹配供应商。
- OCR 空结果：视觉模型需支持 `image_url` 输入。
- ASR 失败：确认模型支持 `audio/transcriptions` 与上传的 mime 类型。
- 解密失败：主密钥被更换，重新提交配置即可。

更多技术细节见 [开发者文档](DEVELOPER.md)。
