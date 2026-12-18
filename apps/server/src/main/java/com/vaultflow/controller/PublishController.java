package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.publish.PublishDraft;
import com.vaultflow.publish.PublishService;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 多平台草稿推送接口（第 14 周）。 */
@RestController
@RequestMapping("/api/publish")
public class PublishController {

    private final PublishService publishService;

    public PublishController(PublishService publishService) {
        this.publishService = publishService;
    }

    @PostMapping("/drafts")
    public ApiResponse<PublishDraft> save(@AuthenticationPrincipal String userId,
                                          @Valid @RequestBody DraftReq req) {
        return ApiResponse.ok(publishService.save(userId, req.getNoteId(), req.getPlatform(),
                req.getTitle(), req.getMarkdown(), req.getHtml()));
    }

    @GetMapping("/drafts")
    public ApiResponse<List<PublishDraft>> list(@AuthenticationPrincipal String userId,
                                                @RequestParam(required = false) String platform) {
        return ApiResponse.ok(publishService.list(userId, platform));
    }

    @DeleteMapping("/drafts/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal String userId, @PathVariable String id) {
        publishService.delete(userId, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/drafts/{id}/published")
    public ApiResponse<PublishDraft> markPublished(@AuthenticationPrincipal String userId, @PathVariable String id) {
        return ApiResponse.ok(publishService.markPublished(userId, id));
    }

    @Data
    public static class DraftReq {
        private String noteId;
        private String platform;
        private String title;
        private String markdown;
        private String html;
    }
}
