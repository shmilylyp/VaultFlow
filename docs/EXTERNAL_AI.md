# VaultFlow 外部 AI 工具接入指南（WorkBuddy / 豆包 / 千问）

让 WorkBuddy、豆包/扣子、千问/Qwen Code、Cursor、Claude Desktop 等外部 AI 工具直接读写你的 VaultFlow 笔记库。

## 1. 方式与前提

VaultFlow 提供两条接入路径：

| 路径 | 端点 | 适用 |
| :--- | :--- | :--- |
| 标准 MCP（Streamable HTTP / JSON-RPC 2.0） | `POST /mcp` | WorkBuddy 自定义 MCP、扣子空间 MCP、Qwen Code、Cursor、Claude Desktop |
| 简化 HTTP 工具调用 | `POST /api/tools/call` | 仅支持 HTTP 插件 / Function Calling 的平台 |

**网络前提**：云端 AI 工具无法访问 `localhost`。本机调试可用 `http://localhost:8080`；正式接入 WorkBuddy/豆包/千问需把后端部署到 HTTPS 公网地址（见 [DEPLOYMENT.md](DEPLOYMENT.md)，Caddy 已配置 `/mcp` 与 `/api/tools/*` 反代）。

## 2. 创建个人访问令牌（PAT）

JWT 会过期，不适合长期配置在外部工具里。用 PAT 代替：

1. 桌面端进入「AI 助手 → 外部接入」。
2. 选择目标工具（WorkBuddy / 豆包 / 千问 / Cursor / Claude / 自定义），填令牌名。
3. 选择权限：默认**只读**（检索/读取/列标签/知识库问答）；勾选「允许写入」后可用 `create_note` / `append_daily_note`。
4. 点「创建访问令牌」，**明文只在创建时显示一次**，立即复制。

也可用 API 创建：

```bash
curl -X POST http://localhost:8080/api/tokens \
  -H "Authorization: Bearer <JWT>" \
  -H 'Content-Type: application/json' \
  -d '{"name":"我的豆包","client":"doubao","scopes":["read","write"]}'
```

安全设计：

- 数据库仅存 SHA-256 摘要，不存明文；列表只显示 `vf_pat_XXXXXXXX` 前缀。
- PAT 仅限 `/mcp` 与 `/api/tools/*`，泄露后无法调用笔记/账号/AI 计费等其它接口。
- 可在「外部接入 → 已有令牌」一键撤销，立即失效；支持查看最后使用时间。

## 3. 各工具接入步骤

### 3.1 WorkBuddy

1. 在「外部接入」选择 **WorkBuddy**，创建 PAT 并复制 MCP 配置。
2. 把配置写入 `~/.workbuddy/mcp.json` 的 `mcpServers`：

```json
{
  "mcpServers": {
    "vaultflow": {
      "url": "https://vaultflow.shmilylyp.cn/mcp",
      "headers": { "Authorization": "Bearer <PAT>" }
    }
  }
}
```

3. 在 WorkBuddy 连接器管理页启用 `vaultflow`，之后可在对话中直接说「搜一下我笔记里关于 xx 的内容」。
4. 也可配成 WorkBuddy Skill：在技能说明里写明「涉及个人笔记时先调用 vaultflow MCP 的 search_notes / read_note」。

### 3.2 豆包 / 扣子

1. 创建 PAT（`client=doubao`）。
2. 打开扣子空间 → 添加 MCP 服务 → 选择「HTTP / Streamable HTTP」：
   - URL：`https://vaultflow.shmilylyp.cn/mcp`
   - 鉴权：Header `Authorization`，值 `Bearer <PAT>`
3. 若平台只支持 HTTP 插件，改用「HTTP 插件模板」：
   - 请求地址：`POST https://vaultflow.shmilylyp.cn/api/tools/call`
   - Header：`Authorization: Bearer <PAT>`、`Content-Type: application/json`
   - Body：`{"name":"search_notes","arguments":{"query":"周报"}}`
4. 在 Bot / Agent 的工具列表中启用对应服务。

### 3.3 千问 / Qwen Code

1. 创建 PAT（`client=qwen`）。
2. MCP 方式：把配置写入 `~/.qwen/settings.json`（或客户端的 MCP 配置文件）的 `mcpServers`：

```json
{
  "mcpServers": {
    "vaultflow": {
      "url": "https://vaultflow.shmilylyp.cn/mcp",
      "headers": { "Authorization": "Bearer <PAT>" }
    }
  }
}
```

3. 重启客户端；若平台只支持自定义 HTTP 工具，使用上面的 `/api/tools/call` 模板。

### 3.4 Cursor / Claude Desktop

同样在各自 MCP 配置文件（`~/.cursor/mcp.json`、`claude_desktop_config.json`）的 `mcpServers` 中粘贴配置并重启。

## 4. 工具清单（7 个）

| 工具 | 权限 | 参数 | 说明 |
| :--- | :--- | :--- | :--- |
| `search_notes` | read | `query` | 全文检索，返回标题、片段、笔记 ID |
| `list_notes` | read | `folderId?`, `tag?`, `limit?` | 按目录/标签列出笔记摘要 |
| `read_note` | read | `noteId` | 读取完整 Markdown |
| `knowledge_ask` | read | `question` | 基于笔记库问答，附 `[n]` 来源（需配置 LLM） |
| `list_tags` | read | 无 | 列出所有标签 |
| `create_note` | write | `title`, `contentMd`, `folderId?`, `tags?` | 新建笔记 |
| `append_daily_note` | write | `text` | 追加带时间戳速记到当天 Inbox |

只读 PAT 调用写工具会返回 `-32602` 权限错误；HTTP 插件路径返回 `{code: 400, message: "只读令牌不能调用写工具"}`。

## 5. 协议兼容与调用示例

- 支持 `initialize` / `ping` / `notifications/initialized` / `tools/list` / `tools/call` / `resources/list` / `prompts/list`。
- 协议版本协商支持 `2024-11-05`、`2025-03-26`、`2025-06-18`；`initialize` 返回 `Mcp-Session-Id` 响应头。
- JSON-RPC 通知（无 `id`）返回 `202 Accepted` 空体，避免严格客户端报解析错误。

```bash
curl -X POST https://vaultflow.shmilylyp.cn/mcp \
  -H "Authorization: Bearer <PAT>" \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'

curl -X POST https://vaultflow.shmilylyp.cn/api/tools/call \
  -H "Authorization: Bearer <PAT>" \
  -H 'Content-Type: application/json' \
  -d '{"name":"append_daily_note","arguments":{"text":"记录一个想法"}}'
```

## 6. 常见问题

- **连不上**：云端工具访问 `localhost` 必然失败，需 HTTPS 公网地址；检查 Caddy 反代与防火墙。
- **401 / 403**：PAT 已撤销或填错；PAT 调用账号接口会被拒绝（仅限工具端点）。
- **只读工具能用、写笔记失败**：创建 PAT 时未勾选「允许写入」，需新建带 `write` scope 的令牌。
- **知识库问答报错**：`knowledge_ask` 依赖 BYOK LLM 配置，先在「AI 助手」配置模型；纯检索用 `search_notes` 不依赖 LLM。
