package com.vaultflow.security;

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
import java.util.ArrayList;
import java.util.List;

/**  Bearer 鉴权：JWT 用于账号 API；vf_pat_ 个人访问令牌仅限 MCP 与工具调用端点。 */
@Component
public class JwtFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final AccessTokenService tokenService;

    public JwtFilter(JwtUtil jwtUtil, AccessTokenService tokenService) {
        this.jwtUtil = jwtUtil;
        this.tokenService = tokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            String raw = auth.substring(7);
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            String userId = null;
            if (raw.startsWith(AccessTokenService.PREFIX)) {
                // PAT 只能访问工具端点，避免泄露后接管完整账号 API
                if (isToolPath(request)) {
                    AccessToken token = tokenService.verify(raw);
                    if (token != null) {
                        userId = token.getUserId();
                        authorities.add(new SimpleGrantedAuthority(AuthScopes.READ));
                        if (token.getScopes() != null && token.getScopes().contains("write")) {
                            authorities.add(new SimpleGrantedAuthority(AuthScopes.WRITE));
                        }
                    }
                }
            } else {
                try {
                    userId = jwtUtil.userId(raw);
                    authorities.add(new SimpleGrantedAuthority(AuthScopes.READ));
                    authorities.add(new SimpleGrantedAuthority(AuthScopes.WRITE));
                    authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
                } catch (Exception ignored) {
                    // 无效 token 视为匿名，由 SecurityConfig 拦截
                }
            }
            if (userId != null) {
                var authentication = new UsernamePasswordAuthenticationToken(userId, null, authorities);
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
        return "/mcp".equals(path) || path.startsWith("/api/tools/");
    }
}
