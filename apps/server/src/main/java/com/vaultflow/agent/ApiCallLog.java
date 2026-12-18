package com.vaultflow.agent;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** AI API 调用日志（第 12 周）。 */
@Data
@TableName("t_api_call_log")
public class ApiCallLog {
    private String id;
    @TableField("user_id")
    private String userId;
    private String capability;
    @TableField("billing_mode")
    private String billingMode;
    private String model;
    @TableField("tokens_in")
    private Integer tokensIn;
    @TableField("tokens_out")
    private Integer tokensOut;
    @TableField("latency_ms")
    private Long latencyMs;
    private Boolean success;
    @TableField("error_msg")
    private String errorMsg;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
