package com.workbench.notes.sync;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 同步网关配置。所有凭据只从环境变量注入，仓库内不保存任何真实密钥。
 * SYNC_PROVIDER=S3 或 GITHUB；未配置凭据时同步接口返回明确错误。
 */
@Data
@Component
@ConfigurationProperties(prefix = "sync")
public class SyncProperties {

    private String provider = "NONE";
    private String pathPrefix = "notes";
    private S3 s3 = new S3();
    private Github github = new Github();

    public boolean isConfigured() {
        if ("S3".equalsIgnoreCase(provider)) {
            return present(s3.getBucket()) && present(s3.getAccessKey()) && present(s3.getSecretKey());
        }
        if ("GITHUB".equalsIgnoreCase(provider)) {
            return present(github.getRepo()) && present(github.getToken());
        }
        return false;
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    @Data
    public static class S3 {
        private String endpoint;
        private String region = "us-east-1";
        private String bucket;
        private String accessKey;
        private String secretKey;
    }

    @Data
    public static class Github {
        private String token;
        private String repo;
        private String branch = "main";
    }
}
