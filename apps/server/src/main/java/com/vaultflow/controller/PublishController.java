package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.publish.PublishDraft;
import com.vaultflow.publish.PublishService;
import com.vaultflow.publish.PublishWorkflowService;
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
    private final PublishWorkflowService workflowService;

    public PublishController(PublishService publishService, PublishWorkflowService workflowService) {
        this.publishService = publishService;
        this.workflowService = workflowService;
    }

    /** v1.3.0：发布工作流指引与内容安全状态。 */
    @GetMapping("/workflow")
    public ApiResponse<java.util.Map<String, Object>> workflow() {
        return ApiResponse.ok(workflowService.workflow());
    }

    /** v1.3.0：发布前排版质量检查与内容安全预检。 */
    @PostMapping("/check")
    public ApiResponse<java.util.List<java.util.Map<String, Object>>> check(@RequestBody CheckReq req) {
        return ApiResponse.ok(workflowService.check(req.getTitle(), req.getMarkdown(), req.getPlatform()));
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
    public static class CheckReq {
        private String title;
        private String markdown;
        private String platform;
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
