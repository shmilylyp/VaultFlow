package com.vaultflow.license;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entitlement.Entitlement;
import com.vaultflow.entitlement.EntitlementException;
import com.vaultflow.entitlement.EntitlementService;
import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 兑换码批量生成/导入、激活、设备绑定与签名凭证签发。 */
@Service
public class LicenseKeyService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Set<String> PLANS = Set.of(Entitlement.PRO, Entitlement.CLOUD);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final LicenseKeyMapper keyMapper;
    private final LicenseDeviceMapper deviceMapper;
    private final UserMapper userMapper;
    private final LicenseSigningService signing;
    private final Set<String> adminEmails;
    private final EntitlementService entitlementService;

    public LicenseKeyService(LicenseKeyMapper keyMapper, LicenseDeviceMapper deviceMapper,
                             UserMapper userMapper, LicenseSigningService signing,
                             EntitlementService entitlementService,
                             @Value("${app.admin.emails:}") String adminEmails) {
        this.keyMapper = keyMapper;
        this.deviceMapper = deviceMapper;
        this.userMapper = userMapper;
        this.signing = signing;
        this.entitlementService = entitlementService;
        Set<String> parsed = new HashSet<>();
        if (adminEmails != null) {
            for (String email : adminEmails.split(",")) {
                String clean = email.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty()) parsed.add(clean);
            }
        }
        this.adminEmails = parsed;
    }

    public boolean isAdmin(String userId) {
        if (userId == null || userId.isBlank() || adminEmails.isEmpty()) return false;
        User user = userMapper.selectById(userId);
        return user != null && user.getEmail() != null && adminEmails.contains(user.getEmail().trim().toLowerCase(Locale.ROOT));
    }

    private void requireAdmin(String userId) {
        if (!isAdmin(userId)) throw new EntitlementException("仅管理员可批量生成或导入兑换码（需配置 APP_ADMIN_EMAILS）");
    }

    @Transactional
    public LicenseDto.KeyBatchResp generateBatch(String userId, LicenseDto.KeyBatchReq req) {
        requireAdmin(userId);
        int count = req.getCount();
        if (count < 1 || count > 500) throw new IllegalArgumentException("单次生成数量需在 1~500 之间");
        String plan = normalizePlan(req.getPlanType());
        int duration = normalizeDuration(req.getDurationDays());
        int quota = normalizeQuota(req.getQuota());
        String batch = normalizeBatch(req.getBatch(), plan);
        List<LicenseDto.KeyView> views = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String code;
            LicenseKey entity;
            do {
                code = "VF-" + plan + "-" + segment() + "-" + segment() + "-" + segment();
                entity = buildKey(code, plan, duration, quota, batch);
            } while (keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                    .eq(LicenseKey::getCodeHash, entity.getCodeHash())) > 0);
            keyMapper.insert(entity);
            codes.add(code);
            views.add(toView(entity));
        }
        LicenseDto.KeyBatchResp resp = new LicenseDto.KeyBatchResp();
        resp.setKeys(views);
        resp.setCodes(codes);
        return resp;
    }

    @Transactional
    public LicenseDto.KeyBatchResp importCodes(String userId, LicenseDto.KeyImportReq req) {
        requireAdmin(userId);
        List<String> raw = req.getCodes();
        if (raw == null || raw.isEmpty() || raw.size() > 500) throw new IllegalArgumentException("导入数量需在 1~500 之间");
        String plan = normalizePlan(req.getPlanType());
        int duration = normalizeDuration(req.getDurationDays());
        int quota = normalizeQuota(req.getQuota());
        String batch = normalizeBatch(req.getBatch(), plan);
        List<LicenseDto.KeyView> views = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String item : raw) {
            if (item == null || item.trim().length() < 8 || item.trim().length() > 96) continue;
            String code = item.trim().toUpperCase(Locale.ROOT);
            if (!seen.add(code)) continue;
            LicenseKey entity = buildKey(code, plan, duration, quota, batch);
            if (keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                    .eq(LicenseKey::getCodeHash, entity.getCodeHash())) > 0) continue;
            keyMapper.insert(entity);
            codes.add(code);
            views.add(toView(entity));
        }
        LicenseDto.KeyBatchResp resp = new LicenseDto.KeyBatchResp();
        resp.setKeys(views);
        resp.setCodes(codes);
        return resp;
    }

    public List<LicenseDto.KeyView> listKeys(String userId, String status) {
        requireAdmin(userId);
        LambdaQueryWrapper<LicenseKey> query = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) query.eq(LicenseKey::getStatus, status.trim().toUpperCase(Locale.ROOT));
        query.orderByDesc(LicenseKey::getCreatedAt).last("LIMIT 500");
        List<LicenseKey> keys = keyMapper.selectList(query);
        return keys.stream().map(k -> toView(k)).toList();
    }

    @Transactional
    public void revokeKey(String userId, String keyId) {
        requireAdmin(userId);
        LicenseKey key = keyMapper.selectById(keyId);
        if (key == null) throw new IllegalArgumentException("兑换码不存在");
        key.setStatus("REVOKED");
        keyMapper.updateById(key);
    }

    @Transactional
    public LicenseDto.StatusView activate(String userId, LicenseDto.ActivateReq req) {
        String code = req.getKey() == null ? "" : req.getKey().trim().toUpperCase(Locale.ROOT);
        if (code.length() < 8) throw new LicenseException(400, "INVALID_LICENSE_KEY", "请输入有效的 License Key");
        String fingerprint = normalizeFingerprint(req.getDeviceFingerprint());
        String deviceName = req.getDeviceName() == null || req.getDeviceName().isBlank()
                ? "桌面端" : req.getDeviceName().trim().substring(0, Math.min(128, req.getDeviceName().trim().length()));

        LicenseKey key = keyMapper.selectOne(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getCodeHash, sha256(code)));
        if (key == null) throw new LicenseException(400, "INVALID_LICENSE_KEY", "License Key 无效");
        if ("REVOKED".equals(key.getStatus())) throw new LicenseException(400, "LICENSE_REVOKED", "该 License Key 已撤销");
        if ("USED".equals(key.getStatus()) && !userId.equals(key.getActivatedBy())) {
            throw new LicenseException(400, "LICENSE_OWNED_BY_OTHER", "该 License Key 已被其他账号激活");
        }
        if (key.getExpiresAt() != null && key.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new LicenseException(400, "LICENSE_EXPIRED", "该 License Key 已过期，请重新领取体验码");
        }

        User user = userMapper.selectById(userId);
        if (user == null) throw new LicenseException(400, "USER_NOT_FOUND", "用户不存在");
        List<LicenseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<LicenseDevice>()
                .eq(LicenseDevice::getUserId, userId));
        int quota = key.getQuota() == null || key.getQuota() < 1 ? 3 : key.getQuota();
        boolean known = devices.stream().anyMatch(d -> fingerprint.equals(d.getDeviceFingerprint()));
        if (!known && devices.size() >= quota) {
            throw new LicenseException(403, "DEVICE_LIMIT_EXCEEDED", "已绑定 " + devices.size() + " 台设备（上限 " + quota
                    + " 台），请先在「权益与许可」解绑旧设备后重新激活。");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime base = Entitlement.of(user.getPlanType(), user.getExpireAt(), user.getQuota()).isPaid()
                && user.getExpireAt() != null && user.getExpireAt().isAfter(now)
                ? user.getExpireAt() : now;
        LocalDateTime expireAt = base.plusDays(key.getDurationDays() == null ? 365 : key.getDurationDays());
        user.setPlanType(key.getPlanType());
        user.setPlan(key.getPlanType());
        user.setExpireAt(expireAt);
        user.setQuota(quota);
        userMapper.updateById(user);

        key.setStatus("USED");
        key.setActivatedBy(userId);
        key.setActivatedAt(now);
        if (key.getExpiresAt() == null) key.setExpiresAt(expireAt.plusDays(365));
        keyMapper.updateById(key);

        upsertDevice(userId, key.getId(), fingerprint, deviceName, devices);
        return status(userId, fingerprint);
    }

    public LicenseDto.StatusView status(String userId, String currentFingerprint) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        Entitlement entitlement = Entitlement.of(user.getPlanType(), user.getExpireAt(), user.getQuota());
        List<LicenseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<LicenseDevice>()
                .eq(LicenseDevice::getUserId, userId)
                .orderByDesc(LicenseDevice::getLastSeenAt));
        List<LicenseDto.DeviceView> views = devices.stream().map(d -> {
            LicenseDto.DeviceView v = new LicenseDto.DeviceView();
            v.setId(d.getId());
            v.setDeviceName(d.getDeviceName());
            v.setDeviceFingerprint(d.getDeviceFingerprint());
            v.setLastSeenAt(d.getLastSeenAt());
            v.setCreatedAt(d.getCreatedAt());
            v.setCurrent(currentFingerprint != null && currentFingerprint.equals(d.getDeviceFingerprint()));
            return v;
        }).toList();
        LicenseDto.StatusView view = new LicenseDto.StatusView();
        view.setPlanType(entitlement.getPlanType());
        view.setPlanCode(entitlementService.planCode(userId));
        view.setExpireAt(entitlement.getExpireAt());
        view.setQuota(entitlement.getQuota());
        view.setActive(entitlement.isPaid());
        view.setDevices(views);
        view.setAdmin(isAdmin(userId));
        if (entitlement.isPaid()) {
            long exp = entitlement.getExpireAt() == null
                    ? System.currentTimeMillis() / 1000 + 3650L * 86400
                    : entitlement.getExpireAt().toEpochSecond(ZoneOffset.UTC);
            String dev = currentFingerprint != null && !currentFingerprint.isBlank()
                    ? currentFingerprint
                    : (devices.isEmpty() ? "" : devices.get(0).getDeviceFingerprint());
            view.setCredential(signing.sign(userId, entitlement.getPlanType(), exp, entitlement.getQuota(), dev));
        }
        return view;
    }

    @Transactional
    public LicenseDto.StatusView heartbeat(String userId, LicenseDto.HeartbeatReq req) {
        String fingerprint = normalizeFingerprint(req.getDeviceFingerprint());
        List<LicenseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<LicenseDevice>()
                .eq(LicenseDevice::getUserId, userId));
        User user = userMapper.selectById(userId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        Entitlement entitlement = Entitlement.of(user.getPlanType(), user.getExpireAt(), user.getQuota());
        if (entitlement.isPaid()) {
            upsertDevice(userId, null, fingerprint, req.getDeviceName(), devices);
        } else {
            devices.stream().filter(d -> fingerprint.equals(d.getDeviceFingerprint())).findFirst().ifPresent(d -> {
                d.setLastSeenAt(LocalDateTime.now());
                deviceMapper.updateById(d);
            });
        }
        return status(userId, fingerprint);
    }

    @Transactional
    public void unbindDevice(String userId, String deviceId) {
        LicenseDevice device = deviceMapper.selectById(deviceId);
        if (device == null || !userId.equals(device.getUserId())) throw new IllegalArgumentException("设备记录不存在");
        deviceMapper.deleteById(deviceId);
    }

    private void upsertDevice(String userId, String licenseId, String fingerprint, String name,
                              List<LicenseDevice> existing) {
        LicenseDevice match = existing.stream()
                .filter(d -> fingerprint.equals(d.getDeviceFingerprint())).findFirst().orElse(null);
        if (match != null) {
            match.setDeviceName(name);
            match.setLastSeenAt(LocalDateTime.now());
            if (licenseId != null) match.setLicenseId(licenseId);
            deviceMapper.updateById(match);
            return;
        }
        LicenseDevice device = new LicenseDevice();
        device.setId(UUID.randomUUID().toString());
        device.setUserId(userId);
        device.setLicenseId(licenseId);
        device.setDeviceFingerprint(fingerprint);
        device.setDeviceName(name);
        device.setLastSeenAt(LocalDateTime.now());
        device.setCreatedAt(LocalDateTime.now());
        deviceMapper.insert(device);
    }

    private LicenseKey buildKey(String code, String plan, int duration, int quota, String batch) {
        LicenseKey key = new LicenseKey();
        key.setId(UUID.randomUUID().toString());
        key.setCodeHash(sha256(code));
        key.setCodeHint(code.length() >= 10 ? code.substring(0, 7) + "****" + code.substring(code.length() - 4) : "****");
        key.setPlanType(plan);
        key.setDurationDays(duration);
        key.setQuota(quota);
        key.setBatch(batch);
        key.setStatus("UNUSED");
        key.setCreatedAt(LocalDateTime.now());
        return key;
    }

    private static LicenseDto.KeyView toView(LicenseKey key) {
        LicenseDto.KeyView view = new LicenseDto.KeyView();
        view.setId(key.getId());
        view.setCodeHint(key.getCodeHint());
        view.setPlanType(key.getPlanType());
        view.setDurationDays(key.getDurationDays());
        view.setQuota(key.getQuota());
        view.setBatch(key.getBatch());
        view.setStatus(key.getStatus());
        view.setActivatedBy(key.getActivatedBy());
        view.setActivatedAt(key.getActivatedAt());
        view.setExpiresAt(key.getExpiresAt());
        view.setCreatedAt(key.getCreatedAt());
        return view;
    }

    private static String segment() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private static String normalizePlan(String plan) {
        String value = plan == null || plan.isBlank() ? Entitlement.PRO : plan.trim().toUpperCase(Locale.ROOT);
        if (!PLANS.contains(value)) throw new IllegalArgumentException("planType 仅支持 PRO / CLOUD");
        return value;
    }

    private static int normalizeDuration(int days) {
        if (days < 1 || days > 3650) throw new IllegalArgumentException("有效期天数需在 1~3650 之间");
        return days;
    }

    private static int normalizeQuota(Integer quota) {
        int value = quota == null ? 3 : quota;
        if (value < 1 || value > 10) throw new IllegalArgumentException("设备配额需在 1~10 之间");
        return value;
    }

    private static String normalizeBatch(String batch, String plan) {
        String clean = batch == null || batch.isBlank() ? "MANUAL-" + java.time.LocalDate.now() : batch.trim();
        String combined = clean + "-" + plan;
        return combined.substring(0, Math.min(64, combined.length()));
    }

    /** 设备指纹由客户端生成并 SHA-256 摘要，服务端再校验格式避免脏数据。 */
    private static String normalizeFingerprint(String raw) {
        if (raw == null || !raw.matches("^[A-Fa-f0-9]{16,128}$")) {
            throw new LicenseException(400, "INVALID_DEVICE_FINGERPRINT", "设备指纹格式不合法（需为 16~128 位十六进制）");
        }
        return raw.toUpperCase(Locale.ROOT);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
