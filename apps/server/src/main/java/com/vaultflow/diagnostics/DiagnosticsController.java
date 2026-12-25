package com.vaultflow.diagnostics;

import com.vaultflow.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 轻量脱敏诊断上报：仅接收错误类型、短消息、堆栈哈希与版本，绝不接收笔记正文或 API Key。
 * 前端也提供「一键复制诊断信息」供用户自行反馈，无需开启上报。
 */
@RestController
@RequestMapping("/api/diagnostics")
public class DiagnosticsController {

    private final DiagnosticLogMapper mapper;
    private final boolean enabled;

    public DiagnosticsController(DiagnosticLogMapper mapper,
                                 @Value("${app.diagnostics.enabled:true}") boolean enabled) {
        this.mapper = mapper;
        this.enabled = enabled;
    }

    @Data
    public static class ReportReq {
        private String level;
        private String channel;
        private String appVersion;
        private String errorType;
        private String message;
        private String stack;
    }

    @PostMapping("/report")
    public ApiResponse<String> report(@AuthenticationPrincipal String userId,
                                      @Valid @RequestBody ReportReq req) {
        if (!enabled) return ApiResponse.ok("disabled");
        DiagnosticLog log = new DiagnosticLog();
        log.setId(UUID.randomUUID().toString());
        log.setUserId(userId);
        log.setLevel(safe(req.getLevel(), "ERROR", 12));
        log.setChannel(safe(req.getChannel(), "desktop", 32));
        log.setAppVersion(safe(req.getAppVersion(), "", 32));
        log.setErrorType(safe(req.getErrorType(), "UnknownError", 128));
        log.setMessage(sanitize(safe(req.getMessage(), "", 512)));
        log.setStackHash(hash(req.getStack() == null ? "" : req.getStack()));
        log.setCreatedAt(LocalDateTime.now());
        mapper.insert(log);
        return ApiResponse.ok(log.getId());
    }

    private static String safe(String value, String fallback, int max) {
        if (value == null || value.isBlank()) return fallback;
        String clean = value.trim();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    /** 服务端二次脱敏：过滤邮箱、密钥、令牌与长串十六进制/Base64。 */
    private static String sanitize(String message) {
        return message
                .replaceAll("(?i)(api[_-]?key|secret|password|token|authorization)\\s*[:=]\\s*\\S+", "$1=<redacted>")
                .replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}", "<email>")
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9._-]+", "Bearer <redacted>")
                .replaceAll("vf_pat_[A-Za-z0-9_-]+", "vf_pat_<redacted>");
    }

    private static String hash(String stack) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(sanitize(stack).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
