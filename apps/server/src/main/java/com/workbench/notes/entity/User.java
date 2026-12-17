package com.workbench.notes.entity;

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
    @TableField("quota_used")
    private Long quotaUsed;
    @TableField("quota_total")
    private Long quotaTotal;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
