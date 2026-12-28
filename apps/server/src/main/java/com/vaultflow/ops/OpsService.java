package com.vaultflow.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.agent.ApiCallLog;
import com.vaultflow.agent.ApiCallLogMapper;
import com.vaultflow.ai.metering.DailyUsage;
import com.vaultflow.ai.metering.DailyUsageMapper;
import com.vaultflow.diagnostics.DiagnosticLog;
import com.vaultflow.diagnostics.DiagnosticLogMapper;
import com.vaultflow.entitlement.EntitlementException;
import com.vaultflow.entity.User;
import com.vaultflow.license.LicenseDevice;
import com.vaultflow.license.LicenseDeviceMapper;
import com.vaultflow.license.LicenseKey;
import com.vaultflow.license.LicenseKeyMapper;
import com.vaultflow.license.LicenseKeyService;
import com.vaultflow.mapper.UserMapper;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 轻量管理后台 Ops Dashboard：仅 APP_ADMIN_EMAILS 中的管理员可访问。 */
@Service
public class OpsService {

    private final UserMapper userMapper;
    private final LicenseKeyMapper keyMapper;
    private final LicenseDeviceMapper deviceMapper;
    private final ApiCallLogMapper callLogMapper;
    private final DailyUsageMapper usageMapper;
    private final DiagnosticLogMapper diagnosticMapper;
    private final LicenseKeyService licenseKeys;

    public OpsService(UserMapper userMapper, LicenseKeyMapper keyMapper, LicenseDeviceMapper deviceMapper,
                      ApiCallLogMapper callLogMapper, DailyUsageMapper usageMapper,
                      DiagnosticLogMapper diagnosticMapper, LicenseKeyService licenseKeys) {
        this.userMapper = userMapper;
        this.keyMapper = keyMapper;
        this.deviceMapper = deviceMapper;
        this.callLogMapper = callLogMapper;
        this.usageMapper = usageMapper;
        this.diagnosticMapper = diagnosticMapper;
        this.licenseKeys = licenseKeys;
    }

    @Data
    public static class Overview {
        private long totalUsers;
        private long bannedUsers;
        private long activeDevices;
        private long activatedLicenses;
        private long unusedLicenses;
        private long aiCallsToday;
        private long aiTokensToday;
        private long aiFailures24h;
        private long diagnosticAlerts24h;
        private long paidOrders;
        private List<UsageRank> topAiUsers = new ArrayList<>();
        private List<AlertItem> alerts = new ArrayList<>();
    }

    @Data
    public static class UsageRank {
        private String userId;
        private String username;
        private String email;
        private String planType;
        private long tokens;
        private long ocrPages;
        private long asrSeconds;
    }

    @Data
    public static class AlertItem {
        private String type;
        private String source;
        private String message;
        private int count;
        private LocalDateTime lastSeenAt;
    }

    @Data
    public static class UserView {
        private String id;
        private String username;
        private String email;
        private String planType;
        private LocalDateTime expireAt;
        private Integer quota;
        private Long quotaUsed;
        private Long quotaTotal;
        private long devices;
        private long tokens30d;
        private boolean banned;
        private LocalDateTime createdAt;
    }

    @Data
    public static class LicenseEvent {
        private String type;
        private String codeHint;
        private String planType;
        private String userId;
        private String deviceName;
        private String deviceFingerprint;
        private LocalDateTime at;
    }

    public Overview overview() {
        LocalDateTime since24h = LocalDateTime.now().minusHours(24);
        String today = LocalDate.now().toString();
        Overview view = new Overview();
        List<User> users = userMapper.selectList(null);
        view.setTotalUsers(users.size());
        view.setBannedUsers(users.stream().filter(u -> Boolean.TRUE.equals(u.getBanned())).count());
        view.setActiveDevices(deviceMapper.selectCount(new LambdaQueryWrapper<LicenseDevice>()
                .ge(LicenseDevice::getLastSeenAt, LocalDateTime.now().minusDays(30))));
        view.setActivatedLicenses(keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getStatus, "ACTIVATED")));
        view.setUnusedLicenses(keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getStatus, "UNUSED")));

        List<ApiCallLog> calls = callLogMapper.selectList(new LambdaQueryWrapper<ApiCallLog>()
                .ge(ApiCallLog::getCreatedAt, since24h));
        view.setAiCallsToday(calls.size());
        view.setAiTokensToday(calls.stream().mapToLong(c -> nvl(c.getTokensIn()) + nvl(c.getTokensOut())).sum());
        view.setAiFailures24h(calls.stream().filter(c -> !Boolean.TRUE.equals(c.getSuccess())).count());
        view.setDiagnosticAlerts24h(diagnosticMapper.selectCount(new LambdaQueryWrapper<DiagnosticLog>()
                .ge(DiagnosticLog::getCreatedAt, since24h)));

        Map<String, Long> failureGroups = new LinkedHashMap<>();
        for (ApiCallLog call : calls) {
            if (Boolean.TRUE.equals(call.getSuccess())) continue;
            String key = call.getCapability() + " / " + (call.getModel() == null ? "unknown" : call.getModel());
            failureGroups.merge(key, 1L, Long::sum);
        }
        for (var entry : failureGroups.entrySet()) {
            AlertItem item = new AlertItem();
            item.setType("AI 调用失败");
            item.setSource(entry.getKey());
            item.setMessage("近 24 小时调用异常，请检查模型配置或上游服务");
            item.setCount(entry.getValue().intValue());
            view.getAlerts().add(item);
        }
        List<DiagnosticLog> diags = diagnosticMapper.selectList(new LambdaQueryWrapper<DiagnosticLog>()
                .ge(DiagnosticLog::getCreatedAt, since24h).orderByDesc(DiagnosticLog::getCreatedAt).last("LIMIT 20"));
        for (DiagnosticLog diag : diags) {
            AlertItem item = new AlertItem();
            item.setType("客户端诊断");
            item.setSource(diag.getChannel() + " / " + diag.getAppVersion());
            item.setMessage(diag.getMessage());
            item.setCount(1);
            item.setLastSeenAt(diag.getCreatedAt());
            view.getAlerts().add(item);
        }
        view.setAlerts(view.getAlerts().stream().sorted(Comparator.comparing(AlertItem::getLastSeenAt,
                Comparator.nullsLast(Comparator.reverseOrder()))).limit(20).toList());
        view.setTopAiUsers(topAiUsers(10));
        return view;
    }

    public List<UsageRank> topAiUsers(int limit) {
        String month = LocalDate.now().toString().substring(0, 7);
        List<DailyUsage> rows = usageMapper.selectList(new LambdaQueryWrapper<DailyUsage>()
                .likeRight(DailyUsage::getStatDate, month));
        Map<String, UsageRank> ranks = new LinkedHashMap<>();
        for (DailyUsage row : rows) {
            UsageRank rank = ranks.computeIfAbsent(row.getUserId(), id -> {
                UsageRank r = new UsageRank();
                r.setUserId(id);
                User u = userMapper.selectById(id);
                if (u != null) {
                    r.setUsername(u.getUsername());
                    r.setEmail(u.getEmail());
                    r.setPlanType(u.getPlanType());
                }
                return r;
            });
            rank.setTokens(rank.getTokens() + nvl(row.getTokensIn()) + nvl(row.getTokensOut()));
            rank.setOcrPages(rank.getOcrPages() + nvlInt(row.getOcrPages()));
            rank.setAsrSeconds(rank.getAsrSeconds() + nvlInt(row.getAsrSeconds()));
        }
        return ranks.values().stream()
                .sorted(Comparator.comparingLong(UsageRank::getTokens).reversed())
                .limit(Math.max(1, Math.min(limit, 50))).toList();
    }

    public List<UserView> users(String keyword) {
        LambdaQueryWrapper<User> query = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            query.and(w -> w.like(User::getUsername, k).or().like(User::getEmail, k).or().like(User::getId, k));
        }
        query.orderByDesc(User::getCreatedAt).last("LIMIT 200");
        String month = LocalDate.now().toString().substring(0, 7);
        Map<String, Long> tokens = new LinkedHashMap<>();
        for (DailyUsage row : usageMapper.selectList(new LambdaQueryWrapper<DailyUsage>()
                .likeRight(DailyUsage::getStatDate, month))) {
            tokens.merge(row.getUserId(), nvl(row.getTokensIn()) + nvl(row.getTokensOut()), Long::sum);
        }
        List<UserView> result = new ArrayList<>();
        for (User u : userMapper.selectList(query)) {
            UserView view = new UserView();
            view.setId(u.getId());
            view.setUsername(u.getUsername());
            view.setEmail(u.getEmail());
            view.setPlanType(u.getPlanType());
            view.setExpireAt(u.getExpireAt());
            view.setQuota(u.getQuota());
            view.setQuotaUsed(u.getQuotaUsed());
            view.setQuotaTotal(u.getQuotaTotal());
            view.setBanned(Boolean.TRUE.equals(u.getBanned()));
            view.setCreatedAt(u.getCreatedAt());
            view.setDevices(deviceMapper.selectCount(new LambdaQueryWrapper<LicenseDevice>()
                    .eq(LicenseDevice::getUserId, u.getId())));
            view.setTokens30d(tokens.getOrDefault(u.getId(), 0L));
            result.add(view);
        }
        return result;
    }

    public void setBan(String adminId, String targetId, boolean banned) {
        requireAdmin(adminId);
        if (adminId.equals(targetId)) throw new IllegalArgumentException("不能封禁当前管理员账号");
        User user = userMapper.selectById(targetId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        user.setBanned(banned);
        userMapper.updateById(user);
    }

    public List<LicenseEvent> licenseEvents() {
        List<LicenseEvent> events = new ArrayList<>();
        for (LicenseKey key : keyMapper.selectList(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getStatus, "ACTIVATED")
                .orderByDesc(LicenseKey::getActivatedAt).last("LIMIT 100"))) {
            LicenseEvent e = new LicenseEvent();
            e.setType("兑换码激活");
            e.setCodeHint(key.getCodeHint());
            e.setPlanType(key.getPlanType());
            e.setUserId(key.getActivatedBy());
            e.setAt(key.getActivatedAt());
            events.add(e);
        }
        for (LicenseDevice device : deviceMapper.selectList(new LambdaQueryWrapper<LicenseDevice>()
                .orderByDesc(LicenseDevice::getLastSeenAt).last("LIMIT 100"))) {
            LicenseEvent e = new LicenseEvent();
            e.setType("设备绑定/活跃");
            e.setUserId(device.getUserId());
            e.setDeviceName(device.getDeviceName());
            e.setDeviceFingerprint(device.getDeviceFingerprint() == null ? ""
                    : device.getDeviceFingerprint().substring(0, Math.min(12, device.getDeviceFingerprint().length())) + "…");
            e.setAt(device.getLastSeenAt());
            events.add(e);
        }
        events.sort(Comparator.comparing(LicenseEvent::getAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return events.stream().limit(100).toList();
    }

    public void requireAdmin(String userId) {
        if (!licenseKeys.isAdmin(userId)) {
            throw new EntitlementException("仅管理员可访问管理后台（需配置 APP_ADMIN_EMAILS）");
        }
    }

    private static long nvl(Number v) { return v == null ? 0L : v.longValue(); }
    private static int nvlInt(Number v) { return v == null ? 0 : v.intValue(); }
}
