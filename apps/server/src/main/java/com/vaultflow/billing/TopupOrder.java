package com.vaultflow.billing;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** AI 加油包 / 订阅订单：支付回调幂等，成功后自动补额度或升级权益。 */
@Data
@TableName("t_ai_topup_order")
public class TopupOrder {
    @TableId
    private String id;
    @TableField("user_id")
    private String userId;
    private String provider;
    @TableField("pack_code")
    private String packCode;
    @TableField("amount_cents")
    private Long amountCents;
    @TableField("quota_tokens")
    private Long quotaTokens;
    private String status;
    @TableField("external_id")
    private String externalId;
    @TableField("paid_at")
    private LocalDateTime paidAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
