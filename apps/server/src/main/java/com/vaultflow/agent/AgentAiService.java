package com.vaultflow.agent;

import com.vaultflow.ai.AiService;
import com.vaultflow.ai.OpenAiCompatibleAdapter;
import com.vaultflow.ai.metering.AiMeteringInterceptor;
import org.springframework.stereotype.Service;

/**
 * Agent AI 调用门面：按双轨计费模式选择 BYOK 或官方托管，统一记录调用日志与扣减额度（第 12 周）。
 * 不改变第 6/9 周既有 BYOK 调用链，宿主模式仅在官方凭据已注入时启用。
 */
@Service
public class AgentAiService {

    private final AiService aiService;
    private final OpenAiCompatibleAdapter adapter;
    private final BillingService billing;
    private final HostedProvider hosted;
    private final UsageLogService usageLog;
    private final AiMeteringInterceptor metering;

    public AgentAiService(AiService aiService, OpenAiCompatibleAdapter adapter, BillingService billing,
                          HostedProvider hosted, UsageLogService usageLog, AiMeteringInterceptor metering) {
        this.aiService = aiService;
        this.adapter = adapter;
        this.billing = billing;
        this.hosted = hosted;
        this.usageLog = usageLog;
        this.metering = metering;
    }

    /** 调用 LLM（非流式），带计费与日志。 */
    public String chat(String userId, String prompt, String systemPrompt) {
        String mode = billing.resolveMode(userId, "LLM");
        long start = System.nanoTime();
        try {
            String result;
            String model;
            if (BillingService.MODE_HOSTED.equals(mode) && hosted.isConfigured()) {
                model = hosted.getModel();
                metering.before(userId, "LLM", AiMeteringInterceptor.estimateTokens(prompt), 0, 0);
                result = adapter.chat(withSystem(prompt, systemPrompt), model,
                        hosted.getBaseUrl(), hosted.getApiKey());
                metering.after(userId, AiMeteringInterceptor.estimateTokens(prompt),
                        AiMeteringInterceptor.estimateTokens(result), 0, 0);
            } else {
                model = "byok-default";
                result = systemPrompt == null || systemPrompt.isBlank()
                        ? aiService.chat(prompt, userId)
                        : aiService.chat(systemPrompt + "\n\n" + prompt, userId);
            }
            usageLog.record(userId, "LLM", mode, model, prompt, result, start);
            return result;
        } catch (RuntimeException e) {
            usageLog.recordFailure(userId, "LLM", mode, "unknown", start, e.getMessage());
            throw e;
        }
    }

    private static String withSystem(String prompt, String systemPrompt) {
        return systemPrompt == null || systemPrompt.isBlank()
                ? prompt : systemPrompt + "\n\n" + prompt;
    }
}
