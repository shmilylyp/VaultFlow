package com.vaultflow.telemetry;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 脱敏遥测事件：仅枚举事件、耗时与错误码，绝不落笔记正文/附件/密钥。 */
@Data
@TableName("t_telemetry_event")
public class TelemetryEvent {
    private String id;
    @TableField("user_id")
    private String userId;
    @TableField("anonymous_id")
    private String anonymousId;
    private String event;
    @TableField("duration_ms")
    private Integer durationMs;
    @TableField("error_code")
    private String errorCode;
    @TableField("app_version")
    private String appVersion;
    private String platform;
    @TableField("plan_code")
    private String planCode;
    @TableField("occurred_at")
    private LocalDateTime occurredAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
