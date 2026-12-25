package com.vaultflow.license;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

public class LicenseDto {

    @Data
    public static class KeyView {
        private String id;
        private String codeHint;
        private String planType;
        private Integer durationDays;
        private Integer quota;
        private String batch;
        private String status;
        private String activatedBy;
        private LocalDateTime activatedAt;
        private LocalDateTime expiresAt;
        private LocalDateTime createdAt;
    }

    @Data
    public static class KeyBatchReq {
        private int count = 1;
        private String planType = "PRO";
        private int durationDays = 365;
        private Integer quota = 3;
        private String batch;
    }

    @Data
    public static class KeyImportReq {
        private List<String> codes;
        private String planType = "PRO";
        private int durationDays = 365;
        private Integer quota = 3;
        private String batch;
    }

    @Data
    public static class KeyBatchResp {
        private List<KeyView> keys;
        /** 明文兑换码，仅在生成/导入时返回一次，服务端只保存 SHA-256 摘要 */
        private List<String> codes;
    }

    @Data
    public static class ClaimReq {
        private String email;
        private String nickname;
        private String scene;
        private String primaryClient;
        private String batchCode;
    }

    @Data
    public static class ClaimResp {
        /** 明文兑换码，仅领码时返回；服务端仅保存 SHA-256 摘要与 AES-GCM 密文 */
        private String key;
        private String claimId;
        private String batchCode;
        private String planCode;
        private int durationDays;
        private LocalDateTime expiresAt;
        private boolean idempotent;
    }

    @Data
    public static class ActivateReq {
        private String key;
        private String deviceFingerprint;
        private String deviceName;
    }

    @Data
    public static class HeartbeatReq {
        private String deviceFingerprint;
        private String deviceName;
    }

    @Data
    public static class DeviceView {
        private String id;
        private String deviceName;
        private String deviceFingerprint;
        private LocalDateTime lastSeenAt;
        private LocalDateTime createdAt;
        private boolean current;
    }

    @Data
    public static class StatusView {
        private String planType;
        private String planCode;
        private LocalDateTime expireAt;
        private Integer quota;
        private boolean active;
        /** RSA 签名的本地激活凭证，断网 30 天内可离线使用 */
        private String credential;
        private int offlineGraceDays = 30;
        private List<DeviceView> devices;
        private boolean admin;
    }
}
