package com.vaultflow.license;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_license_device")
public class LicenseDevice {
    private String id;
    @TableField("user_id")
    private String userId;
    @TableField("license_id")
    private String licenseId;
    @TableField("device_fingerprint")
    private String deviceFingerprint;
    @TableField("device_name")
    private String deviceName;
    @TableField("last_seen_at")
    private LocalDateTime lastSeenAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
