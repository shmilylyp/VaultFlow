package com.vaultflow.publish;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 多平台发布草稿（第 14 周）。 */
@Data
@TableName("t_publish_draft")
public class PublishDraft {
    private String id;
    @TableField("user_id")
    private String userId;
    @TableField("note_id")
    private String noteId;
    private String platform;
    private String title;
    private String markdown;
    private String html;
    private String status;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
