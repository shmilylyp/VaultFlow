package com.vaultflow.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/** BYOK AI 能力编排：配置加密落库、读取时解密，按 capability 分发到适配器。 */
@Service
public class AiService {

    private final AiProviderMapper mapper;
    private final CryptoService crypto;
    private final OpenAiCompatibleAdapter adapter;

    public AiService(AiProviderMapper mapper, CryptoService crypto, OpenAiCompatibleAdapter adapter) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.adapter = adapter;
    }

    public List<AiProviderConfig> list(String userId) {
        return mapper.selectList(new LambdaQueryWrapper<AiProviderConfig>()
                .eq(AiProviderConfig::getUserId, userId)
                .orderByDesc(AiProviderConfig::getIsDefault));
    }

    /** 保存配置：明文 API Key 仅在此处加密后立即丢弃，数据库只存密文。 */
    public AiProviderConfig save(String userId, String capability, String baseUrl,
                                 String apiKey, String modelName, boolean isDefault) {
        if (capability == null || !(capability.equals("LLM") || capability.equals("OCR") || capability.equals("ASR"))) {
            throw new IllegalArgumentException("capability 必须为 LLM / OCR / ASR");
        }
        if (isDefault) {
            List<AiProviderConfig> existing = mapper.selectList(new LambdaQueryWrapper<AiProviderConfig>()
                    .eq(AiProviderConfig::getUserId, userId)
                    .eq(AiProviderConfig::getCapability, capability));
            for (AiProviderConfig item : existing) {
                item.setIsDefault(false);
                mapper.updateById(item);
            }
        }
        AiProviderConfig config = new AiProviderConfig();
        config.setId(UUID.randomUUID().toString());
        config.setUserId(userId);
        config.setCapability(capability);
        config.setBaseUrl(baseUrl);
        config.setEncryptedApiKey(crypto.encrypt(apiKey));
        config.setModelName(modelName);
        config.setIsDefault(isDefault);
        mapper.insert(config);
        return config;
    }

    public void delete(String userId, String id) {
        AiProviderConfig config = mapper.selectById(id);
        if (config == null || !userId.equals(config.getUserId())) {
            throw new IllegalArgumentException("配置不存在");
        }
        mapper.deleteById(id);
    }

    public String ocr(byte[] image, String mimeType, String userId) {
        AiProviderConfig config = resolve(userId, "OCR");
        return adapter.ocrToMarkdown(image, mimeType, config.getModelName(),
                config.getBaseUrl(), requireKey(config));
    }

    public String asr(byte[] audio, String mimeType, String userId) {
        AiProviderConfig config = resolve(userId, "ASR");
        return adapter.transcribeAudio(audio, mimeType, config.getModelName(),
                config.getBaseUrl(), requireKey(config));
    }

    public String chat(String prompt, String userId) {
        AiProviderConfig config = resolve(userId, "LLM");
        return adapter.chat(prompt, config.getModelName(), config.getBaseUrl(), requireKey(config));
    }

    /** 场景 system prompt（第 9 周）：总结 / 扩写 / 润色 / 翻译 / 自由对话。 */
    public static String systemPrompt(String scene) {
        if (scene == null) return null;
        return switch (scene.toUpperCase(java.util.Locale.ROOT)) {
            case "SUMMARY" -> "你是一个笔记助理。请用简洁的 Markdown 总结用户给出的笔记内容，保留关键结论与待办。";
            case "EXPAND" -> "你是一个写作助理。请在保持原意与风格的前提下扩写用户给出的 Markdown 文本，补充细节与示例，直接输出 Markdown。";
            case "POLISH" -> "你是一个中文编辑。请润色用户给出的 Markdown 文本，使表达更清晰流畅，不改变原意，直接输出 Markdown。";
            case "TRANSLATE" -> "你是一个翻译助手。请把用户给出的文本翻译成通顺的自然语言（若为中文则译为英文，其他语言则译为中文），保留 Markdown 结构。";
            default -> null;
        };
    }

    /** 流式对话（第 9 周）：可按 providerId 选择具体模型，未指定则用默认 LLM。 */
    public String chatStream(String prompt, String scene, String providerId, String userId,
                             java.util.function.Consumer<String> onDelta) {
        AiProviderConfig config = providerId == null || providerId.isBlank()
                ? resolve(userId, "LLM") : resolveById(userId, providerId, "LLM");
        return adapter.chatStream(prompt, systemPrompt(scene), config.getModelName(),
                config.getBaseUrl(), requireKey(config), onDelta);
    }

    private AiProviderConfig resolveById(String userId, String id, String capability) {
        AiProviderConfig config = mapper.selectById(id);
        if (config == null || !userId.equals(config.getUserId()) || !capability.equals(config.getCapability())) {
            throw new IllegalArgumentException("AI 模型配置不存在或能力不匹配");
        }
        return config;
    }

    private AiProviderConfig resolve(String userId, String capability) {
        List<AiProviderConfig> configs = mapper.selectList(new LambdaQueryWrapper<AiProviderConfig>()
                .eq(AiProviderConfig::getUserId, userId)
                .eq(AiProviderConfig::getCapability, capability)
                .orderByDesc(AiProviderConfig::getIsDefault));
        if (configs.isEmpty()) {
            throw new IllegalArgumentException("尚未配置 " + capability + " 的 AI 提供者");
        }
        return configs.get(0);
    }

    private String requireKey(AiProviderConfig config) {
        String key = crypto.decrypt(config.getEncryptedApiKey());
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("API Key 解密失败，请重新配置");
        }
        return key;
    }
}
