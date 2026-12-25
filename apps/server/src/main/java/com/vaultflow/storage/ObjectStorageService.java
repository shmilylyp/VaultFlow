package com.vaultflow.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 分片上传合并后的附件对象存储：LOCAL（默认，自部署零配置）或 S3 兼容（Cloudflare R2 / 阿里云 OSS / AWS S3）。
 * 凭据仅由环境变量注入；对象键统一为 attachments/{userId}/{uploadId}-{safeName}。
 */
@Service
public class ObjectStorageService {

    private final boolean remote;
    private final String bucket;
    private final Path localRoot;
    private final S3Client s3;

    public ObjectStorageService(
            @Value("${app.storage.provider:LOCAL}") String provider,
            @Value("${app.upload.dir:${java.io.tmpdir}/vaultflow-uploads}") String uploadDir,
            @Value("${app.storage.s3.endpoint:}") String endpoint,
            @Value("${app.storage.s3.region:us-east-1}") String region,
            @Value("${app.storage.s3.bucket:}") String bucket,
            @Value("${app.storage.s3.access-key:}") String accessKey,
            @Value("${app.storage.s3.secret-key:}") String secretKey,
            @Value("${app.storage.s3.force-path-style:true}") boolean forcePathStyle) {
        String mode = provider == null ? "LOCAL" : provider.trim().toUpperCase(Locale.ROOT);
        boolean configured = "S3".equals(mode) && !bucket.isBlank() && !accessKey.isBlank() && !secretKey.isBlank();
        this.remote = configured;
        this.bucket = bucket;
        this.localRoot = Paths.get(uploadDir).resolve("objects");
        if (configured) {
            var builder = S3Client.builder()
                    .region(Region.of(region.isBlank() ? "us-east-1" : region))
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey)))
                    .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(forcePathStyle).build());
            if (!endpoint.isBlank()) builder.endpointOverride(URI.create(endpoint));
            this.s3 = builder.build();
        } else {
            this.s3 = null;
            try { Files.createDirectories(localRoot); } catch (IOException e) {
                throw new IllegalStateException("附件对象目录创建失败", e);
            }
        }
    }

    public boolean isRemote() {
        return remote;
    }

    public String provider() {
        return remote ? "S3" : "LOCAL";
    }

    public String put(String key, byte[] data, String contentType) {
        String safeKey = safeKey(key);
        if (remote) {
            s3.putObject(PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(safeKey)
                    .contentType(contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType)
                    .build(), RequestBody.fromBytes(data));
            return "s3://" + bucket + "/" + safeKey;
        }
        try {
            Path target = localRoot.resolve(safeKey);
            Files.createDirectories(target.getParent());
            Files.write(target, data);
            return "local://" + safeKey;
        } catch (IOException e) {
            throw new IllegalStateException("附件写入失败", e);
        }
    }

    public byte[] get(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) throw new IllegalArgumentException("附件标识为空");
        if (objectKey.startsWith("s3://")) {
            String key = objectKey.substring(("s3://" + bucket + "/").length());
            return s3.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build()).asByteArray();
        }
        String key = objectKey.startsWith("local://") ? objectKey.substring("local://".length()) : objectKey;
        Path target = localRoot.resolve(safeKey(key));
        if (!Files.exists(target)) throw new IllegalArgumentException("附件不存在");
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new IllegalStateException("附件读取失败", e);
        }
    }

    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) return;
        if (objectKey.startsWith("s3://")) {
            String key = objectKey.substring(("s3://" + bucket + "/").length());
            s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
            return;
        }
        String key = objectKey.startsWith("local://") ? objectKey.substring("local://".length()) : objectKey;
        try { Files.deleteIfExists(localRoot.resolve(safeKey(key))); } catch (IOException ignored) { /* 忽略删除失败 */ }
    }

    /** 列出全部附件对象键（供全量导出；S3 模式按前缀分页拉取）。 */
    public List<String> listKeys() {
        if (remote) {
            List<String> keys = new ArrayList<>();
            String token = null;
            do {
                var req = ListObjectsV2Request.builder().bucket(bucket).prefix("attachments/")
                        .continuationToken(token).build();
                var res = s3.listObjectsV2(req);
                for (var obj : res.contents()) keys.add(obj.key());
                token = res.isTruncated() ? res.nextContinuationToken() : null;
            } while (token != null);
            return keys;
        }
        if (!Files.exists(localRoot.resolve("attachments"))) return List.of();
        try (var stream = Files.walk(localRoot.resolve("attachments"))) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> localRoot.relativize(p).toString().replace('\\', '/'))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** 按前缀删除对象（账号注销时彻底清理该用户全部附件）。 */
    public void deletePrefix(String prefix) {
        String safePrefix = safeKey(prefix);
        if (remote) {
            String token = null;
            do {
                var req = ListObjectsV2Request.builder().bucket(bucket).prefix(safePrefix)
                        .continuationToken(token).build();
                var res = s3.listObjectsV2(req);
                for (var obj : res.contents()) {
                    s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(obj.key()).build());
                }
                token = res.isTruncated() ? res.nextContinuationToken() : null;
            } while (token != null);
            return;
        }
        Path dir = localRoot.resolve(safePrefix);
        if (!Files.exists(dir)) return;
        try (var stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) { /* 忽略删除失败 */ }
    }

    private static String safeKey(String key) {
        String clean = key.replace('\\', '/').replaceAll("^/+", "");
        if (clean.contains("..")) throw new IllegalArgumentException("对象键不合法");
        return clean;
    }
}
