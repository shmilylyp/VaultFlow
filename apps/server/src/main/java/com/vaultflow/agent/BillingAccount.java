package com.vaultflow.agent;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 双轨计费账户（第 12 周）。BYOK=自带 Key 不扣额度；HOSTED=官方托管按量扣减。 */
@Data
@TableName("t_billing_account")
public class BillingAccount {
    @TableId
    @TableField("user_id")
    private String userId;
    /** AUTO / BYOK / HOSTED */
    private String mode;
    @TableField("quota_used")
    private Long quotaUsed;
    @TableField("quota_total")
    private Long quotaTotal;
    @TableField("quota_reset_at")
    private LocalDateTime quotaResetAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
