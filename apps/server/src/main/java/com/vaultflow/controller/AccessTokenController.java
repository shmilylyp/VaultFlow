package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.token.AccessTokenDto;
import com.vaultflow.token.AccessTokenService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 外部 AI 工具个人访问令牌管理：仅登录用户可管理，PAT 自身不可调用本接口。 */
@RestController
@RequestMapping("/api/tokens")
public class AccessTokenController {

    private final AccessTokenService tokenService;

    public AccessTokenController(AccessTokenService tokenService) {
        this.tokenService = tokenService;
    }

    @GetMapping
    public ApiResponse<List<AccessTokenDto.View>> list(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(tokenService.list(userId));
    }

    @PostMapping
    public ApiResponse<AccessTokenDto.CreateResp> create(@AuthenticationPrincipal String userId,
                                                         @Valid @RequestBody AccessTokenDto.CreateReq req) {
        return ApiResponse.ok(tokenService.create(userId, req));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> revoke(@AuthenticationPrincipal String userId, @PathVariable String id) {
        tokenService.revoke(userId, id);
        return ApiResponse.ok(null);
    }
}
