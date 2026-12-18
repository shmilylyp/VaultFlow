package com.vaultflow.sync;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 同步网关配置。所有凭据只从环境变量注入，仓库内不保存任何真实密钥。
 * SYNC_PROVIDER=NONE | S3 | GITHUB | GITEE | GITLAB | WEBDAV；未配置凭据时同步接口返回明确错误。
 */
@Data
@Component
@ConfigurationProperties(prefix = "sync")
public class SyncProperties {

    private String provider = "NONE";
    private String pathPrefix = "notes";
    private S3 s3 = new S3();
    private Github github = new Github();
    private Gitee gitee = new Gitee();
    private Gitlab gitlab = new Gitlab();
    private Webdav webdav = new Webdav();

    public boolean isConfigured() {
        return isConfigured(provider);
    }

    /** 判断指定 provider 的凭据是否齐备（第 8 周：多 provider 配置界面用）。 */
    public boolean isConfigured(String type) {
        if (type == null) return false;
        if ("S3".equalsIgnoreCase(type)) {
            return present(s3.getBucket()) && present(s3.getAccessKey()) && present(s3.getSecretKey());
        }
        if ("GITHUB".equalsIgnoreCase(type)) {
            return present(github.getRepo()) && present(github.getToken());
        }
        if ("GITEE".equalsIgnoreCase(type)) {
            return present(gitee.getRepo()) && present(gitee.getToken());
        }
        if ("GITLAB".equalsIgnoreCase(type)) {
            return present(gitlab.getProject()) && present(gitlab.getToken());
        }
        if ("WEBDAV".equalsIgnoreCase(type)) {
            return present(webdav.getUrl()) && present(webdav.getUsername()) && present(webdav.getPassword());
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

    @Data
    public static class Gitee {
        private String token;
        private String repo;
        private String branch = "master";
        private String apiRoot = "https://gitee.com/api/v5";
    }

    @Data
    public static class Gitlab {
        private String token;
        /** 项目全路径（如 group/project）或数字 id。 */
        private String project;
        private String branch = "main";
        private String apiRoot = "https://gitlab.com/api/v4";
    }

    @Data
    public static class Webdav {
        private String url;
        private String username;
        private String password;
    }
}
