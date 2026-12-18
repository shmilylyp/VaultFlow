package com.vaultflow.share;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 分享页评论（第 13 周，支持楼中楼）。 */
@Data
@TableName("t_comment")
public class Comment {
    private String id;
    @TableField("share_id")
    private String shareId;
    @TableField("parent_id")
    private String parentId;
    @TableField("user_id")
    private String userId;
    private String content;
    @TableField("created_at")
    private LocalDateTime createdAt;
    /** 非表字段：评论者昵称 */
    @TableField(exist = false)
    private String author;
}
