package com.vaultflow.imports;

import com.vaultflow.dto.NoteDto;
import com.vaultflow.entity.Note;
import com.vaultflow.service.NoteService;
import com.vaultflow.upload.UploadService;
import lombok.Data;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 多平台一键导入：Obsidian 仓库（保留 [[双链]] 与附件）、flomo（HTML / CSV 导出包）、标准 Markdown 文件夹。
 * 先 preview 统计，再 commit 落库；附件经 UploadService 注册，可被全量导出带出。
 */
@Service
public class ImportService {

    private static final int MAX_ZIP_BYTES = 50 * 1024 * 1024;
    private static final int MAX_ENTRY_BYTES = 20 * 1024 * 1024;

    private final NoteService noteService;
    private final UploadService uploadService;

    public ImportService(NoteService noteService, UploadService uploadService) {
        this.noteService = noteService;
        this.uploadService = uploadService;
    }

    @Data
    public static class Preview {
        private String source;
        private int totalNotes;
        private int totalAttachments;
        private List<String> sampleTitles = new ArrayList<>();
        private List<String> attachmentNames = new ArrayList<>();
    }

    @Data
    public static class CommitResult {
        private String source;
        private int imported;
        private int attachments;
        private int skipped;
        private List<String> titles = new ArrayList<>();
        private List<String> noteIds = new ArrayList<>();
    }

    private record ParsedNote(String title, String contentMd, String folderId, String tags, String archivePath) {}
    private record Parsed(byte[] zip, String source, List<ParsedNote> notes,
                          Map<String, byte[]> attachments, int skipped, boolean ownBackup) {}

    public Preview preview(MultipartFile file, String sourceHint) throws IOException {
        Parsed parsed = parse(file, sourceHint);
        Preview view = new Preview();
        view.setSource(parsed.source());
        view.setTotalNotes(parsed.notes().size());
        view.setTotalAttachments(parsed.attachments().size());
        view.setSampleTitles(parsed.notes().stream().limit(12).map(ParsedNote::title).toList());
        view.setAttachmentNames(new ArrayList<>(parsed.attachments().keySet()).stream().limit(20).toList());
        return view;
    }

    public CommitResult commit(String userId, MultipartFile file, String sourceHint) throws IOException {
        Parsed parsed = parse(file, sourceHint);
        Map<String, String> attachmentUrls = new LinkedHashMap<>();
        int attached = 0;
        for (var entry : parsed.attachments().entrySet()) {
            String name = entry.getKey();
            String mime = guessMime(name);
            String url = uploadService.importAttachment(userId, name, mime, entry.getValue());
            attachmentUrls.put(name.toLowerCase(Locale.ROOT), url);
            attachmentUrls.put(name.substring(name.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT), url);
            attached++;
        }
        CommitResult result = new CommitResult();
        result.setSource(parsed.source());
        result.setAttachments(attached);
        result.setSkipped(parsed.skipped());
        for (ParsedNote note : parsed.notes()) {
            NoteDto.CreateReq req = new NoteDto.CreateReq();
            req.setTitle(note.title());
            req.setContentMd(rewriteMarkdownAttachments(rewriteObsidianAttachments(note.contentMd(), attachmentUrls), note.archivePath(), attachmentUrls, parsed.ownBackup()));
            req.setFolderId(note.folderId());
            req.setTags(note.tags());
            Note created = noteService.create(userId, req);
            result.setImported(result.getImported() + 1);
            result.getNoteIds().add(created.getId());
            if (result.getTitles().size() < 30) result.getTitles().add(created.getTitle());
        }
        return result;
    }

    private Parsed parse(MultipartFile file, String sourceHint) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("请选择导入 ZIP 文件");
        if (file.getSize() > MAX_ZIP_BYTES) throw new IllegalArgumentException("导入包不能超过 50MB");
        byte[] zip = file.getBytes();
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/').replaceAll("^/+", "");
                if (name.startsWith("__MACOSX/") || name.contains("/.") || name.startsWith(".")) {
                    zis.closeEntry();
                    continue;
                }
                byte[] data = readAll(zis, MAX_ENTRY_BYTES);
                if (data.length <= MAX_ENTRY_BYTES) files.put(name, data);
                zis.closeEntry();
            }
        }
        boolean ownBackup = isVaultFlowBackup(files);
        String source = ownBackup ? "MARKDOWN" : detectSource(files, sourceHint);
        List<ParsedNote> notes = new ArrayList<>();
        int skipped = 0;
        Map<String, byte[]> attachments = new LinkedHashMap<>();

        for (var item : files.entrySet()) {
            String name = item.getKey();
            byte[] data = item.getValue();
            if (ownBackup && (name.equals("README.md") || name.equals("manifest.json"))) continue;
            if (name.toLowerCase(Locale.ROOT).endsWith(".md")) {
                ParsedNote note = parseMarkdown(name, new String(data, StandardCharsets.UTF_8), source, ownBackup);
                if (note != null) notes.add(note);
                else skipped++;
            } else if ("FLOMO".equals(source) && (name.toLowerCase(Locale.ROOT).endsWith(".html")
                    || name.toLowerCase(Locale.ROOT).endsWith(".htm") || name.toLowerCase(Locale.ROOT).endsWith(".csv"))) {
                notes.addAll(parseFlomo(name, new String(data, StandardCharsets.UTF_8)));
            } else {
                attachments.put(name, data);
            }
        }
        return new Parsed(zip, source, notes, attachments, skipped, ownBackup);
    }

    private static boolean isVaultFlowBackup(Map<String, byte[]> files) {
        byte[] manifest = files.get("manifest.json");
        if (manifest == null) return false;
        try {
            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(manifest);
            return "VaultFlow".equals(node.path("product").asText())
                    && "markdown-folder-zip".equals(node.path("format").asText());
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String ownTitle(String content, String fallback) {
        if (!content.startsWith("---\n")) return fallback;
        int end = content.indexOf("\n---\n", 4);
        if (end < 0) return fallback;
        for (String line : content.substring(4, end).lines().toList()) {
            if (!line.startsWith("title: ")) continue;
            try {
                return new com.fasterxml.jackson.databind.ObjectMapper().readValue(line.substring(7), String.class);
            } catch (IOException e) {
                return fallback;
            }
        }
        return fallback;
    }

    private static String stripFrontmatter(String content) {
        if (!content.startsWith("---\n")) return content;
        int end = content.indexOf("\n---\n", 4);
        return end < 0 ? content : content.substring(end + 5).replaceFirst("^\n", "");
    }

    private static String rewriteMarkdownAttachments(String markdown, String path, Map<String, String> urls, boolean ownBackup) {
        if (markdown == null || urls.isEmpty()) return markdown;
        int slash = path.lastIndexOf('/');
        String dir = slash < 0 ? "" : path.substring(0, slash + 1);
        return java.util.regex.Pattern.compile("(\\!?\\[[^\\]\\n]*\\]\\()(<[^>\\n]+>|[^)\\n]+)(\\))").matcher(markdown)
                .replaceAll(m -> {
                    String raw = m.group(2);
                    if (raw.startsWith("<") && raw.endsWith(">")) raw = raw.substring(1, raw.length() - 1);
                    String key;
                    String decoded;
                    try {
                        decoded = java.net.URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
                        if (decoded.contains(":") || decoded.startsWith("/")) return java.util.regex.Matcher.quoteReplacement(m.group());
                        key = java.nio.file.Path.of(dir + decoded).normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                    } catch (IllegalArgumentException e) {
                        return java.util.regex.Matcher.quoteReplacement(m.group());
                    }
                    String url = urls.get(key);
                    if (url == null && ownBackup) url = legacyBackupAttachment(decoded, urls);
                    return java.util.regex.Matcher.quoteReplacement(url == null ? m.group() : m.group(1) + url + m.group(3));
                });
    }

    private static String legacyBackupAttachment(String decoded, Map<String, String> urls) {
        String prefix = "../attachments/";
        if (!decoded.startsWith(prefix)) return null;
        String filename = decoded.substring(prefix.length());
        if (filename.isEmpty() || filename.contains("/") || filename.contains("\\") || filename.equals(".") || filename.equals("..")) return null;
        // v1.3.2 不按笔记目录层级生成附件路径，回退到归档根目录的精确文件名。
        return urls.get(("attachments/" + filename).toLowerCase(Locale.ROOT));
    }

    private static String detectSource(Map<String, byte[]> files, String hint) {
        String h = hint == null ? "" : hint.trim().toUpperCase(Locale.ROOT);
        if (List.of("OBSIDIAN", "FLOMO", "MARKDOWN").contains(h)) return h;
        boolean obsidian = files.keySet().stream().anyMatch(k -> k.contains(".obsidian/") || k.toLowerCase(Locale.ROOT).contains("obsidian"));
        boolean flomo = files.keySet().stream().anyMatch(k -> k.toLowerCase(Locale.ROOT).contains("flomo")
                || k.toLowerCase(Locale.ROOT).endsWith(".csv") || k.toLowerCase(Locale.ROOT).endsWith(".html"));
        if (obsidian) return "OBSIDIAN";
        if (flomo) {
            String sample = files.values().stream().findFirst()
                    .map(b -> new String(b, 0, Math.min(b.length, 4000), StandardCharsets.UTF_8)).orElse("");
            if (sample.contains("flomo") || sample.contains("memo") || sample.contains("created_at")
                    || sample.contains("内容") || sample.contains("#")) return "FLOMO";
        }
        for (byte[] b : files.values()) {
            if (new String(b, 0, Math.min(b.length, 20000), StandardCharsets.UTF_8).contains("[[")) {
                return "OBSIDIAN";
            }
        }
        return "MARKDOWN";
    }

    private static ParsedNote parseMarkdown(String path, String content, String source, boolean ownBackup) {
        String normalized = ownBackup ? path : path.replaceFirst("^[^/]+/", "");
        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".md")) return null;
        String title = fileName.substring(0, fileName.length() - 3).trim();
        if (ownBackup) title = ownTitle(content, title);
        String folder = normalized.contains("/") ? normalized.substring(0, normalized.lastIndexOf('/')) : "inbox";
        if (ownBackup && "未命名笔记".equals(folder) && legacyRootNote(content)) folder = "inbox";
        if ("OBSIDIAN".equals(source) && "".equals(folder)) folder = "inbox";
        String tags = extractFrontmatterTags(content);
        if (tags == null) tags = extractInlineTags(content);
        if (title.isEmpty()) return null;
        return new ParsedNote(title, ownBackup ? stripFrontmatter(content) : content, folder, tags, path);
    }

    private static boolean legacyRootNote(String content) {
        if (!content.startsWith("---\n")) return false;
        int end = content.indexOf("\n---\n", 4);
        if (end < 0) return false;
        var lines = content.substring(4, end).lines().toList();
        // 旧桌面导出将空目录名转换为“未命名笔记”，真实同名目录在元数据中保留 folder。
        return lines.stream().anyMatch(line -> line.startsWith("title: "))
                && lines.stream().anyMatch(line -> line.startsWith("tags: ["))
                && lines.stream().noneMatch(line -> line.startsWith("folder: "));
    }

    private static String extractFrontmatterTags(String content) {
        if (!content.startsWith("---")) return null;
        int end = content.indexOf("\n---", 3);
        if (end < 0) return null;
        String front = content.substring(3, end);
        for (String line : front.split("\\r?\\n")) {
            if (line.trim().toLowerCase(Locale.ROOT).startsWith("tags:")) {
                String raw = line.trim().substring(5).replace("[", "").replace("]", "").replace("\"", "");
                return raw.isBlank() ? null : raw.replace("，", ",").trim();
            }
        }
        return null;
    }

    private static String extractInlineTags(String content) {
        java.util.Set<String> tags = new java.util.LinkedHashSet<>();
        var matcher = java.util.regex.Pattern.compile("(?:^|\\s)#([\\p{L}\\p{N}_/-]{1,32})").matcher(content);
        while (matcher.find() && tags.size() < 20) tags.add(matcher.group(1));
        return tags.isEmpty() ? null : String.join(",", tags);
    }

    private static List<ParsedNote> parseFlomo(String name, String content) {
        List<ParsedNote> result = new ArrayList<>();
        if (name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            String[] lines = content.split("\\r?\\n");
            int contentIdx = -1, timeIdx = -1, tagIdx = -1;
            for (int i = 0; i < Math.min(lines.length, 3); i++) {
                List<String> header = splitCsv(lines[i]);
                for (int c = 0; c < header.size(); c++) {
                    String h = header.get(c).trim().toLowerCase(Locale.ROOT);
                    if (h.contains("content") || h.contains("内容")) contentIdx = c;
                    else if (h.contains("created") || h.contains("时间")) timeIdx = c;
                    else if (h.contains("tag") || h.contains("标签")) tagIdx = c;
                }
                if (contentIdx >= 0) {
                    for (int r = i + 1; r < lines.length; r++) {
                        List<String> cols = splitCsv(lines[r]);
                        if (cols.isEmpty()) continue;
                        String body = get(cols, contentIdx);
                        if (body.isBlank()) continue;
                        String tags = tagIdx >= 0 ? get(cols, tagIdx).replace("#", "").replace("，", ",") : extractInlineTags(body);
                        String time = timeIdx >= 0 ? get(cols, timeIdx) : "";
                        result.add(toFlomoNote(body, tags, time));
                    }
                    break;
                }
            }
            return result;
        }
        // HTML 导出包：按 memo 块分割，保留正文与标签
        String[] blocks = content.split("(?i)<div[^>]*class=[\"'][^\"']*memo[^\"']*[\"'][^>]*>");
        for (int i = 1; i < blocks.length; i++) {
            String block = blocks[i].replaceAll("(?is)<script[\\s\\S]*?</script>", " ")
                    .replaceAll("(?is)<style[\\s\\S]*?</style>", " ")
                    .replaceAll("(?is)<br\\s*/?>", "\n")
                    .replaceAll("(?is)</(div|p|li)>", "\n")
                    .replaceAll("(?is)<[^>]+>", "")
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
            String body = block.trim();
            if (body.length() > 20_000) body = body.substring(0, 20_000);
            if (body.isBlank()) continue;
            result.add(toFlomoNote(body, extractInlineTags(body), ""));
        }
        return result;
    }

    private static ParsedNote toFlomoNote(String body, String tags, String time) {
        String firstLine = body.lines().map(String::trim).filter(l -> !l.isEmpty()).findFirst().orElse("flomo 速记");
        String title = firstLine.replaceAll("#[\\p{L}\\p{N}_/-]+", "").trim();
        if (title.length() > 40) title = title.substring(0, 40);
        if (title.isEmpty()) title = "flomo 速记";
        String md = (time == null || time.isBlank() ? "" : "> 记录于 " + time + "\n\n") + body.trim();
        return new ParsedNote(title, md, "flomo", tags, "");
    }

    /** Obsidian 附件语法 ![[file.png]] → Markdown 图片链接；[[双链]] 原文保留。 */
    private static String rewriteObsidianAttachments(String markdown, Map<String, String> urls) {
        if (markdown == null || urls.isEmpty()) return markdown == null ? "" : markdown;
        return java.util.regex.Pattern.compile("!\\[\\[([^\\]|]+)(?:\\|[^\\]]*)?\\]\\]").matcher(markdown)
                .replaceAll(m -> {
                    String key = m.group(1).trim().toLowerCase(Locale.ROOT);
                    String url = urls.get(key);
                    if (url == null) url = urls.get(key.substring(key.lastIndexOf('/') + 1));
                    return url == null ? m.group(0) : "![" + m.group(1).trim() + "](" + url + ")";
                });
    }

    private static List<String> splitCsv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') { sb.append('"'); i++; }
                else quoted = !quoted;
            } else if ((c == ',' || c == '\t') && !quoted) {
                out.add(sb.toString()); sb.setLength(0);
            } else sb.append(c);
        }
        out.add(sb.toString());
        return out;
    }

    private static String get(List<String> cols, int index) {
        return index >= 0 && index < cols.size() ? cols.get(index).trim() : "";
    }

    private static byte[] readAll(ZipInputStream zis, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zis.read(buf)) != -1) {
            if (out.size() + n > max) {
                byte[] overflow = new byte[max + 1];
                System.arraycopy(out.toByteArray(), 0, overflow, 0, Math.min(out.size(), max));
                return overflow;
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static String guessMime(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".m4a")) return "audio/mpeg";
        if (lower.endsWith(".mp4") || lower.endsWith(".mov")) return "video/mp4";
        return "application/octet-stream";
    }
}
