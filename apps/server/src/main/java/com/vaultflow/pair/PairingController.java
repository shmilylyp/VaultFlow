package com.vaultflow.pair;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.dto.AuthDto;
import com.vaultflow.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 多端配对（第 17 周）：桌面端登录后生成 6 位短码，手机端凭短码换一次性配对令牌，
 * 再用令牌免验证码登录同一账号。短码与令牌均为一次性、有效期有限，存内存即可。
 */
@RestController
@RequestMapping("/api/pairing")
public class PairingController {

    private final PairingService pairingService;
    private final AuthService authService;

    public PairingController(PairingService pairingService, AuthService authService) {
        this.pairingService = pairingService;
        this.authService = authService;
    }

    /** 桌面端生成配对码（需 JWT）。每账号同时只有一个有效码，重复生成会作废旧码。 */
    @PostMapping("/code")
    public ApiResponse<Map<String, Object>> createCode(@AuthenticationPrincipal String userId) {
        PairingService.PairingCode code = pairingService.createCode(userId);
        return ApiResponse.ok(Map.of(
                "code", code.code(),
                "expiresAt", code.expiresAt(),
                "ttlMinutes", PairingService.CODE_TTL_MINUTES));
    }

    /** 桌面端轮询配对进度（需 JWT）：手机是否已完成领取。 */
    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status(@AuthenticationPrincipal String userId,
                                                   @RequestParam String code) {
        return ApiResponse.ok(Map.of(
                "claimed", pairingService.isClaimed(userId, code)));
    }

    /** 手机端凭码领取一次性配对令牌（免登录，靠短码本身 + 全局限流 + 次数上限防护）。 */
    @PostMapping("/claim")
    public ApiResponse<Map<String, Object>> claim(@RequestBody Map<String, String> body,
                                                  HttpServletRequest request) {
        String code = body.getOrDefault("code", "").trim().toUpperCase();
        String pairingToken = pairingService.claim(code);
        return ApiResponse.ok(Map.of(
                "pairingToken", pairingToken,
                "serverUrl", resolveOrigin(request),
                "expiresInMinutes", PairingService.TOKEN_TTL_MINUTES));
    }

    /** 用一次性配对令牌换取正式 JWT，效果等同登录。令牌用后即焚。 */
    @PostMapping("/exchange")
    public ApiResponse<AuthDto.LoginResp> exchange(@RequestBody Map<String, String> body) {
        String token = body.getOrDefault("pairingToken", "").trim();
        var user = pairingService.consumeToken(token);
        return ApiResponse.ok(authService.issueLoginResp(user));
    }

    /** 以反向代理场景优先，取手机实际访问到的服务地址。 */
    private String resolveOrigin(HttpServletRequest request) {
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        String forwardedHost = request.getHeader("X-Forwarded-Host");
        String proto = forwardedProto != null && !forwardedProto.isBlank()
                ? forwardedProto.split(",")[0].trim() : request.getScheme();
        String host = forwardedHost != null && !forwardedHost.isBlank()
                ? forwardedHost.split(",")[0].trim() : request.getServerName()
                + (request.getServerPort() == 80 || request.getServerPort() == 443 ? "" : ":" + request.getServerPort());
        return proto + "://" + host;
    }
}
