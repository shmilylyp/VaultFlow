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
        /** 令牌有效期（天），留空或 0 表示永不过期 */
        private Integer expiresInDays;
        /** 仅限某个笔记本 folderId，留空不限目录 */
        private String folderScope;
    }

    @Data
    public static class View {
        private String id;
        private String name;
        private String client;
        private String prefix;
        private List<String> scopes;
        private LocalDateTime expiresAt;
        private String folderScope;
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
