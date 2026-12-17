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
