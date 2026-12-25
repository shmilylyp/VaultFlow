package com.vaultflow.token;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 外部 AI 工具个人访问令牌（PAT）管理：SHA-256 摘要落库，明文只返回一次。 */
@Service
public class AccessTokenService {

    public static final String PREFIX = "vf_pat_";
    private static final Set<String> ALLOWED_CLIENTS = Set.of(
            "workbuddy", "doubao", "qwen", "cursor", "claude", "custom");
    private static final Set<String> ALLOWED_SCOPES = Set.of("read", "write", "knowledge_ask");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccessTokenMapper mapper;

    public AccessTokenService(AccessTokenMapper mapper) {
        this.mapper = mapper;
    }

    /** 创建令牌；返回含明文 token 的响应。 */
    public AccessTokenDto.CreateResp create(String userId, AccessTokenDto.CreateReq req) {
        if (req == null || req.getName() == null || req.getName().isBlank()) {
            throw new IllegalArgumentException("令牌名称不能为空");
        }
        String client = req.getClient() == null || req.getClient().isBlank()
                ? "custom" : req.getClient().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_CLIENTS.contains(client)) {
            throw new IllegalArgumentException("不支持的客户端标识: " + client);
        }
        List<String> scopes = req.getScopes() == null || req.getScopes().isEmpty()
                ? List.of("read") : req.getScopes().stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).distinct().toList();
        if (!ALLOWED_SCOPES.containsAll(scopes)) {
            throw new IllegalArgumentException("仅支持 read / write / knowledge_ask 权限");
        }
        // write / knowledge_ask 隐含 read，避免只授单项时无法检索
        if (scopes.contains("write") && !scopes.contains("read")) {
            scopes = new java.util.ArrayList<>(scopes);
            ((java.util.List<String>) scopes).add("read");
        }
        if (scopes.contains("knowledge_ask") && !scopes.contains("read")) {
            scopes = new java.util.ArrayList<>(scopes);
            ((java.util.List<String>) scopes).add("read");
        }
        int days = req.getExpiresInDays() == null ? 0 : req.getExpiresInDays();
        if (days < 0 || days > 3650) throw new IllegalArgumentException("令牌有效期需在 0~3650 天之间");
        String folderScope = req.getFolderScope() == null || req.getFolderScope().isBlank()
                ? null : req.getFolderScope().trim().substring(0, Math.min(64, req.getFolderScope().trim().length()));

        byte[] rawBytes = new byte[32];
        RANDOM.nextBytes(rawBytes);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);
        AccessToken entity = new AccessToken();
        entity.setId(UUID.randomUUID().toString());
        entity.setUserId(userId);
        entity.setName(req.getName().trim().substring(0, Math.min(64, req.getName().trim().length())));
        entity.setClient(client);
        entity.setTokenHash(sha256(token));
        entity.setPrefix(token.substring(0, Math.min(14, token.length())));
        entity.setScopes(String.join(",", scopes));
        entity.setExpiresAt(days > 0 ? LocalDateTime.now().plusDays(days) : null);
        entity.setFolderScope(folderScope);
        entity.setCreatedAt(LocalDateTime.now());
        mapper.insert(entity);

        AccessTokenDto.CreateResp resp = toView(entity, AccessTokenDto.CreateResp::new);
        resp.setToken(token);
        return resp;
    }

    /** 列出当前用户令牌（不含摘要、不含明文）。 */
    public List<AccessTokenDto.View> list(String userId) {
        return mapper.selectList(new LambdaQueryWrapper<AccessToken>()
                        .eq(AccessToken::getUserId, userId)
                        .isNull(AccessToken::getRevokedAt)
                        .orderByDesc(AccessToken::getCreatedAt))
                .stream().map(e -> toView(e, AccessTokenDto.View::new)).toList();
    }

    /** 撤销令牌（软删除，不可逆）。 */
    public void revoke(String userId, String id) {
        AccessToken entity = mapper.selectOne(new LambdaQueryWrapper<AccessToken>()
                .eq(AccessToken::getId, id)
                .eq(AccessToken::getUserId, userId)
                .isNull(AccessToken::getRevokedAt));
        if (entity == null) throw new IllegalArgumentException("令牌不存在或已撤销");
        entity.setRevokedAt(LocalDateTime.now());
        mapper.updateById(entity);
    }

    /** 校验 PAT 明文；无效或已撤销返回 null。 */
    public AccessToken verify(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(PREFIX)) return null;
        AccessToken entity = mapper.selectOne(new LambdaQueryWrapper<AccessToken>()
                .eq(AccessToken::getTokenHash, sha256(rawToken))
                .isNull(AccessToken::getRevokedAt));
        if (entity == null) return null;
        if (entity.getExpiresAt() != null && entity.getExpiresAt().isBefore(LocalDateTime.now())) return null;
        // 节流更新最后使用时间，避免每次工具调用都写库
        LocalDateTime now = LocalDateTime.now();
        if (entity.getLastUsedAt() == null
                || Duration.between(entity.getLastUsedAt(), now).getSeconds() >= 60) {
            entity.setLastUsedAt(now);
            mapper.updateById(entity);
        }
        return entity;
    }

    private static <T extends AccessTokenDto.View> T toView(AccessToken entity, java.util.function.Supplier<T> supplier) {
        T view = supplier.get();
        view.setId(entity.getId());
        view.setName(entity.getName());
        view.setClient(entity.getClient());
        view.setPrefix(entity.getPrefix());
        view.setScopes(entity.getScopes() == null ? List.of() : List.of(entity.getScopes().split(",")));
        view.setExpiresAt(entity.getExpiresAt());
        view.setFolderScope(entity.getFolderScope());
        view.setLastUsedAt(entity.getLastUsedAt());
        view.setCreatedAt(entity.getCreatedAt());
        view.setRevokedAt(entity.getRevokedAt());
        return view;
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
