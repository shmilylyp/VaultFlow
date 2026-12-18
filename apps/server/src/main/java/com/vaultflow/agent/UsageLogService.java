package com.vaultflow.agent;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/** AI 调用日志 + 额度扣减统一入口（第 12 周）。 */
@Service
public class UsageLogService {

    private final ApiCallLogMapper logMapper;
    private final BillingService billing;

    public UsageLogService(ApiCallLogMapper logMapper, BillingService billing) {
        this.logMapper = logMapper;
        this.billing = billing;
    }

    /** 调用成功后记录：tokens 估算、延迟、扣减 HOSTED 额度。 */
    public void record(String userId, String capability, String mode, String model,
                       String input, String output, long startNanos) {
        long tokensIn = BillingService.estimateTokens(input);
        long tokensOut = BillingService.estimateTokens(output);
        ApiCallLog log = new ApiCallLog();
        log.setId(UUID.randomUUID().toString());
        log.setUserId(userId);
        log.setCapability(capability);
        log.setBillingMode(mode);
        log.setModel(model);
        log.setTokensIn((int) Math.min(tokensIn, Integer.MAX_VALUE));
        log.setTokensOut((int) Math.min(tokensOut, Integer.MAX_VALUE));
        log.setLatencyMs(Math.max(0, (System.nanoTime() - startNanos) / 1_000_000));
        log.setSuccess(true);
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);
        billing.consume(userId, capability, tokensIn + tokensOut);
    }

    /** 调用失败记录：不扣额度。 */
    public void recordFailure(String userId, String capability, String mode, String model,
                              long startNanos, String error) {
        ApiCallLog log = new ApiCallLog();
        log.setId(UUID.randomUUID().toString());
        log.setUserId(userId);
        log.setCapability(capability);
        log.setBillingMode(mode);
        log.setModel(model);
        log.setTokensIn(0);
        log.setTokensOut(0);
        log.setLatencyMs(Math.max(0, (System.nanoTime() - startNanos) / 1_000_000));
        log.setSuccess(false);
        log.setErrorMsg(error == null ? null : error.substring(0, Math.min(error.length(), 500)));
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);
    }
}
