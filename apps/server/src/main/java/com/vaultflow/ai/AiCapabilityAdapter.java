package com.vaultflow.ai;

/**
 * BYOK AI 能力适配器（第 6 周）。
 * baseUrl / apiKey 由 AiService 从加密配置中解密后注入，适配器不持有任何真实密钥。
 */
public interface AiCapabilityAdapter {

    String capability();

    /** 图片字节流 → 结构化 Markdown 文本。 */
    String ocrToMarkdown(byte[] image, String mimeType, String model, String baseUrl, String apiKey);

    /** 音频字节流 → 转写文本。 */
    String transcribeAudio(byte[] audio, String mimeType, String model, String baseUrl, String apiKey);

    /** 对话补全（非流式；流式 SSE 在第 9 周接入）。 */
    String chat(String prompt, String model, String baseUrl, String apiKey);
}
