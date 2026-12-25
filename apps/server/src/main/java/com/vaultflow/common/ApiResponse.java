package com.vaultflow.common;

import lombok.Data;

@Data
public class ApiResponse<T> {
    private int code;
    private String errorCode;
    private String message;
    private T data;
    private long timestamp = System.currentTimeMillis();

    public static <T> ApiResponse<T> ok(T data) {
        ApiResponse<T> r = new ApiResponse<>();
        r.setCode(0);
        r.setMessage("ok");
        r.setData(data);
        return r;
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return fail(code, null, message);
    }

    public static <T> ApiResponse<T> fail(int code, String errorCode, String message) {
        ApiResponse<T> r = new ApiResponse<>();
        r.setCode(code);
        r.setErrorCode(errorCode);
        r.setMessage(message);
        return r;
    }
}
