package com.vaultflow.share;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 消息通知（第 13 周）。 */
@Data
@TableName("t_notification")
public class Notification {
    private String id;
    @TableField("user_id")
    private String userId;
    private String type;
    private String content;
    @TableField("ref_id")
    private String refId;
    @TableField("is_read")
    private Boolean isRead;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
