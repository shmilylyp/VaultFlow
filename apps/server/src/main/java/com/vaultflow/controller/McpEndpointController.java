package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.entitlement.EntitlementService;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 云端免穿透 MCP 端点信息：官方托管域名由 APP_MCP_PUBLIC_URL 注入。 */
@RestController
public class McpEndpointController {

    private final EntitlementService entitlement;

    @Value("${app.mcp.public-url:}")
    private String publicUrl;

    public McpEndpointController(EntitlementService entitlement) {
        this.entitlement = entitlement;
    }

    @Data
    public static class EndpointView {
        private String sseUrl;
        private String httpUrl;
        private boolean enabled;
        private String planType;
    }

    @GetMapping("/api/mcp/endpoint")
    public ApiResponse<EndpointView> endpoint(@AuthenticationPrincipal String userId) {
        String base = publicUrl == null || publicUrl.isBlank() ? "" : publicUrl.replaceAll("/+$", "");
        EndpointView view = new EndpointView();
        view.setSseUrl(base + "/mcp/sse");
        view.setHttpUrl(base + "/mcp");
        view.setPlanType(entitlement.current(userId).getPlanType());
        view.setEnabled(base.startsWith("https://") && entitlement.current(userId).isPaid());
        return ApiResponse.ok(view);
    }
}
