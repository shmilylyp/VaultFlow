package com.vaultflow.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.agent.BillingService;
import com.vaultflow.agent.HostedProvider;
import com.vaultflow.ai.metering.AiMeteringInterceptor;
import com.vaultflow.moderation.ModerationService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/** BYOK AI 能力编排：配置加密落库、读取时解密，按 capability 分发到适配器；前置计量拦截 + 后置用量统计。 */
@Service
public class AiService {

    private final AiProviderMapper mapper;
    private final CryptoService crypto;
    private final OpenAiCompatibleAdapter adapter;
    private final AiMeteringInterceptor metering;
    private final BillingService billing;
    private final HostedProvider hosted;
    private final ModerationService moderation;

    public AiService(AiProviderMapper mapper, CryptoService crypto, OpenAiCompatibleAdapter adapter,
                     AiMeteringInterceptor metering, BillingService billing, HostedProvider hosted,
                     ModerationService moderation) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.adapter = adapter;
        this.metering = metering;
        this.billing = billing;
        this.hosted = hosted;
        this.moderation = moderation;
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
        int pages = AiMeteringInterceptor.estimateOcrPages(image == null ? 0 : image.length);
        metering.before(userId, "OCR", 0, pages, 0);
        AiProviderConfig config = resolveOrHosted(userId, "OCR");
        String result = adapter.ocrToMarkdown(image, mimeType, config.getModelName(),
                config.getBaseUrl(), requireKey(config));
        metering.after(userId, 0, 0, pages, 0);
        return result;
    }

    public String asr(byte[] audio, String mimeType, String userId) {
        int seconds = AiMeteringInterceptor.estimateAsrSeconds(audio == null ? 0 : audio.length);
        metering.before(userId, "ASR", 0, 0, seconds);
        AiProviderConfig config = resolveOrHosted(userId, "ASR");
        String result = adapter.transcribeAudio(audio, mimeType, config.getModelName(),
                config.getBaseUrl(), requireKey(config));
        metering.after(userId, 0, 0, 0, seconds);
        return result;
    }

    public String chat(String prompt, String userId) {
        moderation.require(prompt, "AI_PROMPT");
        long estimate = AiMeteringInterceptor.estimateTokens(prompt);
        metering.before(userId, "LLM", estimate, 0, 0);
        AiProviderConfig config = resolveOrHosted(userId, "LLM");
        String result = adapter.chat(prompt, config.getModelName(), config.getBaseUrl(), requireKey(config));
        moderation.require(result, "AI_OUTPUT");
        metering.after(userId, estimate, AiMeteringInterceptor.estimateTokens(result), 0, 0);
        return result;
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

    /** 流式对话（第 9 周）：可按 providerId 选择具体模型，未指定则用默认 LLM；v1.3.0 增加内容安全审核。 */
    public String chatStream(String prompt, String scene, String providerId, String userId,
                             java.util.function.Consumer<String> onDelta) {
        moderation.require(prompt, "AI_PROMPT");
        long estimate = AiMeteringInterceptor.estimateTokens(prompt);
        metering.before(userId, "LLM", estimate, 0, 0);
        AiProviderConfig config = providerId == null || providerId.isBlank()
                ? resolveOrHosted(userId, "LLM") : resolveById(userId, providerId, "LLM");
        String result;
        if (moderation.requiresFullBufferBeforeStreaming()) {
            // 微信审核是整段接口：先收齐并审核通过再下发，避免先吐出违规片段
            StringBuilder buffer = new StringBuilder();
            result = adapter.chatStream(prompt, systemPrompt(scene), config.getModelName(),
                    config.getBaseUrl(), requireKey(config), buffer::append);
            moderation.require(result, "AI_OUTPUT");
            if (!buffer.isEmpty()) onDelta.accept(buffer.toString());
        } else {
            GuardedDelta guarded = new GuardedDelta(onDelta, moderation);
            result = adapter.chatStream(prompt, systemPrompt(scene), config.getModelName(),
                    config.getBaseUrl(), requireKey(config), guarded);
            guarded.flush();
        }
        metering.after(userId, estimate, AiMeteringInterceptor.estimateTokens(result), 0, 0);
        return result;
    }

    /** 流式增量审核：保留 24 字尾巴防止敏感词被切块绕过，逐段审核后再下发。 */
    private static final class GuardedDelta implements java.util.function.Consumer<String> {
        private static final int TAIL = 24;
        private final java.util.function.Consumer<String> downstream;
        private final ModerationService moderation;
        private final StringBuilder pending = new StringBuilder();

        GuardedDelta(java.util.function.Consumer<String> downstream, ModerationService moderation) {
            this.downstream = downstream;
            this.moderation = moderation;
        }

        @Override
        public void accept(String delta) {
            if (delta == null || delta.isEmpty()) return;
            pending.append(delta);
            if (pending.length() > TAIL) {
                String safe = pending.substring(0, pending.length() - TAIL);
                moderation.require(safe, "AI_OUTPUT");
                downstream.accept(safe);
                pending.delete(0, pending.length() - TAIL);
            }
        }

        void flush() {
            if (pending.isEmpty()) return;
            moderation.require(pending.toString(), "AI_OUTPUT");
            downstream.accept(pending.toString());
            pending.setLength(0);
        }
    }

    private AiProviderConfig resolveById(String userId, String id, String capability) {
        AiProviderConfig config = mapper.selectById(id);
        if (config == null || !userId.equals(config.getUserId()) || !capability.equals(config.getCapability())) {
            throw new IllegalArgumentException("AI 模型配置不存在或能力不匹配");
        }
        return config;
    }

    /** 优先 BYOK；无配置且官方托管凭据已注入时回退到托管轨道。 */
    private AiProviderConfig resolveOrHosted(String userId, String capability) {
        List<AiProviderConfig> configs = mapper.selectList(new LambdaQueryWrapper<AiProviderConfig>()
                .eq(AiProviderConfig::getUserId, userId)
                .eq(AiProviderConfig::getCapability, capability)
                .orderByDesc(AiProviderConfig::getIsDefault));
        if (!configs.isEmpty()) return configs.get(0);
        if (BillingService.MODE_HOSTED.equals(billing.resolveMode(userId, capability)) && hosted.isConfigured()) {
            AiProviderConfig fallback = new AiProviderConfig();
            fallback.setBaseUrl(hosted.getBaseUrl());
            fallback.setModelName(hosted.getModel());
            fallback.setEncryptedApiKey(crypto.encrypt(hosted.getApiKey()));
            return fallback;
        }
        throw new IllegalArgumentException("尚未配置 " + capability + " 的 AI 提供者，可在「AI 模型配置」填写自己的 BYOK Key");
    }

    private String requireKey(AiProviderConfig config) {
        String key = crypto.decrypt(config.getEncryptedApiKey());
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("API Key 解密失败，请重新配置");
        }
        return key;
    }
}
