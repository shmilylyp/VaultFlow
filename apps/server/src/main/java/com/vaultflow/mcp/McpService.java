package com.vaultflow.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.ai.AiService;
import com.vaultflow.dto.NoteDto;
import com.vaultflow.entitlement.EntitlementException;
import com.vaultflow.entitlement.EntitlementService;
import com.vaultflow.entity.Note;
import com.vaultflow.knowledge.KnowledgeDto;
import com.vaultflow.knowledge.KnowledgeService;
import com.vaultflow.security.AuthScopes;
import com.vaultflow.service.NoteService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * VaultFlow 内置 MCP Server（第 11 周，外部 AI 工具扩展）。
 * 暴露标准 MCP Tools 供 WorkBuddy / 豆包 / 千问 / Cursor / Claude 等调用。
 * 用户身份来自 JWT 或个人访问令牌（PAT），工具只能访问对应用户的笔记，并按 scopes 限制写入。
 */
@Service
public class McpService {

    private static final Set<String> WRITE_TOOLS = Set.of("create_note", "append_daily_note");

    private final ObjectMapper mapper;
    private final NoteService noteService;
    private final KnowledgeService knowledgeService;
    private final EntitlementService entitlementService;
    private final AiService aiService;

    public McpService(ObjectMapper mapper, NoteService noteService, KnowledgeService knowledgeService,
                      EntitlementService entitlementService, AiService aiService) {
        this.mapper = mapper;
        this.noteService = noteService;
        this.knowledgeService = knowledgeService;
        this.entitlementService = entitlementService;
        this.aiService = aiService;
    }

    public static boolean isWriteTool(String name) {
        return WRITE_TOOLS.contains(name);
    }

    /** 工具清单（MCP tools/list 结构）；writable=false 时仅返回只读工具。 */
    public ObjectNode toolsList(boolean writable) {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = result.putArray("tools");
        tools.add(tool("search_notes", "按关键词检索用户笔记，返回标题、片段与笔记 ID",
                object("query", "string", "检索关键词").toString()));
        tools.add(tool("list_notes", "按目录或标签列出用户笔记摘要（不含正文）",
                "{\"type\":\"object\",\"properties\":{\"folderId\":{\"type\":\"string\"},\"tag\":{\"type\":\"string\"},\"limit\":{\"type\":\"integer\"}}}"));
        tools.add(tool("read_note", "按 ID 读取一篇笔记的完整 Markdown 内容",
                object("noteId", "string", "笔记 ID").toString()));
        tools.add(tool("knowledge_ask", "基于个人笔记库问答，返回带 [编号] 来源引用的答案（需配置 LLM）",
                object("question", "string", "要提问的问题").toString()));
        tools.add(tool("list_tags", "列出用户所有笔记标签", "{\"type\":\"object\",\"properties\":{}}"));
        if (writable) {
            tools.add(tool("create_note", "新建一篇笔记",
                    "{\"type\":\"object\",\"properties\":{\"title\":{\"type\":\"string\"},\"contentMd\":{\"type\":\"string\"},\"folderId\":{\"type\":\"string\"},\"tags\":{\"type\":\"string\"}},\"required\":[\"title\",\"contentMd\"]}"));
            tools.add(tool("append_daily_note", "向当天 Inbox 追加一条带时间戳的速记（Append 不覆盖）",
                    object("text", "string", "要追加的内容").toString()));
            tools.add(tool("summarize_content", "用 AI 总结剪藏的网页/帖子内容，输出 Markdown 摘要（供浏览器剪藏插件使用）",
                    object("text", "string", "待总结的原文").toString()));
        }
        return result;
    }

    public ObjectNode toolsList() {
        return toolsList(true);
    }

    private ObjectNode tool(String name, String description, String schemaJson) {
        ObjectNode tool = mapper.createObjectNode();
        tool.put("name", name);
        tool.put("description", description);
        try {
            tool.set("inputSchema", mapper.readTree(schemaJson));
        } catch (Exception e) {
            throw new IllegalStateException("工具 schema 解析失败", e);
        }
        return tool;
    }

    private ObjectNode object(String field, String type, String description) {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode props = schema.putObject("properties");
        ObjectNode prop = props.putObject(field);
        prop.put("type", type);
        prop.put("description", description);
        schema.putArray("required").add(field);
        return schema;
    }

    /** 执行工具调用，返回 MCP content 数组。 */
    public ObjectNode call(String userId, String name, JsonNode args) {
        JsonNode safeArgs = args == null ? mapper.createObjectNode() : args;
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode item = content.addObject();
        item.put("type", "text");
        try {
            item.put("text", execute(userId, name, safeArgs));
            result.put("isError", false);
        } catch (EntitlementException e) {
            throw e;
        } catch (Exception e) {
            item.put("text", "工具调用失败：" + e.getMessage());
            result.put("isError", true);
        }
        return result;
    }

    private String execute(String userId, String name, JsonNode args) {
        if ("knowledge_ask".equals(name) && !AuthScopes.hasScope("knowledge_ask")) {
            throw new IllegalArgumentException("当前令牌未授权 knowledge_ask 权限");
        }
        entitlementService.requireAdvancedTool(userId, name);
        return switch (name) {
            case "search_notes" -> searchNotes(userId, text(args, "query"));
            case "list_notes" -> listNotes(userId, args);
            case "read_note" -> readNote(userId, text(args, "noteId"));
            case "knowledge_ask" -> knowledgeAsk(userId, text(args, "question"));
            case "create_note" -> createNote(userId, args);
            case "append_daily_note" -> appendDaily(userId, text(args, "text"));
            case "summarize_content" -> summarizeContent(userId, text(args, "text"));
            case "list_tags" -> listTags(userId);
            default -> throw new IllegalArgumentException("未知工具: " + name);
        };
    }

    private String searchNotes(String userId, String query) {
        String scope = AuthScopes.folderScope();
        List<KnowledgeDto.Hit> hits = knowledgeService.search(userId, query, 10);
        if (scope != null && !scope.isBlank()) {
            hits = hits.stream().filter(hit -> {
                try {
                    return scope.equals(noteService.get(userId, hit.getNoteId()).getFolderId());
                } catch (Exception ignored) {
                    return false;
                }
            }).toList();
        }
        if (hits.isEmpty()) return "未找到相关笔记。";
        StringBuilder sb = new StringBuilder("找到以下笔记：\n");
        for (KnowledgeDto.Hit hit : hits) {
            sb.append("- [").append(hit.getNoteId()).append("] ").append(hit.getTitle())
                    .append("：").append(hit.getExcerpt()).append('\n');
        }
        return sb.toString();
    }

    private String listNotes(String userId, JsonNode args) {
        String scope = AuthScopes.folderScope();
        String folderId = scope != null && !scope.isBlank() ? scope : text(args, "folderId");
        String tag = text(args, "tag");
        int limit = args.path("limit").isNumber() ? Math.min(Math.max(args.path("limit").asInt(), 1), 50) : 20;
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (int page = 1; page <= 20 && count < limit; page++) {
            var result = noteService.list(userId, page, 100);
            if (result.getRecords().isEmpty()) break;
            for (Note note : result.getRecords()) {
                if (folderId != null && !folderId.isBlank() && !folderId.equals(note.getFolderId())) continue;
                if (tag != null && !tag.isBlank() && (note.getTags() == null || !note.getTags().contains(tag))) continue;
                sb.append("- [").append(note.getId()).append("] ").append(note.getTitle())
                        .append(" (更新于 ").append(note.getUpdatedAt()).append(") 标签:")
                        .append(nullToEmpty(note.getTags())).append('\n');
                if (++count >= limit) break;
            }
            if (result.getRecords().size() < 100) break;
        }
        return count == 0 ? "暂无符合条件的笔记。" : sb.toString();
    }

    private String knowledgeAsk(String userId, String question) {
        KnowledgeDto.AskResult answer = knowledgeService.ask(userId, question, 5);
        StringBuilder sb = new StringBuilder(answer.getAnswer());
        if (answer.getSources() != null && !answer.getSources().isEmpty()) {
            sb.append("\n\n来源：");
            for (int i = 0; i < answer.getSources().size(); i++) {
                KnowledgeDto.Hit hit = answer.getSources().get(i);
                sb.append("\n[").append(i + 1).append("] ").append(hit.getTitle())
                        .append(" (").append(hit.getNoteId()).append(')');
            }
        }
        return sb.toString();
    }

    private String readNote(String userId, String noteId) {
        Note note = noteService.get(userId, noteId);
        String scope = AuthScopes.folderScope();
        if (scope != null && !scope.isBlank() && !scope.equals(note.getFolderId())) {
            throw new IllegalArgumentException("该笔记不在令牌授权的笔记本范围内");
        }
        return "# " + note.getTitle() + "\n\n" + nullToEmpty(note.getContentMd());
    }

    private String createNote(String userId, JsonNode args) {
        NoteDto.CreateReq req = new NoteDto.CreateReq();
        req.setTitle(text(args, "title"));
        req.setContentMd(text(args, "contentMd"));
        String scope = AuthScopes.folderScope();
        req.setFolderId(scope != null && !scope.isBlank() ? scope : text(args, "folderId"));
        req.setTags(text(args, "tags"));
        Note note = noteService.create(userId, req);
        return "已创建笔记：" + note.getId();
    }

    private String appendDaily(String userId, String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("text 不能为空");
        String title = "速记 " + LocalDate.now();
        String stamp = LocalTime.now().withNano(0).toString();
        NoteDto.CreateReq req = new NoteDto.CreateReq();
        req.setTitle(title);
        req.setContentMd("- " + stamp + " " + text);
        String scope = AuthScopes.folderScope();
        req.setFolderId(scope != null && !scope.isBlank() ? scope : "inbox");
        req.setTags("速记");
        Note note = noteService.create(userId, req);
        return "已追加到速记：" + note.getId();
    }

    private String summarizeContent(String userId, String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("text 不能为空");
        if (!AuthScopes.hasScope("summarize_content") && !AuthScopes.hasScope("write")) {
            throw new IllegalArgumentException("当前令牌未授权 summarize_content 权限");
        }
        String trimmed = text.length() > 12000 ? text.substring(0, 12000) : text;
        return aiService.chat("请用简洁的 Markdown 总结以下网页/帖子内容，保留标题、核心观点、关键数据与待办；不要添加原文没有的信息：\n\n" + trimmed, userId);
    }

    private String listTags(String userId) {
        Set<String> tags = new TreeSet<>();
        String scope = AuthScopes.folderScope();
        for (int page = 1; page <= 20; page++) {
            var result = noteService.list(userId, page, 100);
            if (result.getRecords().isEmpty()) break;
            for (Note note : result.getRecords()) {
                if (scope != null && !scope.isBlank() && !scope.equals(note.getFolderId())) continue;
                for (String tag : nullToEmpty(note.getTags()).split(",")) {
                    if (!tag.isBlank()) tags.add(tag.trim());
                }
            }
            if (result.getRecords().size() < 100) break;
        }
        if (tags.isEmpty()) return "暂无标签。";
        StringBuilder sb = new StringBuilder();
        tags.forEach(tag -> sb.append("- ").append(tag).append('\n'));
        return sb.toString();
    }

    private static String text(JsonNode args, String field) {
        JsonNode node = args.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
