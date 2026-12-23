package com.vaultflow.sync;

import lombok.Data;

/** 远程同步配置接口 DTO：任何响应都不返回明文凭据。 */
public class SyncConfigDto {

    @Data
    public static class SaveReq {
        /** NONE | GITHUB | GITEE | GITLAB | S3 | WEBDAV */
        private String provider;
        private ProviderInput github;
        private ProviderInput gitee;
        private ProviderInput gitlab;
        private ProviderInput s3;
        private ProviderInput webdav;
    }

    /** 输入字段留空表示沿用当前已保存值；token 留空表示保留原令牌。 */
    @Data
    public static class ProviderInput {
        private String repo;
        private String project;
        private String branch;
        private String apiRoot;
        private String token;
        private String endpoint;
        private String region;
        private String bucket;
        private String accessKey;
        private String secretKey;
        private String url;
        private String username;
        private String password;
    }

    @Data
    public static class ConfigView {
        private String provider;
        /** DB=用户已保存配置；ENV=仅使用服务端环境变量默认值 */
        private String source;
        private ProviderView github;
        private ProviderView gitee;
        private ProviderView gitlab;
        private ProviderView s3;
        private ProviderView webdav;
    }

    @Data
    public static class ProviderView {
        private String repo;
        private String project;
        private String branch;
        private String apiRoot;
        private String endpoint;
        private String region;
        private String bucket;
        private String accessKey;
        private String url;
        private String username;
        private boolean hasToken;
        private String tokenHint;
    }
}
