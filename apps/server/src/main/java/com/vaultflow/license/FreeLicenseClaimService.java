package com.vaultflow.license;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.ai.CryptoService;
import com.vaultflow.entitlement.Entitlement;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** 免费放量领码：按邮箱哈希 + 批次幂等下发 FREE-BASE / CLAUDE-TRIAL / FREE-PRO 兑换码。 */
@Service
public class FreeLicenseClaimService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> BATCHES = Set.of("FREE-BASE", "CLAUDE-TRIAL", "FREE-PRO");
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    private static final Pattern LABEL = Pattern.compile("^[A-Za-z0-9_\\-\\u4e00-\\u9fa5]{1,32}$");

    private final LicenseClaimMapper claimMapper;
    private final LicenseKeyMapper keyMapper;
    private final CryptoService crypto;

    public FreeLicenseClaimService(LicenseClaimMapper claimMapper, LicenseKeyMapper keyMapper, CryptoService crypto) {
        this.claimMapper = claimMapper;
        this.keyMapper = keyMapper;
        this.crypto = crypto;
    }

    @Transactional
    public LicenseDto.ClaimResp claim(LicenseDto.ClaimReq req) {
        String email = req.getEmail() == null ? "" : req.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email.length() > 128 || !EMAIL.matcher(email).matches()) {
            throw new LicenseException(400, "INVALID_EMAIL", "邮箱格式不合法");
        }
        String batch = req.getBatchCode() == null ? "" : req.getBatchCode().trim().toUpperCase(Locale.ROOT);
        if (!BATCHES.contains(batch)) {
            throw new LicenseException(400, "INVALID_BATCH_CODE", "批次码仅支持 FREE-BASE / CLAUDE-TRIAL / FREE-PRO");
        }
        String nickname = cleanLabel(req.getNickname(), true, "昵称");
        String scene = cleanLabel(req.getScene(), true, "使用场景");
        String primaryClient = cleanLabel(req.getPrimaryClient(), true, "主客户端");
        String emailHash = sha256(email);

        LicenseClaim existing = findClaim(emailHash, batch);
        if (existing != null) return toResp(existing, true);

        String planType = "FREE-BASE".equals(batch) ? Entitlement.FREE : Entitlement.PRO;
        int durationDays = switch (batch) {
            case "FREE-BASE" -> 3650;
            case "CLAUDE-TRIAL" -> 90;
            default -> 30;
        };
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(durationDays);
        String code;
        LicenseKey key;
        do {
            code = "VF-" + planType + "-" + segment() + "-" + segment() + "-" + segment();
            key = new LicenseKey();
            key.setId(UUID.randomUUID().toString());
            key.setCodeHash(sha256(code));
            key.setCodeHint(code.substring(0, 7) + "****" + code.substring(code.length() - 4));
            key.setPlanType(planType);
            key.setDurationDays(durationDays);
            key.setQuota(3);
            key.setBatch(batch);
            key.setStatus("UNUSED");
            key.setExpiresAt(expiresAt);
            key.setCreatedAt(now);
        } while (keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getCodeHash, key.getCodeHash())) > 0);
        keyMapper.insert(key);

        LicenseClaim claim = new LicenseClaim();
        claim.setId(UUID.randomUUID().toString());
        claim.setEmailHash(emailHash);
        claim.setNickname(nickname);
        claim.setScene(scene);
        claim.setPrimaryClient(primaryClient);
        claim.setBatchCode(batch);
        claim.setPlanCode(batch.replace('-', '_'));
        claim.setKeyId(key.getId());
        claim.setCodeCipher(crypto.encrypt(code));
        claim.setExpiresAt(expiresAt);
        claim.setCreatedAt(now);
        try {
            claimMapper.insert(claim);
        } catch (DuplicateKeyException e) {
            // 并发重复领码：唯一索引守住幂等，返回已下发的原码
            LicenseClaim winner = findClaim(emailHash, batch);
            if (winner != null) return toResp(winner, true);
            throw e;
        }
        return toResp(claim, false);
    }

    private LicenseClaim findClaim(String emailHash, String batch) {
        return claimMapper.selectOne(new LambdaQueryWrapper<LicenseClaim>()
                .eq(LicenseClaim::getEmailHash, emailHash)
                .eq(LicenseClaim::getBatchCode, batch)
                .last("LIMIT 1"));
    }

    private LicenseDto.ClaimResp toResp(LicenseClaim claim, boolean idempotent) {
        String code = crypto.decrypt(claim.getCodeCipher());
        if (code == null) throw new LicenseException(500, "CLAIM_DECRYPT_FAILED", "领码记录解密失败，请检查加密主密钥配置");
        LicenseDto.ClaimResp resp = new LicenseDto.ClaimResp();
        resp.setKey(code);
        resp.setClaimId(claim.getId());
        resp.setBatchCode(claim.getBatchCode());
        resp.setPlanCode(claim.getPlanCode());
        resp.setDurationDays("FREE-BASE".equals(claim.getBatchCode()) ? 3650
                : ("CLAUDE-TRIAL".equals(claim.getBatchCode()) ? 90 : 30));
        resp.setExpiresAt(claim.getExpiresAt());
        resp.setIdempotent(idempotent);
        return resp;
    }

    private static String cleanLabel(String raw, boolean optional, String field) {
        if (raw == null || raw.isBlank()) {
            if (optional) return null;
            throw new LicenseException(400, "INVALID_SURVEY_FIELD", field + "不能为空");
        }
        String value = raw.trim();
        if (!LABEL.matcher(value).matches()) {
            throw new LicenseException(400, "INVALID_SURVEY_FIELD",
                    field + "只能填中英文、数字、下划线或连字符（最多 32 字，不要空格或标点）");
        }
        return value;
    }

    private static String segment() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    public static String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
