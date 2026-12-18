# VaultFlow MCP 接入说明（v1.0）

内置 MCP Server 让 Cursor、Claude Desktop 等外部 Agent 用同一个 JWT 读写当前用户的笔记。

## 1. 端点与鉴权

- URL：`POST http://localhost:8080/mcp`
- 协议：JSON-RPC 2.0（Streamable HTTP 风格）
- Header：`Authorization: Bearer <JWT>`、`Content-Type: application/json`
- 身份隔离：所有工具只访问该 JWT 对应用户的数据。

客户端配置示例：

```json
{
  "mcpServers": {
    "vaultflow": {
      "url": "http://localhost:8080/mcp",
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
| `tools/list` | 列出五个工具及 JSON Schema |
| `tools/call` | 执行工具，参数 `{name, arguments}` |

示例：

```bash
curl -X POST http://localhost:8080/mcp \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
```

```bash
curl -X POST http://localhost:8080/mcp \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"search_notes","arguments":{"query":"周报"}}}'
```

## 3. 工具清单

| 工具 | 参数 | 行为 |
| :--- | :--- | :--- |
| `search_notes` | `query: string` | 知识库检索，返回标题、片段、笔记 ID |
| `read_note` | `noteId: string` | 读取完整 Markdown |
| `create_note` | `title`, `contentMd` 必填；`folderId`, `tags` 可选 | 新建笔记，tags 为逗号分隔字符串 |
| `append_daily_note` | `text: string` | 创建当天 Inbox 笔记，Append 语义不覆盖 |
| `list_tags` | 无 | 列出当前用户全部标签 |

`tools/call` 返回 `{content:[{type:"text",text:"..."}], isError:false}`；失败时 `isError:true` 且 text 含错误原因。

## 4. 注意事项

- JWT 过期后需重新登录并更新客户端配置。
- 工具调用计入接口限流；高频 Agent 建议调低并发。
- `/mcp` 与笔记 API 共用账号体系，不单独发 Token。
