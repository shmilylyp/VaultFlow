package com.vaultflow.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 官方托管模型凭据：仅环境变量注入，仓库内只保留占位默认值。 */
@Component
public class HostedProvider {

    @Value("${app.billing.hosted-base-url:}")
    private String baseUrl;
    @Value("${app.billing.hosted-api-key:}")
    private String apiKey;
    @Value("${app.billing.hosted-model:gpt-4o-mini}")
    private String model;

    public String getBaseUrl() { return baseUrl; }
    public String getApiKey() { return apiKey; }
    public String getModel() { return model; }

    public boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank() && apiKey != null && !apiKey.isBlank();
    }
}
