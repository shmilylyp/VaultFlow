package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.sync.SyncDto;
import com.vaultflow.sync.SyncService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 客户端增量同步入口。 */
@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final SyncService syncService;

    public SyncController(SyncService syncService) {
        this.syncService = syncService;
    }

    @GetMapping("/status")
    public ApiResponse<SyncDto.Status> status() {
        return ApiResponse.ok(syncService.status());
    }

    @PostMapping("/test")
    public ApiResponse<Boolean> test() {
        return ApiResponse.ok(syncService.testConnection());
    }

    /** 第 8 周：同步提供者列表 / 切换 / 指定 provider 连通性测试。 */
    @GetMapping("/providers")
    public ApiResponse<java.util.List<SyncDto.ProviderInfo>> providers() {
        return ApiResponse.ok(syncService.listProviders());
    }

    @PostMapping("/provider/{type}/switch")
    public ApiResponse<SyncDto.Status> switchProvider(@PathVariable String type) {
        return ApiResponse.ok(syncService.switchProvider(type));
    }

    @PostMapping("/provider/{type}/test")
    public ApiResponse<Boolean> testProvider(@PathVariable String type) {
        return ApiResponse.ok(syncService.testProvider(type));
    }

    @GetMapping("/pull")
    public ApiResponse<SyncDto.PullResult> pull(@AuthenticationPrincipal String userId,
                                                @RequestParam(required = false) String cursor) {
        return ApiResponse.ok(syncService.pull(userId, cursor));
    }

    @PostMapping("/push")
    public ApiResponse<SyncDto.PushResult> push(@AuthenticationPrincipal String userId,
                                                @Valid @RequestBody SyncDto.PushReq req) {
        return ApiResponse.ok(syncService.push(userId, req.getChanges() == null ? java.util.List.of() : req.getChanges()));
    }
}
