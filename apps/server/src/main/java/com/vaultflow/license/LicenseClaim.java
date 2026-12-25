package com.vaultflow.license;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 免费体验领码问卷与幂等发码记录：email 仅存 SHA-256，兑换码仅存 AES-GCM 密文。 */
@Data
@TableName("t_license_claim")
public class LicenseClaim {
    private String id;
    @TableField("email_hash")
    private String emailHash;
    private String nickname;
    private String scene;
    @TableField("primary_client")
    private String primaryClient;
    @TableField("batch_code")
    private String batchCode;
    @TableField("plan_code")
    private String planCode;
    @TableField("key_id")
    private String keyId;
    @TableField("code_cipher")
    private String codeCipher;
    @TableField("expires_at")
    private LocalDateTime expiresAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
