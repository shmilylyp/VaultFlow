package com.vaultflow.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.dto.NoteDto;
import com.vaultflow.entity.Note;
import com.vaultflow.knowledge.KnowledgeService;
import com.vaultflow.service.NoteService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * VaultFlow 内置 MCP Server（第 11 周）。
 * 暴露标准 MCP Tools：search_notes / read_note / create_note / append_daily_note / list_tags。
 * 用户身份来自 JWT（@AuthenticationPrincipal），工具只能访问自己的笔记。
 */
@Service
public class McpService {

    private final ObjectMapper mapper;
    private final NoteService noteService;
    private final KnowledgeService knowledgeService;

    public McpService(ObjectMapper mapper, NoteService noteService, KnowledgeService knowledgeService) {
        this.mapper = mapper;
        this.noteService = noteService;
        this.knowledgeService = knowledgeService;
    }

    /** 工具清单（MCP tools/list 结构）。 */
    public ObjectNode toolsList() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode tools = result.putArray("tools");
        tools.add(tool("search_notes", "按关键词检索用户笔记，返回标题、片段与笔记 ID",
                object("query", "string", "检索关键词").toString()));
        tools.add(tool("read_note", "按 ID 读取一篇笔记的完整 Markdown 内容",
                object("noteId", "string", "笔记 ID").toString()));
        tools.add(tool("create_note", "新建一篇笔记",
                "{\"type\":\"object\",\"properties\":{\"title\":{\"type\":\"string\"},\"contentMd\":{\"type\":\"string\"},\"folderId\":{\"type\":\"string\"},\"tags\":{\"type\":\"string\"}},\"required\":[\"title\",\"contentMd\"]}"));
        tools.add(tool("append_daily_note", "向当天 Inbox 笔记追加一条带时间戳的记录（Append 不覆盖）",
                object("text", "string", "要追加的内容").toString()));
        tools.add(tool("list_tags", "列出用户所有笔记标签", "{\"type\":\"object\",\"properties\":{}}"));
        return result;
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
        } catch (Exception e) {
            item.put("text", "工具调用失败：" + e.getMessage());
            result.put("isError", true);
        }
        return result;
    }

    private String execute(String userId, String name, JsonNode args) {
        return switch (name) {
            case "search_notes" -> searchNotes(userId, text(args, "query"));
            case "read_note" -> readNote(userId, text(args, "noteId"));
            case "create_note" -> createNote(userId, args);
            case "append_daily_note" -> appendDaily(userId, text(args, "text"));
            case "list_tags" -> listTags(userId);
            default -> throw new IllegalArgumentException("未知工具: " + name);
        };
    }

    private String searchNotes(String userId, String query) {
        List<?> hits = knowledgeService.search(userId, query, 10);
        if (hits.isEmpty()) return "未找到相关笔记。";
        StringBuilder sb = new StringBuilder("找到以下笔记：\n");
        for (Object h : hits) {
            var hit = (com.vaultflow.knowledge.KnowledgeDto.Hit) h;
            sb.append("- [").append(hit.getNoteId()).append("] ").append(hit.getTitle())
                    .append("：").append(hit.getExcerpt()).append('\n');
        }
        return sb.toString();
    }

    private String readNote(String userId, String noteId) {
        Note note = noteService.get(userId, noteId);
        return "# " + note.getTitle() + "\n\n" + nullToEmpty(note.getContentMd());
    }

    private String createNote(String userId, JsonNode args) {
        NoteDto.CreateReq req = new NoteDto.CreateReq();
        req.setTitle(text(args, "title"));
        req.setContentMd(text(args, "contentMd"));
        req.setFolderId(text(args, "folderId"));
        req.setTags(text(args, "tags"));
        Note note = noteService.create(userId, req);
        return "已创建笔记：" + note.getId();
    }

    private String appendDaily(String userId, String text) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("text 不能为空");
        String title = "速记 " + LocalDate.now().toString();
        String stamp = java.time.LocalTime.now().withNano(0).toString();
        // 通过 NoteService 创建独立 Inbox 记录（Append 语义：聚合到当天笔记）
        NoteDto.CreateReq req = new NoteDto.CreateReq();
        req.setTitle(title);
        req.setContentMd("- " + stamp + " " + text);
        req.setFolderId("inbox");
        req.setTags("速记");
        Note note = noteService.create(userId, req);
        return "已追加到 Inbox：" + note.getId();
    }

    private String listTags(String userId) {
        // 通过 KnowledgeService 无法列标签，直接读 NoteService 分页提取
        StringBuilder sb = new StringBuilder();
        java.util.Set<String> tags = new java.util.TreeSet<>();
        for (int page = 1; page <= 20; page++) {
            var result = noteService.list(userId, page, 100);
            if (result.getRecords().isEmpty()) break;
            for (Note note : result.getRecords()) {
                String raw = nullToEmpty(note.getTags());
                for (String tag : raw.split(",")) {
                    if (!tag.isBlank()) tags.add(tag.trim());
                }
            }
            if (result.getRecords().size() < 100) break;
        }
        if (tags.isEmpty()) return "暂无标签。";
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
