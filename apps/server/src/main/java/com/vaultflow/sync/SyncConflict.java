package com.vaultflow.sync;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 多端同步冲突记录：保留本地与远端快照，等待用户三选一解决。 */
@Data
@TableName("t_sync_conflict")
public class SyncConflict {
    private String id;
    @TableField("user_id")
    private String userId;
    @TableField("note_id")
    private String noteId;
    private String provider;
    @TableField("local_title")
    private String localTitle;
    @TableField("local_content")
    private String localContent;
    @TableField("local_updated_at")
    private String localUpdatedAt;
    @TableField("remote_title")
    private String remoteTitle;
    @TableField("remote_content")
    private String remoteContent;
    @TableField("remote_updated_at")
    private String remoteUpdatedAt;
    private String status;
    private String resolution;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("resolved_at")
    private LocalDateTime resolvedAt;
}
