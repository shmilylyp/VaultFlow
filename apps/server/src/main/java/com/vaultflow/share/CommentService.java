package com.vaultflow.share;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import com.vaultflow.moderation.ModerationService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 分享评论（第 13 周）：底部评论 + 楼中楼回复 + 消息通知。 */
@Service
public class CommentService {

    private final CommentMapper commentMapper;
    private final ShareService shareService;
    private final NotificationMapper notificationMapper;
    private final UserMapper userMapper;
    private final ModerationService moderation;

    public CommentService(CommentMapper commentMapper, ShareService shareService,
                          NotificationMapper notificationMapper, UserMapper userMapper,
                          ModerationService moderation) {
        this.commentMapper = commentMapper;
        this.shareService = shareService;
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.moderation = moderation;
    }

    /** 发表评论。userId 可为空（匿名读者）；parentId 指定则为楼中楼回复。 */
    public Comment post(String shareId, String parentId, String userId, String content) {
        shareService.get(shareId);
        if (content == null || content.isBlank()) throw new IllegalArgumentException("评论内容不能为空");
        moderation.require(content, "COMMENT");
        if (parentId != null && !parentId.isBlank()) {
            Comment parent = commentMapper.selectById(parentId);
            if (parent == null || !shareId.equals(parent.getShareId())) {
                throw new IllegalArgumentException("被回复的评论不存在");
            }
        }
        Comment comment = new Comment();
        comment.setId(UUID.randomUUID().toString());
        comment.setShareId(shareId);
        comment.setParentId(parentId == null || parentId.isBlank() ? null : parentId);
        comment.setUserId(userId);
        comment.setContent(content.trim());
        comment.setCreatedAt(LocalDateTime.now());
        commentMapper.insert(comment);

        notifyReply(shareId, parentId, userId, content);
        return comment;
    }

    private void notifyReply(String shareId, String parentId, String commenterId, String content) {
        String excerpt = content.length() > 60 ? content.substring(0, 60) + "…" : content;
        SharePage share = shareService.get(shareId);
        // 通知分享者
        if (share.getUserId() != null && !share.getUserId().equals(commenterId)) {
            createNotification(share.getUserId(), "COMMENT", "有人评论了你的分享：" + excerpt, shareId);
        }
        // 楼中楼：通知被回复者
        if (parentId != null) {
            Comment parent = commentMapper.selectById(parentId);
            if (parent != null && parent.getUserId() != null && !parent.getUserId().equals(commenterId)) {
                createNotification(parent.getUserId(), "REPLY", "有人回复了你的评论：" + excerpt, shareId);
            }
        }
    }

    private void createNotification(String userId, String type, String content, String refId) {
        Notification n = new Notification();
        n.setId(UUID.randomUUID().toString());
        n.setUserId(userId);
        n.setType(type);
        n.setContent(content);
        n.setRefId(refId);
        n.setIsRead(false);
        n.setCreatedAt(LocalDateTime.now());
        notificationMapper.insert(n);
    }

    /** 按时间正序返回全部评论，补齐作者昵称。前端按 parentId 组装楼中楼。 */
    public List<Comment> list(String shareId) {
        List<Comment> comments = commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getShareId, shareId)
                .orderByAsc(Comment::getCreatedAt));
        fillAuthors(comments);
        return comments;
    }

    private void fillAuthors(List<Comment> comments) {
        List<String> userIds = comments.stream().map(Comment::getUserId).filter(java.util.Objects::nonNull).distinct().toList();
        if (userIds.isEmpty()) return;
        Map<String, String> names = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, User::getUsername, (a, b) -> a, java.util.HashMap::new));
        for (Comment c : comments) {
            c.setAuthor(c.getUserId() == null ? "访客" : names.getOrDefault(c.getUserId(), "用户"));
        }
    }

    public List<Notification> notifications(String userId, boolean unreadOnly) {
        LambdaQueryWrapper<Notification> q = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .orderByDesc(Notification::getCreatedAt);
        if (unreadOnly) q.eq(Notification::getIsRead, false);
        return notificationMapper.selectList(q);
    }

    public void markRead(String userId, String id) {
        Notification n = notificationMapper.selectById(id);
        if (n == null || !userId.equals(n.getUserId())) throw new IllegalArgumentException("通知不存在");
        n.setIsRead(true);
        notificationMapper.updateById(n);
    }

    public int unreadCount(String userId) {
        return notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getIsRead, false)).intValue();
    }
}
