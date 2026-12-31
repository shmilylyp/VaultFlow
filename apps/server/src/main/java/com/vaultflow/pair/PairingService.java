package com.vaultflow.pair;

import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 配对码与配对令牌的内存台账。均为一次性凭据、有效期短，不落库：
 * 服务重启后桌面端重新生成即可（面板本来就有失效重生成流程）。
 */
@Service
public class PairingService {

    public static final int CODE_TTL_MINUTES = 10;
    public static final int TOKEN_TTL_MINUTES = 15;
    /** 单个短码最多允许 5 次领取尝试，防暴力枚举。 */
    private static final int MAX_CLAIM_ATTEMPTS = 5;

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public record PairingCode(String code, String userId, long expiresAt, boolean claimed) {}

    private record PairingToken(String token, String userId, long expiresAt) {}

    private final Map<String, PairingCode> codes = new ConcurrentHashMap<>();
    private final Map<String, PairingToken> tokens = new ConcurrentHashMap<>();
    private final Map<String, Integer> claimAttempts = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final UserMapper userMapper;

    public PairingService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /** 生成新短码并作废该用户旧码。 */
    public PairingCode createCode(String userId) {
        purgeExpired();
        codes.values().removeIf(c -> c.userId().equals(userId));
        String code = randomCode();
        long expiresAt = Instant.now().plusSeconds(CODE_TTL_MINUTES * 60L).toEpochMilli();
        PairingCode created = new PairingCode(code, userId, expiresAt, false);
        codes.put(code, created);
        return created;
    }

    public boolean isClaimed(String userId, String code) {
        PairingCode c = codes.get(normalize(code));
        return c != null && c.userId().equals(userId) && c.claimed() && c.expiresAt() > System.currentTimeMillis();
    }

    /** 校验短码并签发一次性配对令牌；成功即标记短码已被手机端接收。 */
    public synchronized String claim(String code) {
        purgeExpired();
        String normalized = normalize(code);
        PairingCode c = codes.get(normalized);
        if (c == null) throw new IllegalArgumentException("配对码不存在或已失效，请在电脑端重新生成");
        if (c.expiresAt() <= System.currentTimeMillis()) {
            codes.remove(normalized);
            throw new IllegalArgumentException("配对码已过期，请在电脑端重新生成");
        }
        if (c.claimed()) throw new IllegalArgumentException("该配对码已被使用，请在电脑端重新生成");
        int attempts = claimAttempts.merge(normalized, 1, Integer::sum);
        if (attempts > MAX_CLAIM_ATTEMPTS) {
            codes.remove(normalized);
            throw new IllegalArgumentException("尝试次数过多，配对码已作废，请在电脑端重新生成");
        }
        String token = randomToken();
        long expiresAt = Instant.now().plusSeconds(TOKEN_TTL_MINUTES * 60L).toEpochMilli();
        tokens.put(token, new PairingToken(token, c.userId(), expiresAt));
        codes.put(normalized, new PairingCode(normalized, c.userId(), c.expiresAt(), true));
        return token;
    }

    /** 用一次性令牌换取登录用户；令牌用后即焚。 */
    public User consumeToken(String token) {
        String normalized = token == null ? "" : token.trim();
        PairingToken t = tokens.remove(normalized);
        if (t == null) throw new IllegalArgumentException("配对令牌无效或已被使用");
        if (t.expiresAt() <= System.currentTimeMillis()) throw new IllegalArgumentException("配对令牌已过期，请重新配对");
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("id", t.userId()));
        if (user == null) throw new IllegalArgumentException("配对关联的账号不存在");
        return user;
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private String randomToken() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(48);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private String normalize(String code) {
        return code == null ? "" : code.trim().toUpperCase();
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        codes.values().removeIf(c -> c.expiresAt() <= now);
        tokens.values().removeIf(t -> t.expiresAt() <= now);
        claimAttempts.keySet().removeIf(k -> !codes.containsKey(k));
    }
}
