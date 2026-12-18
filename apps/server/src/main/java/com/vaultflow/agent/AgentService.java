package com.vaultflow.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 工作流编排（第 12 周）：自定义指令 CRUD、自动打标签、定时汇总周报。
 */
@Service
public class AgentService {

    private static final String TAG_SYSTEM_PROMPT =
            "你是笔记标签助手。根据笔记标题与内容，输出 1~5 个简洁中文标签，用英文逗号分隔，只输出标签本身，不要解释。";
    private static final String WEEKLY_SYSTEM_PROMPT =
            "你是周报助手。根据给出的一周笔记标题与摘要，用 Markdown 输出本周工作周报，包含「本周完成」「关键结论」「下周待办」三节，简明扼要。";
    private static final Pattern TAG_SPLIT = Pattern.compile("[,，、\\s]+");

    private final AgentConfigMapper agentMapper;
    private final NoteMapper noteMapper;
    private final AgentAiService ai;

    public AgentService(AgentConfigMapper agentMapper, NoteMapper noteMapper, AgentAiService ai) {
        this.agentMapper = agentMapper;
        this.noteMapper = noteMapper;
        this.ai = ai;
    }

    public List<AgentConfig> list(String userId) {
        return agentMapper.selectList(new LambdaQueryWrapper<AgentConfig>()
                .eq(AgentConfig::getUserId, userId)
                .orderByDesc(AgentConfig::getCreatedAt));
    }

    public AgentConfig save(String userId, AgentConfig config) {
        String id = config.getId();
        AgentConfig target = id == null || id.isBlank() ? new AgentConfig() : agentMapper.selectById(id);
        if (target != null && !userId.equals(target.getUserId())) {
            throw new IllegalArgumentException("Agent 配置不存在");
        }
        target.setUserId(userId);
        target.setName(config.getName());
        target.setSystemPrompt(config.getSystemPrompt());
        target.setScene(config.getScene());
        target.setAutoTag(Boolean.TRUE.equals(config.getAutoTag()));
        target.setWeeklyReport(Boolean.TRUE.equals(config.getWeeklyReport()));
        target.setWeeklyCron(config.getWeeklyCron() == null || config.getWeeklyCron().isBlank()
                ? "0 0 9 * * MON" : config.getWeeklyCron());
        target.setEnabled(config.getEnabled() == null || config.getEnabled());
        if (target.getId() == null) {
            target.setId(UUID.randomUUID().toString());
            target.setCreatedAt(LocalDateTime.now());
            agentMapper.insert(target);
        } else {
            agentMapper.updateById(target);
        }
        return target;
    }

    public void delete(String userId, String id) {
        AgentConfig config = agentMapper.selectById(id);
        if (config == null || !userId.equals(config.getUserId())) {
            throw new IllegalArgumentException("Agent 配置不存在");
        }
        agentMapper.deleteById(id);
    }

    /** 按名称/ID 解析启用的 Agent 自定义 system prompt；未找到返回 null。 */
    public String resolveSystemPrompt(String userId, String agentIdOrName) {
        if (agentIdOrName == null || agentIdOrName.isBlank()) return null;
        List<AgentConfig> configs = list(userId);
        for (AgentConfig c : configs) {
            if (!Boolean.TRUE.equals(c.getEnabled())) continue;
            if (agentIdOrName.equals(c.getId()) || agentIdOrName.equalsIgnoreCase(c.getName())) {
                return c.getSystemPrompt();
            }
        }
        return null;
    }

    /** 自动打标签：调用 LLM 解析逗号分隔标签，回写笔记。 */
    public List<String> autoTag(String userId, String noteId) {
        Note note = noteMapper.selectById(noteId);
        if (note == null || !userId.equals(note.getUserId())) {
            throw new IllegalArgumentException("笔记不存在");
        }
        String prompt = "标题：" + safe(note.getTitle()) + "\n内容：" + safe(note.getContentMd());
        String raw = ai.chat(userId, prompt, TAG_SYSTEM_PROMPT);
        List<String> tags = parseTags(raw);
        note.setTags(String.join(",", tags));
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);
        return tags;
    }

    public static List<String> parseTags(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        String cleaned = raw.replaceAll("[`*\\[\\]（）()\"']", "").trim();
        Matcher m = TAG_SPLIT.matcher(cleaned);
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        while (m.find()) {
            String t = m.group().trim();
            if (!t.isEmpty() && t.length() <= 20) set.add(t);
            if (set.size() >= 5) break;
        }
        return List.copyOf(set);
    }

    /** 定时周报：汇总最近 7 天未删除笔记，生成 Markdown 周报笔记写回 Inbox。 */
    public Note generateWeeklyReport(String userId) {
        LocalDateTime since = LocalDateTime.now().minusDays(7);
        List<Note> notes = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .eq(Note::getUserId, userId)
                .eq(Note::getIsDeleted, false)
                .ge(Note::getUpdatedAt, since)
                .orderByDesc(Note::getUpdatedAt));
        StringBuilder sb = new StringBuilder();
        for (Note n : notes) {
            if (n.getTitle() != null && n.getTitle().startsWith("周报")) continue;
            String excerpt = safe(n.getContentMd());
            sb.append("- ").append(safe(n.getTitle())).append("：")
                    .append(excerpt.substring(0, Math.min(excerpt.length(), 200))).append("\n");
        }
        String prompt = sb.length() == 0 ? "本周暂无笔记。" : sb.toString();
        String markdown = ai.chat(userId, prompt, WEEKLY_SYSTEM_PROMPT);
        String week = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT));

        Note report = new Note();
        report.setId(UUID.randomUUID().toString());
        report.setUserId(userId);
        report.setTitle("周报 " + week);
        report.setContentMd(markdown);
        report.setTags("周报,自动汇总");
        report.setVersion(1);
        report.setIsDeleted(false);
        report.setCreatedAt(LocalDateTime.now());
        report.setUpdatedAt(LocalDateTime.now());
        noteMapper.insert(report);
        return report;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
