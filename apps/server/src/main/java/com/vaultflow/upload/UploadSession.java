package com.vaultflow.upload;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.BitSet;

/** 分片上传会话（内存态，重启后失效；分片文件落临时目录）。 */
@Data
public class UploadSession {
    private String uploadId;
    private String userId;
    private String filename;
    private String contentType;
    private long size;
    private int totalChunks;
    private BitSet received;
    private LocalDateTime createdAt;
    private String finalPath;
    /** 对象存储键：local://... 或 s3://bucket/... */
    private String objectKey;
}
