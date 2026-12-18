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

    /** 对话补全（非流式）。 */
    String chat(String prompt, String model, String baseUrl, String apiKey);

    /**
     * 流式对话（第 9 周）：逐块把文本增量回调给 consumer，返回完整文本。
     * systemPrompt 用于场景切换（总结/扩写/润色/翻译）；为空时不注入 system 消息。
     */
    String chatStream(String prompt, String systemPrompt, String model, String baseUrl,
                      String apiKey, java.util.function.Consumer<String> onDelta);
}
