package com.vaultflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_user")
public class User {
    private String id;
    private String username;
    @TableField("password_hash")
    private String passwordHash;
    private String email;
    private String plan;
    @TableField("plan_type")
    private String planType;
    @TableField("expire_at")
    private LocalDateTime expireAt;
    /** 权益配额：允许绑定的桌面端数量（Pro 默认 3） */
    private Integer quota;
    @TableField("quota_used")
    private Long quotaUsed;
    @TableField("quota_total")
    private Long quotaTotal;
    @TableField("banned")
    private Boolean banned;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
