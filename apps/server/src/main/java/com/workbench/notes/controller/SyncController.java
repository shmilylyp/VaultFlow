package com.workbench.notes.controller;

import com.workbench.notes.common.ApiResponse;
import com.workbench.notes.sync.SyncDto;
import com.workbench.notes.sync.SyncService;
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
