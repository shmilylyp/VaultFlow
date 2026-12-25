package com.vaultflow.telemetry;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.license.LicenseException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** 脱敏遥测：严格字段白名单 + 枚举事件 + 长度/格式校验，超长文本与敏感字段一律拒绝。 */
@Service
public class TelemetryService {

    public static final Set<String> EVENTS = Set.of(
            "app_start", "license_activated", "sync_result", "clip_result", "publish_result", "mcp_call");
    private static final Set<String> PLATFORMS = Set.of("desktop", "miniprogram", "web-clipper", "h5");
    private static final Set<String> PLANS = Set.of("FREE_BASE", "CLAUDE_TRIAL", "FREE_PRO", "FREE", "PRO", "CLOUD");
    private static final Set<String> TOP_FIELDS = Set.of("events", "anonymousId");
    private static final Set<String> EVENT_FIELDS = Set.of(
            "event", "durationMs", "errorCode", "appVersion", "platform", "planCode");
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)(content|note|title|body|text|key|token|secret|email|password|attachment|file|snippet|query|prompt)");
    private static final Pattern ERROR_CODE = Pattern.compile("^[A-Z0-9_]{1,32}$");
    private static final Pattern VERSION = Pattern.compile("^[0-9A-Za-z.\\-]{1,32}$");
    private static final Pattern ANONYMOUS_ID = Pattern.compile("^[A-Za-z0-9\\-]{16,64}$");

    private final ObjectMapper mapper;
    private final TelemetryEventMapper eventMapper;
    private final SecureRandom random = new SecureRandom();

    public TelemetryService(ObjectMapper mapper, TelemetryEventMapper eventMapper) {
        this.mapper = mapper;
        this.eventMapper = eventMapper;
    }

    @Transactional
    public TelemetryDto.BatchResp batch(String userId, String raw) {
        if (raw == null || raw.length() > 32_000) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "遥测批次过大或为空");
        }
        JsonNode root;
        try {
            root = mapper.readTree(raw);
        } catch (Exception e) {
            throw new LicenseException(400, "INVALID_JSON", "请求体不是合法 JSON");
        }
        if (root == null || !root.isObject()) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "请求体必须为 JSON 对象");
        }
        checkFields(root, TOP_FIELDS);
        String anonymousId = text(root, "anonymousId", 64);
        if (anonymousId != null && !ANONYMOUS_ID.matcher(anonymousId).matches()) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "anonymousId 格式不合法");
        }
        JsonNode events = root.get("events");
        if (events == null || !events.isArray() || events.isEmpty() || events.size() > 50) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "每次最多上报 50 条遥测事件");
        }
        LocalDateTime now = LocalDateTime.now();
        List<TelemetryEvent> rows = new ArrayList<>();
        for (JsonNode node : events) {
            if (node == null || !node.isObject()) {
                throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "事件必须为 JSON 对象");
            }
            checkFields(node, EVENT_FIELDS);
            String event = text(node, "event", 32);
            if (event == null || !EVENTS.contains(event)) {
                throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", "不支持的遥测事件类型");
            }
            Integer durationMs = number(node, "durationMs");
            String errorCode = optionalPattern(node, "errorCode", ERROR_CODE, "错误码格式不合法");
            String appVersion = optionalPattern(node, "appVersion", VERSION, "版本号格式不合法");
            String platform = optionalEnum(node, "platform", PLATFORMS);
            String planCode = optionalEnum(node, "planCode", PLANS);
            TelemetryEvent entity = new TelemetryEvent();
            entity.setId(UUID.randomUUID().toString());
            entity.setUserId(userId);
            entity.setAnonymousId(anonymousId);
            entity.setEvent(event);
            entity.setDurationMs(durationMs);
            entity.setErrorCode(errorCode == null ? null : errorCode.toUpperCase(Locale.ROOT));
            entity.setAppVersion(appVersion);
            entity.setPlatform(platform);
            entity.setPlanCode(planCode);
            entity.setOccurredAt(now);
            entity.setCreatedAt(now);
            rows.add(entity);
        }
        for (TelemetryEvent row : rows) eventMapper.insert(row);
        // 90 天保留期：低频清理，避免每次上报都触发全表扫描
        if (random.nextInt(50) == 0) {
            eventMapper.delete(new LambdaQueryWrapper<TelemetryEvent>()
                    .lt(TelemetryEvent::getCreatedAt, now.minusDays(90)));
        }
        TelemetryDto.BatchResp resp = new TelemetryDto.BatchResp();
        resp.setAccepted(rows.size());
        return resp;
    }

    private static void checkFields(JsonNode node, Set<String> allowed) {
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String field = names.next();
            if (SENSITIVE.matcher(field).find()) {
                throw new LicenseException(400, "SENSITIVE_FIELD_REJECTED", "遥测禁止上报敏感或自由文本字段: " + field);
            }
            if (!allowed.contains(field)) {
                throw new LicenseException(400, "UNKNOWN_FIELD_REJECTED", "遥测包含非白名单字段: " + field);
            }
        }
    }

    private static String text(JsonNode node, String field, int maxLength) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual() || value.asText().length() > maxLength) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", field + " 缺失或超长");
        }
        return value.asText().trim();
    }

    private static Integer number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return 0;
        if (!value.isInt() || value.asInt() < 0 || value.asInt() > 600_000) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", field + " 需为 0~600000 的整数");
        }
        return value.asInt();
    }

    private static String optionalPattern(JsonNode node, String field, Pattern pattern, String message) {
        String value = text(node, field, 32);
        if (value == null || value.isEmpty()) return null;
        if (!pattern.matcher(value).matches()) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", message);
        }
        return value;
    }

    private static String optionalEnum(JsonNode node, String field, Set<String> allowed) {
        String value = text(node, field, 32);
        if (value == null || value.isEmpty()) return null;
        String upper = value.toUpperCase(Locale.ROOT);
        if (!allowed.contains(upper) && !allowed.contains(value)) {
            throw new LicenseException(400, "INVALID_TELEMETRY_EVENT", field + " 不在允许枚举内");
        }
        return allowed.contains(value) ? value : upper;
    }
}
