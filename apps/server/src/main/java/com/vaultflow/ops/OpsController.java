package com.vaultflow.ops;

import com.vaultflow.common.ApiResponse;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 开发者管理后台：用户与设备、License 激活/解绑、AI 消耗排行、异常告警与一键封禁。 */
@RestController
@RequestMapping("/api/ops")
public class OpsController {

    private final OpsService ops;

    public OpsController(OpsService ops) {
        this.ops = ops;
    }

    @GetMapping("/overview")
    public ApiResponse<OpsService.Overview> overview(@AuthenticationPrincipal String userId) {
        ops.requireAdmin(userId);
        return ApiResponse.ok(ops.overview());
    }

    @GetMapping("/users")
    public ApiResponse<List<OpsService.UserView>> users(@AuthenticationPrincipal String userId,
                                                        @RequestParam(required = false) String keyword) {
        ops.requireAdmin(userId);
        return ApiResponse.ok(ops.users(keyword));
    }

    @PostMapping("/users/{id}/ban")
    public ApiResponse<Void> ban(@AuthenticationPrincipal String userId,
                                 @PathVariable String id, @RequestBody BanReq req) {
        ops.setBan(userId, id, req == null || !Boolean.FALSE.equals(req.getBanned()));
        return ApiResponse.ok(null);
    }

    @GetMapping("/top-ai")
    public ApiResponse<List<OpsService.UsageRank>> topAi(@AuthenticationPrincipal String userId) {
        ops.requireAdmin(userId);
        return ApiResponse.ok(ops.topAiUsers(20));
    }

    @GetMapping("/alerts")
    public ApiResponse<List<OpsService.AlertItem>> alerts(@AuthenticationPrincipal String userId) {
        ops.requireAdmin(userId);
        return ApiResponse.ok(ops.overview().getAlerts());
    }

    @GetMapping("/license-events")
    public ApiResponse<List<OpsService.LicenseEvent>> licenseEvents(@AuthenticationPrincipal String userId) {
        ops.requireAdmin(userId);
        return ApiResponse.ok(ops.licenseEvents());
    }

    @Data
    public static class BanReq {
        private Boolean banned;
    }
}
