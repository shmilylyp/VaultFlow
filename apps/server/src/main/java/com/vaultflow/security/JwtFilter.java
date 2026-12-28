package com.vaultflow.security;

import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import com.vaultflow.token.AccessToken;
import com.vaultflow.token.AccessTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bearer 鉴权：JWT 用于账号 API（封禁账号直接拒绝）；vf_pat_ 个人访问令牌仅限 MCP / 工具端点。 */
@Component
public class JwtFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final AccessTokenService tokenService;
    private final UserMapper userMapper;

    public JwtFilter(JwtUtil jwtUtil, AccessTokenService tokenService, UserMapper userMapper) {
        this.jwtUtil = jwtUtil;
        this.tokenService = tokenService;
        this.userMapper = userMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            String raw = auth.substring(7);
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            String userId = null;
            AccessToken pat = null;
            if (raw.startsWith(AccessTokenService.PREFIX)) {
                // PAT 只能访问工具端点，避免泄露后接管完整账号 API
                if (isToolPath(request)) {
                    pat = tokenService.verify(raw);
                    if (pat != null) {
                        userId = pat.getUserId();
                        authorities.add(new SimpleGrantedAuthority(AuthScopes.READ));
                        if (pat.getScopes() != null && pat.getScopes().contains("write")) {
                            authorities.add(new SimpleGrantedAuthority(AuthScopes.WRITE));
                        }
                    }
                }
            } else {
                try {
                    userId = jwtUtil.userId(raw);
                    User user = userId == null ? null : userMapper.selectById(userId);
                    if (user == null) {
                        // 服务端重启/数据重置后旧令牌对应用户已不存在：按匿名处理，
                        // 需登录的接口由 SecurityConfig 返回 401，公开接口（如 /api/sync/status）不受影响
                        userId = null;
                        SecurityContextHolder.clearContext();
                    } else if (Boolean.TRUE.equals(user.getBanned())) {
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json;charset=UTF-8");
                        response.getOutputStream().write(
                                "{\"code\":403,\"message\":\"账号已被封禁，如有疑问请联系管理员\",\"data\":null}"
                                        .getBytes(StandardCharsets.UTF_8));
                        return;
                    }
                    authorities.add(new SimpleGrantedAuthority(AuthScopes.READ));
                    authorities.add(new SimpleGrantedAuthority(AuthScopes.WRITE));
                    authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
                } catch (Exception ignored) {
                    // 无效 token 视为匿名，由 SecurityConfig 拦截
                }
            }
            if (userId != null) {
                var authentication = new UsernamePasswordAuthenticationToken(userId, null, authorities);
                if (pat != null) authentication.setDetails(pat);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean isToolPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && path.startsWith(context)) {
            path = path.substring(context.length());
        }
        return "/mcp".equals(path) || "/mcp/sse".equals(path) || path.startsWith("/api/tools/");
    }
}
