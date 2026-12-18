package com.vaultflow.share;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 分享页（第 13 周，对应 t_share_page）。 */
@Data
@TableName("t_share_page")
public class SharePage {
    @TableId
    @TableField("share_id")
    private String shareId;
    @TableField("user_id")
    private String userId;
    @TableField("note_id")
    private String noteId;
    @TableField("access_type")
    private String accessType;
    @TableField("password_hash")
    private String passwordHash;
    @TableField("expire_at")
    private LocalDateTime expireAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
