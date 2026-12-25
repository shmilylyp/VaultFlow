package com.vaultflow.entitlement;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 统一权益拦截：多源同步适配器切换、配置与诊断仅对 PRO / CLOUD 开放。
 * 基础增量同步（/api/sync/pull、/api/sync/push）与只读状态查询对所有用户开放。
 * MCP 工具为单端点多工具，在 McpService / ToolController 内按工具名精细校验。
 */
@Component
public class EntitlementInterceptor implements HandlerInterceptor {

    private final EntitlementService entitlementService;

    public EntitlementInterceptor(EntitlementService entitlementService) {
        this.entitlementService = entitlementService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String path = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && path.startsWith(context)) {
            path = path.substring(context.length());
        }
        if (!isProtected(path, request.getMethod())) return true;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String userId = auth != null && auth.getPrincipal() instanceof String id ? id : null;
        entitlementService.requireSyncAdapter(userId, "多源同步适配器");
        return true;
    }

    private static boolean isProtected(String path, String method) {
        if ("/api/sync/config".equals(path) && ("PUT".equals(method) || "DELETE".equals(method))) return true;
        if ("/api/sync/test".equals(path) && "POST".equals(method)) return true;
        if (path.startsWith("/api/sync/provider/") && "POST".equals(method)) {
            String rest = path.substring("/api/sync/provider/".length());
            return rest.matches("[^/]+/(switch|test|diagnose)");
        }
        return false;
    }
}
