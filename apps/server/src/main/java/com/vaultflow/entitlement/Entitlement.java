package com.vaultflow.entitlement;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 当前用户生效权益（过期自动降级为 FREE）。 */
@Data
public class Entitlement {
    public static final String FREE = "FREE";
    public static final String PRO = "PRO";
    public static final String CLOUD = "CLOUD";

    private String planType = FREE;
    private LocalDateTime expireAt;
    /** 权益配额：最大可绑定桌面端数量 */
    private int quota = 3;
    private boolean paid;

    public static Entitlement free() {
        Entitlement e = new Entitlement();
        e.setPlanType(FREE);
        e.setPaid(false);
        e.setQuota(3);
        return e;
    }

    public static Entitlement of(String planType, LocalDateTime expireAt, Integer quota) {
        Entitlement e = new Entitlement();
        String normalized = planType == null || planType.isBlank() ? FREE : planType.trim().toUpperCase(java.util.Locale.ROOT);
        boolean expired = expireAt != null && expireAt.isBefore(LocalDateTime.now());
        if (!List.of(PRO, CLOUD).contains(normalized) || expired) {
            return free();
        }
        e.setPlanType(normalized);
        e.setExpireAt(expireAt);
        e.setQuota(quota == null || quota < 1 ? 3 : quota);
        e.setPaid(true);
        return e;
    }
}
