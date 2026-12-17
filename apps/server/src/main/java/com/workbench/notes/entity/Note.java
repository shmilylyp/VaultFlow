package com.workbench.notes.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_note")
public class Note {
    private String id;
    @TableField("user_id")
    private String userId;
    private String title;
    @TableField("content_md")
    private String contentMd;
    @TableField("folder_id")
    private String folderId;
    private String tags;
    private Integer version;
    @TableField("content_hash")
    private String contentHash;
    @TableField("is_deleted")
    private Boolean isDeleted;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
