package com.vaultflow.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.vaultflow.agent.*;
import com.vaultflow.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Agent 工作流配置与双轨计费接口（第 12 周）。 */
@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final AgentService agentService;
    private final AgentConfigMapper agentMapper;
    private final BillingService billing;
    private final ApiCallLogMapper logMapper;

    public AgentController(AgentService agentService, AgentConfigMapper agentMapper,
                           BillingService billing, ApiCallLogMapper logMapper) {
        this.agentService = agentService;
        this.agentMapper = agentMapper;
        this.billing = billing;
        this.logMapper = logMapper;
    }

    @GetMapping("/configs")
    public ApiResponse<List<AgentConfig>> configs(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(agentService.list(userId));
    }

    @PostMapping("/configs")
    public ApiResponse<AgentConfig> save(@AuthenticationPrincipal String userId,
                                         @Valid @RequestBody AgentConfig config) {
        return ApiResponse.ok(agentService.save(userId, config));
    }

    @DeleteMapping("/configs/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal String userId, @PathVariable String id) {
        agentService.delete(userId, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/auto-tag")
    public ApiResponse<Map<String, Object>> autoTag(@AuthenticationPrincipal String userId,
                                                    @Valid @RequestBody TagReq req) {
        return ApiResponse.ok(Map.of("tags", agentService.autoTag(userId, req.getNoteId())));
    }

    @PostMapping("/weekly-report")
    public ApiResponse<Map<String, String>> weekly(@AuthenticationPrincipal String userId) {
        var note = agentService.generateWeeklyReport(userId);
        return ApiResponse.ok(Map.of("noteId", note.getId(), "title", note.getTitle()));
    }

    @GetMapping("/billing")
    public ApiResponse<BillingView> billing(@AuthenticationPrincipal String userId) {
        BillingAccount account = billing.account(userId);
        String effective = billing.resolveMode(userId, "LLM");
        BillingView view = new BillingView();
        view.setMode(account.getMode());
        view.setEffectiveMode(effective);
        view.setQuotaUsed(account.getQuotaUsed());
        view.setQuotaTotal(account.getQuotaTotal());
        view.setHostedEnabled(billing.isHostedEnabled());
        return ApiResponse.ok(view);
    }

    @PostMapping("/billing/mode")
    public ApiResponse<BillingView> setMode(@AuthenticationPrincipal String userId,
                                            @Valid @RequestBody ModeReq req) {
        BillingAccount account = billing.setMode(userId, req.getMode());
        BillingView view = new BillingView();
        view.setMode(account.getMode());
        view.setEffectiveMode(billing.resolveMode(userId, "LLM"));
        view.setQuotaUsed(account.getQuotaUsed());
        view.setQuotaTotal(account.getQuotaTotal());
        view.setHostedEnabled(billing.isHostedEnabled());
        return ApiResponse.ok(view);
    }

    @GetMapping("/call-logs")
    public ApiResponse<Page<ApiCallLog>> callLogs(@AuthenticationPrincipal String userId,
                                                  @RequestParam(defaultValue = "1") long page,
                                                  @RequestParam(defaultValue = "20") long size) {
        Page<ApiCallLog> p = new Page<>(page, Math.min(size, 100));
        return ApiResponse.ok(logMapper.selectPage(p, new LambdaQueryWrapper<ApiCallLog>()
                .eq(ApiCallLog::getUserId, userId)
                .orderByDesc(ApiCallLog::getCreatedAt)));
    }

    @Data
    public static class BillingView {
        private String mode;
        private String effectiveMode;
        private Long quotaUsed;
        private Long quotaTotal;
        private boolean hostedEnabled;
    }

    @Data
    public static class TagReq {
        private String noteId;
    }

    @Data
    public static class ModeReq {
        private String mode;
    }
}
