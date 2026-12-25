package com.vaultflow.license;

import com.vaultflow.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 授权与权益：客户端激活 / 设备解绑 / 离线凭证，以及后台兑换码管理。 */
@RestController
@RequestMapping("/api/license")
public class LicenseController {

    private final LicenseKeyService service;
    private final LicenseSigningService signing;
    private final FreeLicenseClaimService claimService;

    public LicenseController(LicenseKeyService service, LicenseSigningService signing,
                             FreeLicenseClaimService claimService) {
        this.service = service;
        this.signing = signing;
        this.claimService = claimService;
    }

    /** 免费三档领码（公开、幂等、问卷标签最小必要，不含笔记正文或密钥）。 */
    @PostMapping("/claim")
    public ApiResponse<LicenseDto.ClaimResp> claim(@Valid @RequestBody LicenseDto.ClaimReq req) {
        return ApiResponse.ok(claimService.claim(req));
    }

    /** 离线验签公钥（PEM），无需登录。 */
    @GetMapping("/public-key")
    public ApiResponse<String> publicKey() {
        return ApiResponse.ok(signing.publicKeyPem());
    }

    /** 当前用户权益、设备列表与 RSA 签名激活凭证。fingerprint 可省略。 */
    @GetMapping("/status")
    public ApiResponse<LicenseDto.StatusView> status(@AuthenticationPrincipal String userId,
                                                     @RequestParam(required = false) String fingerprint) {
        return ApiResponse.ok(service.status(userId, fingerprint));
    }

    @PostMapping("/activate")
    public ApiResponse<LicenseDto.StatusView> activate(@AuthenticationPrincipal String userId,
                                                       @Valid @RequestBody LicenseDto.ActivateReq req) {
        return ApiResponse.ok(service.activate(userId, req));
    }

    @PostMapping("/device/heartbeat")
    public ApiResponse<LicenseDto.StatusView> heartbeat(@AuthenticationPrincipal String userId,
                                                        @Valid @RequestBody LicenseDto.HeartbeatReq req) {
        return ApiResponse.ok(service.heartbeat(userId, req));
    }

    @DeleteMapping("/devices/{deviceId}")
    public ApiResponse<LicenseDto.StatusView> unbind(@AuthenticationPrincipal String userId,
                                                     @PathVariable String deviceId,
                                                     @RequestParam(required = false) String fingerprint) {
        service.unbindDevice(userId, deviceId);
        return ApiResponse.ok(service.status(userId, fingerprint));
    }

    // ---- 后台批量发码 / 导入（需 APP_ADMIN_EMAILS 中包含当前账号邮箱） ----

    @GetMapping("/keys")
    public ApiResponse<List<LicenseDto.KeyView>> keys(@AuthenticationPrincipal String userId,
                                                      @RequestParam(required = false) String status) {
        return ApiResponse.ok(service.listKeys(userId, status));
    }

    @PostMapping("/keys/batch")
    public ApiResponse<LicenseDto.KeyBatchResp> batch(@AuthenticationPrincipal String userId,
                                                      @Valid @RequestBody LicenseDto.KeyBatchReq req) {
        return ApiResponse.ok(service.generateBatch(userId, req));
    }

    @PostMapping("/keys/import")
    public ApiResponse<LicenseDto.KeyBatchResp> importCodes(@AuthenticationPrincipal String userId,
                                                            @Valid @RequestBody LicenseDto.KeyImportReq req) {
        return ApiResponse.ok(service.importCodes(userId, req));
    }

    @PostMapping("/keys/{keyId}/revoke")
    public ApiResponse<Void> revoke(@AuthenticationPrincipal String userId, @PathVariable String keyId) {
        service.revokeKey(userId, keyId);
        return ApiResponse.ok(null);
    }
}
