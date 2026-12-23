package com.vaultflow.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 同步网关配置。环境变量注入的默认值由 Spring 绑定到本单例；
 * 用户在界面保存的远程同步配置经 SyncConfigService 解析为每请求副本，
 * 通过 ThreadLocal 覆盖，使既有 5 个适配器无需感知用户态即可读取当前生效配置。
 * SYNC_PROVIDER=NONE | S3 | GITHUB | GITEE | GITLAB | WEBDAV
 */
@Data
@Component
@ConfigurationProperties(prefix = "sync")
public class SyncProperties {

    private static final ThreadLocal<SyncProperties> OVERRIDE = new ThreadLocal<>();

    /** 在请求线程内启用用户级配置副本；必须在 finally 中调用 clearOverride()。 */
    public static void setOverride(SyncProperties override) {
        if (override == null) OVERRIDE.remove();
        else OVERRIDE.set(override);
    }

    public static void clearOverride() {
        OVERRIDE.remove();
    }

    private SyncProperties effective() {
        SyncProperties current = OVERRIDE.get();
        return current == null ? this : current;
    }

    /** 基于环境变量默认值生成独立副本，避免切换/保存污染全局单例。 */
    public SyncProperties freshCopy(ObjectMapper objectMapper) {
        SyncProperties copy = new SyncProperties();
        copy.setProvider(provider);
        copy.setPathPrefix(pathPrefix);
        copy.setS3(objectMapper.convertValue(s3, S3.class));
        copy.setGithub(objectMapper.convertValue(github, Github.class));
        copy.setGitee(objectMapper.convertValue(gitee, Gitee.class));
        copy.setGitlab(objectMapper.convertValue(gitlab, Gitlab.class));
        copy.setWebdav(objectMapper.convertValue(webdav, Webdav.class));
        return copy;
    }

    private String provider = "NONE";
    private String pathPrefix = "notes";
    private S3 s3 = new S3();
    private Github github = new Github();
    private Gitee gitee = new Gitee();
    private Gitlab gitlab = new Gitlab();
    private Webdav webdav = new Webdav();

    public String getProvider() {
        return effective().provider;
    }

    public void setProvider(String provider) {
        effective().provider = provider;
    }

    public String getPathPrefix() {
        return effective().pathPrefix;
    }

    public S3 getS3() {
        return effective().s3;
    }

    public Github getGithub() {
        return effective().github;
    }

    public Gitee getGitee() {
        return effective().gitee;
    }

    public Gitlab getGitlab() {
        return effective().gitlab;
    }

    public Webdav getWebdav() {
        return effective().webdav;
    }

    public boolean isConfigured() {
        return isConfigured(getProvider());
    }

    /** 判断指定 provider 的凭据是否齐备（多 provider 配置界面用）。 */
    public boolean isConfigured(String type) {
        if (type == null) return false;
        if ("S3".equalsIgnoreCase(type)) {
            return present(getS3().getBucket()) && present(getS3().getAccessKey()) && present(getS3().getSecretKey());
        }
        if ("GITHUB".equalsIgnoreCase(type)) {
            return present(getGithub().getRepo()) && present(getGithub().getToken());
        }
        if ("GITEE".equalsIgnoreCase(type)) {
            return present(getGitee().getRepo()) && present(getGitee().getToken());
        }
        if ("GITLAB".equalsIgnoreCase(type)) {
            return present(getGitlab().getProject()) && present(getGitlab().getToken());
        }
        if ("WEBDAV".equalsIgnoreCase(type)) {
            return present(getWebdav().getUrl()) && present(getWebdav().getUsername()) && present(getWebdav().getPassword());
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
