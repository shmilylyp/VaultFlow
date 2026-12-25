package com.vaultflow.token;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 外部 AI 工具个人访问令牌（PAT）：库内仅存 SHA-256 摘要，明文只在创建时返回一次。 */
@Data
@TableName("t_access_token")
public class AccessToken {
    private String id;
    @TableField("user_id")
    private String userId;
    private String name;
    /** 接入客户端标识：workbuddy / doubao / qwen / cursor / claude / custom */
    private String client;
    @TableField("token_hash")
    private String tokenHash;
    /** 明文前缀，仅用于列表展示（如 vf_pat_AbCdEf） */
    private String prefix;
    /** 逗号分隔 scopes：read / read,write */
    private String scopes;
    @TableField("expires_at")
    private LocalDateTime expiresAt;
    /** 仅限某个笔记本（folderId）；为空表示不限目录 */
    @TableField("folder_scope")
    private String folderScope;
    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;
    @TableField("revoked_at")
    private LocalDateTime revokedAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
