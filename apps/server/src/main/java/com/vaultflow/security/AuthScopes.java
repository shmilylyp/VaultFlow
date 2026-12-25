package com.vaultflow.security;

import com.vaultflow.token.AccessToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** 统一权限判定：JWT 拥有全部权限，PAT 按创建时 scopes / 过期时间 / 目录范围限制。 */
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

    /** 细粒度 scope 判定：JWT 全通过；PAT 需显式包含该 scope（或 write 隐含）。 */
    public static boolean hasScope(String scope) {
        AccessToken token = currentToken();
        if (token == null) return true;
        if (token.getScopes() == null) return false;
        return token.getScopes().contains(scope) || ("knowledge_ask".equals(scope) && token.getScopes().contains("write"));
    }

    /** 当前 PAT 限定的笔记本 folderId；JWT 返回 null（不限）。 */
    public static String folderScope() {
        AccessToken token = currentToken();
        return token == null ? null : token.getFolderScope();
    }

    public static AccessToken currentToken() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getDetails() instanceof AccessToken token ? token : null;
    }

    public static boolean canRead() {
        return has(READ);
    }

    public static boolean canWrite() {
        return has(WRITE);
    }
}
