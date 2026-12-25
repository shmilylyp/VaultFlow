package com.vaultflow.license;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_license_key")
public class LicenseKey {
    private String id;
    @TableField("code_hash")
    private String codeHash;
    @TableField("code_hint")
    private String codeHint;
    @TableField("plan_type")
    private String planType;
    @TableField("duration_days")
    private Integer durationDays;
    private Integer quota;
    private String batch;
    private String status;
    @TableField("activated_by")
    private String activatedBy;
    @TableField("activated_at")
    private LocalDateTime activatedAt;
    @TableField("expires_at")
    private LocalDateTime expiresAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
