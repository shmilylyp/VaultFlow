package com.vaultflow.diagnostics;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_diagnostic_log")
public class DiagnosticLog {
    private String id;
    @TableField("user_id")
    private String userId;
    private String level;
    private String channel;
    @TableField("app_version")
    private String appVersion;
    @TableField("error_type")
    private String errorType;
    private String message;
    @TableField("stack_hash")
    private String stackHash;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
