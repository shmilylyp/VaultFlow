package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.sync.SyncConflictService;
import com.vaultflow.sync.SyncConfigDto;
import com.vaultflow.sync.SyncConfigService;
import com.vaultflow.sync.SyncDto;
import com.vaultflow.sync.SyncService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 客户端增量同步与远程同步源配置入口。 */
@RestController
@RequestMapping("/api/sync")
public class SyncController {

    private final SyncService syncService;
    private final SyncConfigService configService;
    private final SyncConflictService conflictService;

    public SyncController(SyncService syncService, SyncConfigService configService,
                          SyncConflictService conflictService) {
        this.syncService = syncService;
        this.configService = configService;
        this.conflictService = conflictService;
    }

    @GetMapping("/status")
    public ApiResponse<SyncDto.Status> status(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(syncService.status(userId));
    }

    @PostMapping("/test")
    public ApiResponse<Boolean> test(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(syncService.testConnection(userId));
    }

    /** 当前用户的远程同步配置（脱敏视图）。 */
    @GetMapping("/config")
    public ApiResponse<SyncConfigDto.ConfigView> config(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(configService.view(userId));
    }

    /** 保存 / 更新远程同步配置；token 留空保留原值。 */
    @PutMapping("/config")
    public ApiResponse<SyncConfigDto.ConfigView> saveConfig(@AuthenticationPrincipal String userId,
                                                            @RequestBody SyncConfigDto.SaveReq req) {
        return ApiResponse.ok(configService.save(userId, req));
    }

    /** 删除用户配置，回退到服务端环境变量默认值。 */
    @DeleteMapping("/config")
    public ApiResponse<Void> resetConfig(@AuthenticationPrincipal String userId) {
        configService.reset(userId);
        return ApiResponse.ok(null);
    }

    /** 同步提供者列表 / 切换 / 指定 provider 连通性测试。 */
    @GetMapping("/providers")
    public ApiResponse<java.util.List<SyncDto.ProviderInfo>> providers(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(syncService.listProviders(userId));
    }

    @PostMapping("/provider/{type}/switch")
    public ApiResponse<SyncDto.Status> switchProvider(@AuthenticationPrincipal String userId,
                                                      @PathVariable String type) {
        return ApiResponse.ok(syncService.switchProvider(userId, type));
    }

    @PostMapping("/provider/{type}/test")
    public ApiResponse<Boolean> testProvider(@AuthenticationPrincipal String userId,
                                             @PathVariable String type) {
        return ApiResponse.ok(syncService.testProvider(userId, type));
    }

    /** 对指定同步源做连通性诊断，返回具体原因、修复建议与检测目标（均已脱敏）。 */
    @PostMapping("/provider/{type}/diagnose")
    public ApiResponse<SyncDto.TestResult> diagnoseProvider(@AuthenticationPrincipal String userId,
                                                            @PathVariable String type) {
        return ApiResponse.ok(syncService.testProviderDetail(userId, type));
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

    /** 同步冲突可视化：待处理冲突列表与三选一解决。 */
    @GetMapping("/conflicts")
    public ApiResponse<java.util.List<SyncDto.ConflictView>> conflicts(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(conflictService.listPending(userId));
    }

    @PostMapping("/conflicts/{id}/resolve")
    public ApiResponse<SyncDto.ConflictView> resolveConflict(@AuthenticationPrincipal String userId,
                                                             @PathVariable String id,
                                                             @RequestBody ResolveReq req) {
        return ApiResponse.ok(conflictService.resolve(userId, id, req == null ? null : req.getResolution()));
    }

    public static class ResolveReq {
        private String resolution;

        public String getResolution() { return resolution; }
        public void setResolution(String resolution) { this.resolution = resolution; }
    }
}
