package com.vaultflow.billing;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 加油包与订阅包定义：价格单位分，quotaTokens 为支付成功后自动补充的官方托管 Token 额度。 */
public final class TopupPack {

    public record Pack(String code, String name, long amountCents, long quotaTokens,
                       String plan, int durationDays, String description) {}

    private static final Map<String, Pack> PACKS = new LinkedHashMap<>();
    static {
        PACKS.put("PACK_1M", new Pack("PACK_1M", "轻量加油包 · 100 万 Token", 1900, 1_000_000,
                null, 0, "官方托管 LLM / OCR / ASR 通用额度，永不过期"));
        PACKS.put("PACK_5M", new Pack("PACK_5M", "畅享加油包 · 500 万 Token", 6900, 5_000_000,
                null, 0, "适合重度知识库问答与批量 OCR"));
        PACKS.put("PRO_MONTH", new Pack("PRO_MONTH", "Pro 月卡 · 30 天", 3900, 500_000,
                "PRO", 30, "解锁多源同步与高级 MCP 工具，附赠 50 万 Token 并生成一张兑换码"));
    }

    private TopupPack() {}

    public static Pack get(String code) {
        return code == null ? null : PACKS.get(code.trim().toUpperCase(java.util.Locale.ROOT));
    }

    public static List<Pack> all() {
        return List.copyOf(PACKS.values());
    }
}
