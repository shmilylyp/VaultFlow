package com.vaultflow.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** 统一权限判定：JWT 拥有 read + write 全部权限，PAT 按创建时 scopes 限制。 */
public final class AuthScopes {

    public static final String READ = "SCOPE_read";
    public static final String WRITE = "SCOPE_write";

    private AuthScopes() {}

    public static boolean has(String scope) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(scope::equals);
    }

    public static boolean canRead() {
        return has(READ);
    }

    public static boolean canWrite() {
        return has(WRITE);
    }
}
