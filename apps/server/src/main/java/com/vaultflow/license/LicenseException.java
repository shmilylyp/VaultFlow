package com.vaultflow.license;

/** 领码/激活/遥测的明确业务错误码（HTTP 状态 + errorCode + 中文提示）。 */
public class LicenseException extends RuntimeException {
    private final int status;
    private final String errorCode;

    public LicenseException(int status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public int getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
