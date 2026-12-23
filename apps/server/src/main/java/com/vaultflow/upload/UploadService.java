package com.vaultflow.upload;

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
import java.util.BitSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 大文件分片上传（第 15 周）：init → chunk → complete，合并后返回文件路径供 OCR/ASR 读取。 */
@Service
public class UploadService {

    private final Map<String, UploadSession> sessions = new ConcurrentHashMap<>();
    private final Path root;

    public UploadService(@Value("${app.upload.dir:${java.io.tmpdir}/vaultflow-uploads}") String dir) {
        this.root = Paths.get(dir);
        try { Files.createDirectories(root); } catch (IOException e) {
            throw new IllegalStateException("上传目录创建失败", e);
        }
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

    /** 合并所有分片；缺失分片时抛异常。返回合并后的绝对路径。 */
    public String complete(String userId, String uploadId) throws IOException {
        UploadSession session = require(userId, uploadId);
        synchronized (session.getReceived()) {
            for (int i = 0; i < session.getTotalChunks(); i++) {
                if (!session.getReceived().get(i)) throw new IllegalArgumentException("分片 " + i + " 尚未上传");
            }
        }
        Path target = root.resolve(uploadId + "-" + safeName(session.getFilename()));
        try (var out = Files.newOutputStream(target)) {
            for (int i = 0; i < session.getTotalChunks(); i++) {
                Files.copy(root.resolve(uploadId + ".part" + i), out);
            }
        }
        for (int i = 0; i < session.getTotalChunks(); i++) {
            Files.deleteIfExists(root.resolve(uploadId + ".part" + i));
        }
        session.setFinalPath(target.toAbsolutePath().toString());
        return session.getFinalPath();
    }

    /** 读取合并后的文件字节（供 AI OCR/ASR 复用）。 */
    public byte[] readMerged(String userId, String uploadId) throws IOException {
        UploadSession session = require(userId, uploadId);
        if (session.getFinalPath() == null) throw new IllegalArgumentException("上传尚未完成合并");
        return Files.readAllBytes(Paths.get(session.getFinalPath()));
    }

    public UploadSession get(String userId, String uploadId) {
        return require(userId, uploadId);
    }

    private UploadSession require(String userId, String uploadId) {
        UploadSession session = sessions.get(uploadId);
        if (session == null || !userId.equals(session.getUserId())) throw new IllegalArgumentException("上传会话不存在");
        return session;
    }

    private static String safeName(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
