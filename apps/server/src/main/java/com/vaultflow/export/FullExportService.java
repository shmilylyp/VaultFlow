package com.vaultflow.export;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.upload.UploadService;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 一键全量导出：把服务端全部笔记与附件打包为标准 Markdown 文件夹 ZIP。
 * 消除「怕跑路」心理：产物不依赖 VaultFlow，任何编辑器可直接打开。
 */
@Service
public class FullExportService {

    private final NoteMapper noteMapper;
    private final UploadService uploadService;
    private final ObjectMapper mapper;

    public FullExportService(NoteMapper noteMapper, UploadService uploadService, ObjectMapper mapper) {
        this.noteMapper = noteMapper;
        this.uploadService = uploadService;
        this.mapper = mapper;
    }

    public byte[] buildZip(String userId) throws Exception {
        List<Note> notes = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .eq(Note::getUserId, userId)
                .and(w -> w.eq(Note::getIsDeleted, false).or().isNull(Note::getIsDeleted))
                .orderByAsc(Note::getCreatedAt));
        List<UploadService.AttachmentView> attachments = uploadService.listAttachments(userId);
        Map<String, String> attachmentPaths = new LinkedHashMap<>();
        for (UploadService.AttachmentView a : attachments) {
            attachmentPaths.put(a.getId(), safeFileName(a.getFilename()));
        }

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Set<String> used = new HashSet<>(Set.of("readme.md"));
        List<String> missing = new ArrayList<>();
        Map<String, byte[]> available = new LinkedHashMap<>();
        for (UploadService.AttachmentView a : attachments) {
            try {
                available.put(a.getId(), uploadService.readAttachment(userId, a.getId()));
            } catch (Exception e) {
                missing.add(a.getFilename());
                attachmentPaths.remove(a.getId());
            }
        }
        try (ZipOutputStream zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            for (Note note : notes) {
                String dir = note.getFolderId() == null ? "" : java.util.Arrays.stream(note.getFolderId().split("/")).map(FullExportService::safeFileName).collect(java.util.stream.Collectors.joining("/")) + "/";
                String filename = unique(used, dir + safeFileName(note.getTitle()) + ".md");
                String content = rewriteAttachments(note.getContentMd(), attachmentPaths, (int) dir.chars().filter(c -> c == '/').count());
                String markdown = frontmatter(note) + content;
                put(zip, filename, markdown.getBytes(StandardCharsets.UTF_8));
            }
            int writtenAttachments = 0;
            for (var entry : available.entrySet()) {
                put(zip, "attachments/" + entry.getKey() + "-" + attachmentPaths.get(entry.getKey()), entry.getValue());
                writtenAttachments++;
            }
            String readme = "# VaultFlow 全量备份\n\n"
                    + "- 导出时间：" + LocalDateTime.now() + "\n"
                    + "- 笔记本：" + notes.size() + " 篇（标准 Markdown + YAML 元数据）\n"
                    + "- 附件：" + writtenAttachments + " 个，位于 `attachments/`\n\n"
                    + (missing.isEmpty() ? "" : "- 未备份附件：" + String.join("、", missing) + "\n\n")
                    + "所有文件均为开放格式，可直接拷贝到 Obsidian / Typora / VS Code 等任意工具使用。\n";
            put(zip, "README.md", readme.getBytes(StandardCharsets.UTF_8));
            Map<String, Object> manifest = new HashMap<>();
            manifest.put("product", "VaultFlow");
            manifest.put("exportedAt", LocalDateTime.now().toString());
            manifest.put("noteCount", notes.size());
            manifest.put("attachmentCount", writtenAttachments);
            manifest.put("format", "markdown-folder-zip");
            manifest.put("missingAttachments", missing);
            put(zip, "manifest.json", mapper.writeValueAsBytes(manifest));
        }
        return buffer.toByteArray();
    }

    private static String frontmatter(Note note) {
        StringBuilder sb = new StringBuilder("---\n");
        sb.append("title: ").append(quote(note.getTitle())).append('\n');
        sb.append("tags: [").append(tags(note.getTags())).append("]\n");
        if (note.getFolderId() != null && !note.getFolderId().isBlank()) {
            sb.append("folder: ").append(quote(note.getFolderId())).append('\n');
        }
        if (note.getCreatedAt() != null) sb.append("created: ").append(quote(note.getCreatedAt().toString())).append('\n');
        if (note.getUpdatedAt() != null) sb.append("updated: ").append(quote(note.getUpdatedAt().toString())).append('\n');
        return sb.append("---\n\n").toString();
    }

    private static String tags(String raw) {
        if (raw == null || raw.isBlank()) return "";
        StringBuilder sb = new StringBuilder();
        for (String tag : raw.split(",")) {
            String clean = tag.trim();
            if (clean.isEmpty()) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(quote(clean));
        }
        return sb.toString();
    }

    private static String quote(String value) {
        return "\"" + (value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"")) + "\"";
    }

    /** 将服务端附件 URL 改写为相对路径，导出后离线可打开。 */
    private static String rewriteAttachments(String markdown, Map<String, String> attachmentPaths, int depth) {
        if (markdown == null || markdown.isBlank()) return "";
        return java.util.regex.Pattern.compile("(?:https?://[^\\s\"'()]+)?/api/upload/([A-Za-z0-9]+)/file")
                .matcher(markdown)
                .replaceAll(m -> java.util.regex.Matcher.quoteReplacement(relativeAttachment(m.group(0), m.group(1), attachmentPaths, depth)));
    }

    private static String relativeAttachment(String original, String id, Map<String, String> attachmentPaths, int depth) {
        if (!attachmentPaths.containsKey(id)) return original;
        return "../".repeat(depth) + "attachments/" + id + "-"
                + java.net.URLEncoder.encode(attachmentPaths.get(id), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String unique(Set<String> used, String path) {
        String candidate = path;
        int i = 2;
        while (!used.add(candidate.toLowerCase())) {
            candidate = path.replaceFirst("\\.md$", "-" + i + ".md");
            i++;
        }
        return candidate;
    }

    private static String safeFileName(String raw) {
        String clean = raw == null ? "" : raw.trim();
        clean = clean.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_")
                .replaceAll("\\s+", " ")
                .replaceAll("[. ]+$", "");
        if (clean.length() > 100) clean = clean.substring(0, 100);
        return clean.isEmpty() ? "未命名" : clean;
    }

    private static void put(ZipOutputStream zip, String path, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(bytes);
        zip.closeEntry();
    }
}
