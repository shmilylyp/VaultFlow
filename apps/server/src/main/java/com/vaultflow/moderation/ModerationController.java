package com.vaultflow.moderation;

import com.vaultflow.common.ApiResponse;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 内容安全审核状态与客户端预检接口。 */
@RestController
@RequestMapping("/api/moderation")
public class ModerationController {

    private final ModerationService moderation;

    public ModerationController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(Map.of(
                "provider", moderation.provider(),
                "enabled", moderation.enabled(),
                "scenes", java.util.List.of("AI_PROMPT", "AI_OUTPUT", "COMMENT", "SHARE", "PUBLISH")));
    }

    @PostMapping("/check")
    public ApiResponse<ModerationResult> check(@AuthenticationPrincipal String userId,
                                               @RequestBody CheckReq req) {
        return ApiResponse.ok(moderation.check(req.getText(), req.getScene()));
    }

    @Data
    public static class CheckReq {
        private String text;
        private String scene;
    }
}
