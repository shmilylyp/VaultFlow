package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.entity.Note;
import com.vaultflow.share.*;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 公开分享与评论（第 13 周）。/api/share/view/** 与评论接口允许匿名访问。 */
@RestController
@RequestMapping("/api/share")
public class ShareController {

    private final ShareService shareService;
    private final CommentService commentService;

    public ShareController(ShareService shareService, CommentService commentService) {
        this.shareService = shareService;
        this.commentService = commentService;
    }

    @GetMapping("/mine")
    public ApiResponse<List<SharePage>> mine(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(shareService.list(userId));
    }

    @PostMapping
    public ApiResponse<SharePage> create(@AuthenticationPrincipal String userId,
                                         @Valid @RequestBody CreateReq req) {
        return ApiResponse.ok(shareService.create(userId, req.getNoteId(), req.getAccessType(),
                req.getPassword(), req.getExpireDays()));
    }

    @DeleteMapping("/{shareId}")
    public ApiResponse<Void> revoke(@AuthenticationPrincipal String userId, @PathVariable String shareId) {
        shareService.revoke(userId, shareId);
        return ApiResponse.ok(null);
    }

    /** 公开只读访问；PASSWORD 类型需带 password。 */
    @GetMapping("/view/{shareId}")
    public ApiResponse<SharedNoteView> view(@PathVariable String shareId,
                                            @RequestParam(required = false) String password) {
        Note note = shareService.view(shareId, password);
        SharePage page = shareService.get(shareId);
        SharedNoteView view = new SharedNoteView();
        view.setTitle(note.getTitle());
        view.setContentMd(note.getContentMd());
        view.setUpdatedAt(note.getUpdatedAt());
        view.setAccessType(page.getAccessType());
        view.setPasswordProtected(ShareService.TYPE_PASSWORD.equals(page.getAccessType()));
        return ApiResponse.ok(view);
    }

    @GetMapping("/{shareId}/comments")
    public ApiResponse<List<Comment>> comments(@PathVariable String shareId) {
        return ApiResponse.ok(commentService.list(shareId));
    }

    /** 匿名或登录读者均可评论；登录读者传 JWT 时 @AuthenticationPrincipal 注入 userId。 */
    @PostMapping("/{shareId}/comments")
    public ApiResponse<Comment> postComment(@PathVariable String shareId,
                                            @AuthenticationPrincipal String userId,
                                            @Valid @RequestBody CommentReq req) {
        return ApiResponse.ok(commentService.post(shareId, req.getParentId(), userId, req.getContent()));
    }

    @GetMapping("/notifications")
    public ApiResponse<Map<String, Object>> notifications(@AuthenticationPrincipal String userId,
                                                          @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return ApiResponse.ok(Map.of(
                "items", commentService.notifications(userId, unreadOnly),
                "unread", commentService.unreadCount(userId)));
    }

    @PostMapping("/notifications/{id}/read")
    public ApiResponse<Void> markRead(@AuthenticationPrincipal String userId, @PathVariable String id) {
        commentService.markRead(userId, id);
        return ApiResponse.ok(null);
    }

    @Data
    public static class SharedNoteView {
        private String title;
        private String contentMd;
        private java.time.LocalDateTime updatedAt;
        private String accessType;
        private boolean passwordProtected;
    }

    @Data
    public static class CreateReq {
        private String noteId;
        private String accessType;
        private String password;
        private Integer expireDays;
    }

    @Data
    public static class CommentReq {
        private String parentId;
        private String content;
    }
}
