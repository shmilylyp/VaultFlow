package com.vaultflow.ai.metering;

import org.springframework.stereotype.Component;

/**
 * AI 适配器前置计量拦截器：在 OpenAiCompatibleAdapter 调用之前校验额度，
 * 调用之后统一落每日用量表。BYOK 轨道只统计不拦截；HOSTED 轨道按套餐与加油包限额拦截。
 */
@Component
public class AiMeteringInterceptor {

    private final UsageMeterService meter;

    public AiMeteringInterceptor(UsageMeterService meter) {
        this.meter = meter;
    }

    public void before(String userId, String capability, long estimateTokens, int ocrPages, int asrSeconds) {
        meter.check(userId, capability, estimateTokens, ocrPages, asrSeconds);
    }

    public void after(String userId, long tokensIn, long tokensOut, int ocrPages, int asrSeconds) {
        meter.record(userId, tokensIn, tokensOut, ocrPages, asrSeconds);
    }

    public static long estimateTokens(String text) {
        return com.vaultflow.agent.BillingService.estimateTokens(text);
    }

    /** 图片按约 150KB/页估算 OCR 页数。 */
    public static int estimateOcrPages(int byteLength) {
        return Math.max(1, (int) Math.ceil(byteLength / 150_000.0));
    }

    /** 音频按约 16KB/秒估算 ASR 时长（最少 5 秒）。 */
    public static int estimateAsrSeconds(int byteLength) {
        return Math.max(5, (int) Math.ceil(byteLength / 16_000.0));
    }
}
