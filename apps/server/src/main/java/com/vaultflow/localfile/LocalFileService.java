package com.vaultflow.localfile;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 本地文件保存与「打开所在目录」。
 * 由服务端落盘到用户本机目录，桌面端（Tauri 或浏览器）均可通过 API 一键定位。
 */
@Service
public class LocalFileService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String ILLEGAL = "[\\\\/:*?\"<>|\\x00-\\x1f]";
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");

    @Value("${app.local-file.dir:}")
    private String configuredDir;

    private final Map<String, String> lastFiles = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> allowedDirs = new ConcurrentHashMap<>();

    public ConfigResp config(String userId) {
        ConfigResp resp = new ConfigResp();
        resp.setDefaultDirectory(defaultDirectory().toString());
        resp.setLastFilePath(lastFiles.get(userId));
        return resp;
    }

    public SaveResp save(String userId, SaveReq req) {
        if (req == null || req.getTitle() == null || req.getContent() == null) {
            throw new IllegalArgumentException("保存参数不完整");
        }
        Path dir = resolveDirectory(req.getDirectory());
        String fileName = uniqueFileName(dir, safeSegment(req.getTitle()) + ".md");
        Path target = writeFile(dir, fileName, req.getContent());
        allow(userId, dir);
        lastFiles.put(userId, target.toString());

        SaveResp resp = new SaveResp();
        resp.setFilePath(target.toString());
        resp.setDirectory(dir.toString());
        resp.setFileName(fileName);
        resp.setSavedAt(LocalDateTime.now().format(TIME));
        return resp;
    }

    public ExportResp exportNotes(String userId, ExportReq req) {
        if (req == null) throw new IllegalArgumentException("导出参数不完整");
        boolean hasFiles = req.getFiles() != null && !req.getFiles().isEmpty();
        boolean hasNotes = req.getNotes() != null && !req.getNotes().isEmpty();
        if (!hasFiles && !hasNotes) throw new IllegalArgumentException("没有可导出的笔记");
        Path root = resolveDirectory(req.getDirectory());
        allow(userId, root);
        if (hasFiles) return exportRenderedFiles(userId, req, root);
        List<String> written = new ArrayList<>();
        for (NoteItem item : req.getNotes()) {
            if (item == null) continue;
            Path dir = root;
            String folder = item.getFolderPath();
            if (folder != null && !folder.isBlank()) {
                for (String segment : folder.split("/")) {
                    String safe = safeSegment(segment);
                    if (!safe.isEmpty()) dir = dir.resolve(safe);
                }
                dir = dir.normalize();
                if (!dir.startsWith(root)) dir = root;
                createDirectory(dir);
                allow(userId, dir);
            }
            String fileName = uniqueFileName(dir, safeSegment(item.getTitle()) + ".md");
            Path target = writeFile(dir, fileName, item.getContentMd());
            written.add(target.toString());
            lastFiles.put(userId, target.toString());
        }
        ExportResp resp = new ExportResp();
        resp.setDirectory(root.toString());
        resp.setCount(written.size());
        resp.setFiles(written);
        return resp;
    }

    /** 落盘前端已按目标格式渲染好的文件列表，支持按目录散落或打成 ZIP。 */
    private ExportResp exportRenderedFiles(String userId, ExportReq req, Path root) {
        ExportResp resp = new ExportResp();
        resp.setDirectory(root.toString());
        List<String> written = new ArrayList<>();
        int count = 0;

        if ("ZIP".equalsIgnoreCase(req.getBundle())) {
            String base = req.getZipName() == null || req.getZipName().isBlank()
                    ? "VaultFlow-export.zip" : safeSegment(req.getZipName());
            if (!base.toLowerCase(Locale.ROOT).endsWith(".zip")) base += ".zip";
            String zipFileName = uniqueFileName(root, base);
            Path zip = root.resolve(zipFileName);
            try (ZipOutputStream zos = new ZipOutputStream(
                    Files.newOutputStream(zip, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                    StandardCharsets.UTF_8)) {
                for (FileItem item : req.getFiles()) {
                    if (item == null) continue;
                    String entry = normalizeRelative(item.getPath());
                    if (entry == null) continue;
                    zos.putNextEntry(new ZipEntry(entry));
                    zos.write((item.getContent() == null ? "" : item.getContent()).getBytes(StandardCharsets.UTF_8));
                    zos.closeEntry();
                    count += 1;
                }
            } catch (IOException e) {
                throw new IllegalArgumentException("写入 ZIP 失败：" + e.getMessage());
            }
            written.add(zip.toString());
            lastFiles.put(userId, zip.toString());
            resp.setZip(zip.getFileName().toString());
        } else {
            for (FileItem item : req.getFiles()) {
                if (item == null) continue;
                String entry = normalizeRelative(item.getPath());
                if (entry == null) continue;
                Path target = root;
                String[] parts = entry.split("/");
                for (int i = 0; i < parts.length - 1; i += 1) {
                    target = target.resolve(parts[i]);
                }
                target = target.normalize();
                if (!target.startsWith(root)) target = root;
                createDirectory(target);
                allow(userId, target);
                String fileName = uniqueFileName(target, parts[parts.length - 1]);
                Path saved = writeFile(target, fileName, item.getContent());
                written.add(saved.toString());
                lastFiles.put(userId, saved.toString());
                count += 1;
            }
        }
        resp.setCount(count);
        resp.setFiles(written);
        return resp;
    }

    private String normalizeRelative(String raw) {
        if (raw == null || raw.isBlank()) return null;
        List<String> segments = new ArrayList<>();
        for (String part : raw.replace('\\', '/').split("/")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty() || ".".equals(trimmed) || "..".equals(trimmed)) continue;
            segments.add(safeSegment(trimmed));
        }
        return segments.isEmpty() ? null : String.join("/", segments);
    }

    public RevealResp reveal(String userId, RevealReq req) {
        if (req == null || req.getFilePath() == null || req.getFilePath().isBlank()) {
            throw new IllegalArgumentException("请提供已保存的文件路径");
        }
        Path path = Paths.get(req.getFilePath()).toAbsolutePath().normalize();
        Path parent = path.getParent();
        if (parent == null) throw new IllegalArgumentException("文件路径不合法");
        if (!Files.exists(parent)) throw new IllegalArgumentException("所在目录不存在：" + parent);
        String allowed = allowedKey(parent);
        boolean permitted = allowedDirs.getOrDefault(userId, Set.of()).contains(allowed)
                || allowedDirs.getOrDefault("*", Set.of()).contains(allowed)
                || parent.startsWith(defaultDirectory());
        if (!permitted) {
            throw new IllegalArgumentException("请先保存到该目录，再打开所在目录");
        }
        openInExplorer(path, parent);

        RevealResp resp = new RevealResp();
        resp.setOk(true);
        resp.setFilePath(path.toString());
        resp.setDirectory(parent.toString());
        return resp;
    }

    private void openInExplorer(Path path, Path parent) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            ProcessBuilder builder;
            if (os.contains("win")) {
                builder = new ProcessBuilder("explorer.exe", "/select," + path);
            } else if (os.contains("mac")) {
                builder = new ProcessBuilder("open", "-R", path.toString());
            } else {
                builder = new ProcessBuilder("xdg-open", parent.toString());
            }
            builder.redirectErrorStream(true);
            Process process = builder.start();
            process.getInputStream().close();
        } catch (IOException e) {
            throw new IllegalArgumentException("无法打开所在目录：" + e.getMessage());
        }
    }

    private Path resolveDirectory(String directory) {
        Path dir = (directory == null || directory.isBlank())
                ? defaultDirectory()
                : Paths.get(directory.trim()).toAbsolutePath().normalize();
        createDirectory(dir);
        return dir;
    }

    private Path defaultDirectory() {
        if (configuredDir != null && !configuredDir.isBlank()) {
            return Paths.get(configuredDir.trim()).toAbsolutePath().normalize();
        }
        return Paths.get(System.getProperty("user.home"), "Documents", "VaultFlow").toAbsolutePath().normalize();
    }

    private void createDirectory(Path dir) {
        if (Files.exists(dir) && !Files.isDirectory(dir)) {
            throw new IllegalArgumentException("目标路径不是目录：" + dir);
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalArgumentException("无法创建目录：" + dir + "（" + e.getMessage() + "）");
        }
    }

    private Path writeFile(Path dir, String fileName, String content) {
        Path target = dir.resolve(fileName);
        try {
            Files.writeString(target, content == null ? "" : content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return target;
        } catch (FileAlreadyExistsException e) {
            throw new IllegalArgumentException("文件已存在：" + fileName);
        } catch (IOException e) {
            throw new IllegalArgumentException("写入文件失败：" + e.getMessage());
        }
    }

    private String uniqueFileName(Path dir, String baseName) {
        if (!Files.exists(dir.resolve(baseName))) return baseName;
        int dot = baseName.lastIndexOf('.');
        String name = dot > 0 ? baseName.substring(0, dot) : baseName;
        String ext = dot > 0 ? baseName.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            String candidate = name + "-" + i + ext;
            if (!Files.exists(dir.resolve(candidate))) return candidate;
        }
        return name + "-" + System.currentTimeMillis() + ext;
    }

    private String safeSegment(String raw) {
        String clean = raw == null ? "" : raw.replaceAll(ILLEGAL, "_").trim();
        while (clean.endsWith(".") || clean.endsWith(" ")) clean = clean.substring(0, clean.length() - 1);
        if (clean.length() > 100) clean = clean.substring(0, 100);
        if (clean.isEmpty()) return "未命名笔记";
        if (WINDOWS_RESERVED.contains(clean.toUpperCase(Locale.ROOT))) return "_" + clean;
        return clean;
    }

    private void allow(String userId, Path dir) {
        String key = allowedKey(dir);
        allowedDirs.computeIfAbsent(userId == null ? "*" : userId, k -> new HashSet<>()).add(key);
    }

    private String allowedKey(Path dir) {
        return dir.toString().toLowerCase(Locale.ROOT);
    }

    @Data
    public static class SaveReq {
        private String title;
        private String content;
        private String folderPath;
        private String directory;
    }

    @Data
    public static class SaveResp {
        private String filePath;
        private String directory;
        private String fileName;
        private String savedAt;
    }

    @Data
    public static class NoteItem {
        private String title;
        private String contentMd;
        private String folderPath;
    }

    @Data
    public static class FileItem {
        private String path;
        private String content;
    }

    @Data
    public static class ExportReq {
        private String directory;
        private List<NoteItem> notes;
        /** FILES：按目录散落；ZIP：打成压缩包。 */
        private String bundle;
        private String zipName;
        /** 前端已按目标格式渲染好的文件列表。 */
        private List<FileItem> files;
    }

    @Data
    public static class ExportResp {
        private String directory;
        private int count;
        private List<String> files;
        private String zip;
    }

    @Data
    public static class RevealReq {
        private String filePath;
    }

    @Data
    public static class RevealResp {
        private boolean ok;
        private String filePath;
        private String directory;
    }

    @Data
    public static class ConfigResp {
        private String defaultDirectory;
        private String lastFilePath;
    }
}
