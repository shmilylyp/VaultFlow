package com.vaultflow.entitlement;

/** 权益不足：统一映射为 HTTP 403 / code 403，前端据此弹出升级引导。 */
public class EntitlementException extends RuntimeException {
    private final String errorCode;

    public EntitlementException(String message) {
        this("ENTITLEMENT_REQUIRED", message);
    }

    public EntitlementException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
