package com.vaultflow.sync;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户级远程同步配置：非敏感参数存 JSON，凭据由 CryptoService 加密后存 encrypted_secrets。 */
@Data
@TableName("t_sync_config")
public class SyncConfigEntity {

    /** 每个用户仅一条同步配置，user_id 即主键。 */
    @TableId("user_id")
    private String userId;

    private String provider;

    @TableField("settings_json")
    private String settingsJson;

    @TableField("encrypted_secrets")
    private String encryptedSecrets;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
