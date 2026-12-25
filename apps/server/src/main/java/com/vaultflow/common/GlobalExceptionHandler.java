package com.vaultflow.common;

import com.vaultflow.ai.metering.AiQuotaException;
import com.vaultflow.entitlement.EntitlementException;
import com.vaultflow.mail.EmailCodeService;
import com.vaultflow.moderation.ContentModerationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> badRequest(IllegalArgumentException e) {
        return ApiResponse.fail(400, e.getMessage());
    }

    @ExceptionHandler(EmailCodeService.MailUnavailableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> mailUnavailable(EmailCodeService.MailUnavailableException e) {
        return ApiResponse.fail(400, e.getMessage());
    }

    @ExceptionHandler(EntitlementException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ApiResponse<Void> entitlement(EntitlementException e) {
        return ApiResponse.fail(403, e.getMessage());
    }

    @ExceptionHandler(AiQuotaException.class)
    @ResponseStatus(HttpStatus.PAYMENT_REQUIRED)
    public ApiResponse<Void> aiQuota(AiQuotaException e) {
        return ApiResponse.fail(402, e.getMessage());
    }

    @ExceptionHandler(ContentModerationException.class)
    @ResponseStatus(HttpStatus.UNAVAILABLE_FOR_LEGAL_REASONS)
    public ApiResponse<Void> moderation(ContentModerationException e) {
        return ApiResponse.fail(451, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiResponse<Void> serverError(Exception e) {
        return ApiResponse.fail(500, "服务器内部错误");
    }
}
