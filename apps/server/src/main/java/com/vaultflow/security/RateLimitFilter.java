package com.vaultflow.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.common.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 接口限流防刷（第 15 周）：进程内滑动窗口，按路径类别区分配额。
 * 生产多实例场景可替换为 Redis 令牌桶；此处保持零外部依赖。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    @Value("${app.rate-limit.enabled:true}")
    private boolean enabled;
    @Value("${app.rate-limit.auth:10}")
    private int authLimit;
    @Value("${app.rate-limit.ai:30}")
    private int aiLimit;
    @Value("${app.rate-limit.write:120}")
    private int writeLimit;

    private final ObjectMapper objectMapper;
    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled) { chain.doFilter(request, response); return; }

        String path = request.getRequestURI();
        // CORS 预检不消耗业务配额
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) { chain.doFilter(request, response); return; }
        if (path.startsWith("/s/") || path.equals("/mcp")) { chain.doFilter(request, response); return; }

        Category category = categorize(path, request.getMethod());
        int limit = category.limit;
        String key = category.key + ":" + clientIp(request);
        long now = System.currentTimeMillis();
        Deque<Long> hits = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (hits) {
            while (!hits.isEmpty() && now - hits.peekFirst() > 60_000) hits.pollFirst();
            if (hits.size() >= limit) {
                response.setStatus(429);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                objectMapper.writeValue(response.getWriter(),
                        ApiResponse.fail(429, "RATE_LIMITED", "请求过于频繁，请稍后再试"));
                return;
            }
            hits.addLast(now);
        }
        // 简单清理，避免长期运行的内存增长
        if (windows.size() > 10_000) windows.entrySet().removeIf(e -> {
            Deque<Long> d = e.getValue();
            synchronized (d) { return d.isEmpty() || System.currentTimeMillis() - d.peekFirst() > 120_000; }
        });
        chain.doFilter(request, response);
    }

    private Category categorize(String path, String method) {
        if (path.startsWith("/api/auth/")) return new Category("auth", authLimit);
        if (path.startsWith("/api/ai/") || path.startsWith("/api/knowledge/")) return new Category("ai", aiLimit);
        if ("GET".equalsIgnoreCase(method)) return new Category("read", 1000);
        return new Category("write", writeLimit);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private record Category(String key, int limit) {}
}
