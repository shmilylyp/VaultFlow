package com.vaultflow.ai.metering;

/** AI 额度用尽：HTTP 402，前端据此引导购买加油包或切换 BYOK。 */
public class AiQuotaException extends RuntimeException {
    public AiQuotaException(String message) {
        super(message);
    }
}
