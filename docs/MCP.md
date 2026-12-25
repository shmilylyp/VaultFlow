# VaultFlow MCP 接入说明（v1.0）

内置 MCP Server 让 WorkBuddy、豆包/扣子、千问/Qwen Code、Cursor、Claude Desktop 等外部 Agent 读写当前用户的笔记。

> 长期接入请使用个人访问令牌（PAT）而非短期 JWT，详见 [EXTERNAL_AI.md](EXTERNAL_AI.md)。

## 1. 端点与鉴权

- URL：`POST http://localhost:8090/mcp`
- 协议：JSON-RPC 2.0（Streamable HTTP 风格）
- Header：`Authorization: Bearer <JWT 或 vf_pat_ 个人访问令牌>`、`Content-Type: application/json`
- 身份隔离：所有工具只访问该凭据对应用户的数据；只读 PAT 无法调用写工具。
- 协议兼容：支持 `2024-11-05` / `2025-03-26` / `2025-06-18` 版本协商、`Mcp-Session-Id` 响应头、`notifications/initialized` 通知（202 空体）、`resources/list` 与 `prompts/list`。

客户端配置示例：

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

桌面端「AI 助手 → MCP」页可一键复制这段配置。

## 2. 方法

| method | 说明 |
| :--- | :--- |
| `initialize` | 握手，返回协议版本与能力 |
| `ping` | 存活检查 |
| `tools/list` | 列出当前凭据可用工具及 JSON Schema |
| `resources/list` / `prompts/list` | 返回空列表（兼容严格 MCP 客户端） |
| `tools/call` | 执行工具，参数 `{name, arguments}` |

示例：

```bash
curl -X POST http://localhost:8090/mcp \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
```

```bash
curl -X POST http://localhost:8090/mcp \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"search_notes","arguments":{"query":"周报"}}}'
```

## 3. 工具清单

| 工具 | 权限 | 参数 | 行为 |
| :--- | :--- | :--- | :--- |
| `search_notes` | read | `query: string` | 知识库检索，返回标题、片段、笔记 ID |
| `list_notes` | read | `folderId?`, `tag?`, `limit?` | 按目录/标签列出笔记摘要 |
| `read_note` | read | `noteId: string` | 读取完整 Markdown |
| `knowledge_ask` | read | `question: string` | 带 `[n]` 来源引用的知识库问答 |
| `list_tags` | read | 无 | 列出当前用户全部标签 |
| `create_note` | write | `title`, `contentMd` 必填；`folderId`, `tags` 可选 | 新建笔记，tags 为逗号分隔字符串 |
| `append_daily_note` | write | `text: string` | 创建当天 Inbox 笔记，Append 语义不覆盖 |

`tools/call` 返回 `{content:[{type:"text",text:"..."}], isError:false}`；失败时 `isError:true` 且 text 含错误原因。

## 4. 注意事项

- 长期接入请创建 PAT（`/api/tokens`），JWT 过期后需重新登录并更新客户端配置。
- 工具调用计入接口限流；高频 Agent 建议调低并发。
- PAT 仅限 `/mcp` 与 `/api/tools/*`，可在桌面端一键撤销。
- 豆包/千问等仅支持 HTTP 插件的平台可直接调用 `POST /api/tools/call`，详见 [EXTERNAL_AI.md](EXTERNAL_AI.md)。
