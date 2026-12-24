package com.vaultflow.token;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

/** 个人访问令牌管理 DTO（外部 AI 工具接入）。 */
public class AccessTokenDto {

    @Data
    public static class CreateReq {
        private String name;
        private String client;
        private List<String> scopes;
    }

    @Data
    public static class View {
        private String id;
        private String name;
        private String client;
        private String prefix;
        private List<String> scopes;
        private LocalDateTime lastUsedAt;
        private LocalDateTime createdAt;
        private LocalDateTime revokedAt;
    }

    @Data
    @EqualsAndHashCode(callSuper = false)
    public static class CreateResp extends View {
        /** 明文令牌，仅创建时返回一次，服务端不保存。 */
        private String token;
    }
}
