package com.vaultflow.upload;

import com.vaultflow.storage.ObjectStorageService;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 大文件分片上传（第 15 周）：init → chunk → complete，合并后写入 S3 兼容对象存储或本地目录。 */
@Service
public class UploadService {

    private final Map<String, UploadSession> sessions = new ConcurrentHashMap<>();
    private final Path root;
    private final ObjectStorageService storage;

    public UploadService(@Value("${app.upload.dir:${java.io.tmpdir}/vaultflow-uploads}") String dir,
                         ObjectStorageService storage) {
        this.root = Paths.get(dir);
        this.storage = storage;
        try { Files.createDirectories(root); } catch (IOException e) {
            throw new IllegalStateException("上传目录创建失败", e);
        }
    }

    public boolean isRemoteStorage() {
        return storage.isRemote();
    }

    /** 账号注销：清理该用户全部上传会话、临时分片与已存附件。 */
    public void deleteAllForUser(String userId) {
        String prefix = "attachments/" + safeId(userId) + "/";
        java.util.Set<String> uploadIds = new java.util.HashSet<>();
        sessions.entrySet().removeIf(e -> {
            if (!userId.equals(e.getValue().getUserId())) return false;
            uploadIds.add(e.getKey());
            return true;
        });
        try (var stream = Files.list(root)) {
            for (Path path : stream.filter(Files::isRegularFile).toList()) {
                String name = path.getFileName().toString();
                boolean owned = uploadIds.stream().anyMatch(id -> name.startsWith(id + ".part") || name.equals(id + ".merged"));
                if (owned) Files.deleteIfExists(path);
            }
        } catch (IOException ignored) { /* 临时分片可选 */ }
        storage.deletePrefix(prefix);
    }

    @Data
    public static class AttachmentView {
        private String id;
        private String filename;
        private String contentType;
        private long size;
        private String objectKey;
        private String url;
        private LocalDateTime createdAt;
    }

    public UploadSession init(String userId, String filename, String contentType, long size, int totalChunks) {
        if (totalChunks < 1 || totalChunks > 10_000) throw new IllegalArgumentException("分片数量不合法");
        if (size < 0 || size > 500L * 1024 * 1024) throw new IllegalArgumentException("文件大小需在 0~500MB 之间");
        UploadSession session = new UploadSession();
        session.setUploadId(UUID.randomUUID().toString().replace("-", ""));
        session.setUserId(userId);
        session.setFilename(filename == null ? "upload.bin" : filename);
        session.setContentType(contentType);
        session.setSize(size);
        session.setTotalChunks(totalChunks);
        session.setReceived(new BitSet(totalChunks));
        session.setCreatedAt(LocalDateTime.now());
        sessions.put(session.getUploadId(), session);
        return session;
    }

    public void uploadChunk(String userId, String uploadId, int index, MultipartFile file) throws IOException {
        UploadSession session = require(userId, uploadId);
        if (index < 0 || index >= session.getTotalChunks()) throw new IllegalArgumentException("分片序号越界");
        if (file.isEmpty()) throw new IllegalArgumentException("分片内容为空");
        Path chunk = root.resolve(uploadId + ".part" + index);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, chunk, StandardCopyOption.REPLACE_EXISTING);
        }
        synchronized (session.getReceived()) { session.getReceived().set(index); }
    }

    /** 合并所有分片并写入对象存储；缺失分片时抛异常。 */
    public String complete(String userId, String uploadId) throws IOException {
        UploadSession session = require(userId, uploadId);
        synchronized (session.getReceived()) {
            for (int i = 0; i < session.getTotalChunks(); i++) {
                if (!session.getReceived().get(i)) throw new IllegalArgumentException("分片 " + i + " 尚未上传");
            }
        }
        Path merged = root.resolve(uploadId + ".merged");
        try (var out = Files.newOutputStream(merged)) {
            for (int i = 0; i < session.getTotalChunks(); i++) {
                Files.copy(root.resolve(uploadId + ".part" + i), out);
            }
        }
        for (int i = 0; i < session.getTotalChunks(); i++) {
            Files.deleteIfExists(root.resolve(uploadId + ".part" + i));
        }
        String key = "attachments/" + safeId(userId) + "/" + uploadId + "-" + safeName(session.getFilename());
        String objectKey = storage.put(key, Files.readAllBytes(merged), session.getContentType());
        Files.deleteIfExists(merged);
        session.setObjectKey(objectKey);
        session.setFinalPath(objectKey);
        return objectKey;
    }

    /** 导入迁移包中的附件：直接写入对象存储并注册附件会话，返回 /api/upload/{id}/file 链接。 */
    public String importAttachment(String userId, String filename, String contentType, byte[] data) {
        String id = UUID.randomUUID().toString().replace("-", "");
        String safe = safeName(filename == null || filename.isBlank() ? "asset.bin" : filename);
        String key = "attachments/" + safeId(userId) + "/" + id + "-" + safe;
        String objectKey = storage.put(key, data, contentType);
        UploadSession session = new UploadSession();
        session.setUploadId(id);
        session.setUserId(userId);
        session.setFilename(safe);
        session.setContentType(contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType);
        session.setSize(data == null ? 0 : data.length);
        session.setTotalChunks(1);
        session.setReceived(new BitSet(1));
        session.getReceived().set(0);
        session.setObjectKey(objectKey);
        session.setFinalPath(objectKey);
        session.setCreatedAt(LocalDateTime.now());
        sessions.put(id, session);
        return "/api/upload/" + id + "/file";
    }

    /** 读取合并后的文件字节（供 AI OCR/ASR 与全量导出复用）。 */
    public byte[] readMerged(String userId, String uploadId) throws IOException {
        UploadSession session = require(userId, uploadId);
        if (session.getObjectKey() != null) return storage.get(session.getObjectKey());
        if (session.getFinalPath() == null) throw new IllegalArgumentException("上传尚未完成合并");
        return Files.readAllBytes(Paths.get(session.getFinalPath()));
    }

    public UploadSession get(String userId, String uploadId) {
        return require(userId, uploadId);
    }

    /** 列出当前用户的全部附件（含重启后对象存储中的历史文件）。 */
    public java.util.List<AttachmentView> listAttachments(String userId) {
        Map<String, AttachmentView> result = new LinkedHashMap<>();
        String prefix = "attachments/" + safeId(userId) + "/";
        for (String key : storage.listKeys()) {
            if (!key.startsWith(prefix)) continue;
            String name = key.substring(prefix.length());
            String id = name.contains("-") ? name.substring(0, name.indexOf('-')) : name;
            AttachmentView view = new AttachmentView();
            view.setId(id);
            view.setFilename(name.contains("-") ? name.substring(name.indexOf('-') + 1) : name);
            view.setObjectKey(storage.isRemote() ? "s3://" + key : "local://" + key);
            view.setUrl("/api/upload/" + id + "/file");
            result.put(id, view);
        }
        for (UploadSession session : sessions.values()) {
            if (!userId.equals(session.getUserId()) || session.getObjectKey() == null) continue;
            AttachmentView view = result.getOrDefault(session.getUploadId(), new AttachmentView());
            view.setId(session.getUploadId());
            view.setFilename(session.getFilename());
            view.setContentType(session.getContentType());
            view.setSize(session.getSize());
            view.setObjectKey(session.getObjectKey());
            view.setUrl("/api/upload/" + session.getUploadId() + "/file");
            view.setCreatedAt(session.getCreatedAt());
            result.put(session.getUploadId(), view);
        }
        return new ArrayList<>(result.values()).stream()
                .sorted(Comparator.comparing(AttachmentView::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** 按 uploadId 或对象键读取当前用户的附件字节。 */
    public byte[] readAttachment(String userId, String identifier) throws IOException {
        AttachmentView view = listAttachments(userId).stream()
                .filter(a -> a.getId().equals(identifier) || identifier.equals(a.getObjectKey()))
                .findFirst().orElse(null);
        if (view == null) throw new IllegalArgumentException("附件不存在或无权访问");
        return storage.get(view.getObjectKey());
    }

    public String attachmentContentType(String userId, String identifier) {
        return listAttachments(userId).stream()
                .filter(a -> a.getId().equals(identifier) || identifier.equals(a.getObjectKey()))
                .map(AttachmentView::getContentType)
                .findFirst().orElse("application/octet-stream");
    }

    private UploadSession require(String userId, String uploadId) {
        UploadSession session = sessions.get(uploadId);
        if (session == null || !userId.equals(session.getUserId())) throw new IllegalArgumentException("上传会话不存在");
        return session;
    }

    private static String safeName(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String safeId(String userId) {
        return userId.replaceAll("[^a-zA-Z0-9_-]", "_");
    }
}
