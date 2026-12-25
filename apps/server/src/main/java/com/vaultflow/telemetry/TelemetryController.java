package com.vaultflow.telemetry;

import com.vaultflow.common.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 脱敏遥测上报：公开可用（本地模式无账号），字段白名单由 TelemetryService 严格校验。 */
@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController {

    private final TelemetryService service;

    public TelemetryController(TelemetryService service) {
        this.service = service;
    }

    @PostMapping("/batch")
    public ApiResponse<TelemetryDto.BatchResp> batch(@AuthenticationPrincipal String userId,
                                                     @RequestBody String raw) {
        return ApiResponse.ok(service.batch(userId, raw));
    }
}
