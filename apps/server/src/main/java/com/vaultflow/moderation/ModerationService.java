package com.vaultflow.moderation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 内容安全审核网关（v1.3.0）：
 * - LOCAL：内置敏感词库 + 业务扩展词，零配置离线兜底，满足小程序提审最低要求；
 * - WECHAT：接入微信小程序 msg_sec_check v2（需 APP_MODERATION_WECHAT_APP_ID/SECRET），
 *   审核 AI 输入/输出、公开分享、评论与多平台发布草稿；
 * - NONE：仅自部署可信内网可关闭。
 * 本地私有笔记不做内容审查，避免侵犯用户数据主权。
 */
@Service
public class ModerationService {

    private static final int MAX_CHECK_LENGTH = 25000;

    private final String provider;
    private final String wechatAppId;
    private final String wechatSecret;
    private final boolean wechatFailClosed;
    private final String extraWords;
    private final String wordsFile;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final AtomicReference<TokenCache> tokenCache = new AtomicReference<>();
    private final Set<String> words;

    public ModerationService(
            @Value("${app.moderation.provider:LOCAL}") String provider,
            @Value("${app.moderation.wechat.app-id:}") String wechatAppId,
            @Value("${app.moderation.wechat.secret:}") String wechatSecret,
            @Value("${app.moderation.wechat.fail-closed:true}") boolean wechatFailClosed,
            @Value("${app.moderation.extra-words:}") String extraWords,
            @Value("${app.moderation.words-file:}") String wordsFile) {
        this.provider = provider == null ? "LOCAL" : provider.trim().toUpperCase(Locale.ROOT);
        this.wechatAppId = wechatAppId == null ? "" : wechatAppId.trim();
        this.wechatSecret = wechatSecret == null ? "" : wechatSecret.trim();
        this.wechatFailClosed = wechatFailClosed;
        this.extraWords = extraWords == null ? "" : extraWords;
        this.wordsFile = wordsFile == null ? "" : wordsFile.trim();
        this.words = loadWords();
        if ("WECHAT".equals(this.provider) && (this.wechatAppId.isEmpty() || this.wechatSecret.isEmpty())) {
            throw new IllegalStateException("app.moderation.provider=WECHAT 时必须配置 APP_MODERATION_WECHAT_APP_ID 与 APP_MODERATION_WECHAT_SECRET");
        }
    }

    public String provider() {
        return provider;
    }

    public boolean enabled() {
        return !"NONE".equals(provider);
    }

    /** 微信接入时输出必须整段审核后再下发，避免流式过程中泄露违规内容。 */
    public boolean requiresFullBufferBeforeStreaming() {
        return "WECHAT".equals(provider);
    }

    public ModerationResult check(String text, String scene) {
        if (!enabled() || text == null || text.isBlank()) {
            return ModerationResult.pass(provider);
        }
        String normalized = normalize(text);
        if (normalized.isEmpty()) return ModerationResult.pass(provider);

        String hits = localHits(normalized);
        if (!hits.isEmpty()) {
            return ModerationResult.block(provider, "LOCAL", "包含敏感内容：" + hits);
        }
        if ("WECHAT".equals(provider)) {
            return checkWeChat(text.length() > MAX_CHECK_LENGTH ? text.substring(0, MAX_CHECK_LENGTH) : text, scene);
        }
        return ModerationResult.pass(provider);
    }

    /** 审核失败即抛异常，供各业务入口一行接入。 */
    public void require(String text, String scene) {
        ModerationResult result = check(text, scene);
        if (!result.isPassed()) {
            throw new ContentModerationException(result.getReason(), result.getProvider(), result.getLabel());
        }
    }

    private String localHits(String normalized) {
        List<String> hits = new ArrayList<>();
        for (String word : words) {
            if (normalized.contains(word)) {
                hits.add(word.length() > 2 ? word.substring(0, 1) + "*" + word.substring(word.length() - 1) : word.charAt(0) + "*");
                if (hits.size() >= 3) break;
            }
        }
        return String.join("、", hits);
    }

    private ModerationResult checkWeChat(String text, String scene) {
        try {
            String token = accessToken();
            String endpoint = "https://api.weixin.qq.com/wxa/msg_sec_check?access_token=" + token;
            int wechatScene = switch (scene == null ? "OTHER" : scene.toUpperCase(Locale.ROOT)) {
                case "COMMENT" -> 2;
                case "SHARE", "PUBLISH" -> 3;
                case "AI_PROMPT", "AI_OUTPUT" -> 4;
                default -> 1;
            };
            String body = objectMapper.writeValueAsString(java.util.Map.of(
                    "openid", "vaultflow-server",
                    "scene", wechatScene,
                    "version", 2,
                    "content", text));
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = objectMapper.readTree(response.body());
            String suggest = root.path("result").path("suggest").asText("pass");
            String label = root.path("result").path("label").asText("");
            if ("block".equalsIgnoreCase(suggest) || "review".equalsIgnoreCase(suggest)) {
                return ModerationResult.block("WECHAT", label,
                        "内容安全审核未通过（" + (label.isBlank() ? "风险内容" : label) + "），请修改后再试");
            }
            if (root.hasNonNull("errcode") && root.get("errcode").asInt() != 0) {
                throw new IllegalStateException("微信内容安全接口错误 " + root.get("errcode").asInt() + ":" + root.path("errmsg").asText());
            }
            return ModerationResult.pass("WECHAT");
        } catch (Exception e) {
            if (wechatFailClosed) {
                return ModerationResult.block("WECHAT", "UNAVAILABLE", "内容安全服务暂不可用，请稍后重试");
            }
            return ModerationResult.pass("WECHAT");
        }
    }

    private synchronized String accessToken() throws Exception {
        TokenCache cached = tokenCache.get();
        if (cached != null && cached.expiresAt > System.currentTimeMillis()) return cached.token;
        String url = "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid="
                + wechatAppId + "&secret=" + wechatSecret;
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8)).GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode root = objectMapper.readTree(response.body());
        String token = root.path("access_token").asText("");
        if (token.isEmpty()) throw new IllegalStateException("获取微信 access_token 失败：" + root.path("errmsg").asText());
        long expiresIn = root.path("expires_in").asLong(7200);
        tokenCache.set(new TokenCache(token, System.currentTimeMillis() + Math.max(60, expiresIn - 300) * 1000L));
        return token;
    }

    private Set<String> loadWords() {
        Set<String> set = new LinkedHashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("moderation/sensitive-words.txt").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) set.add(normalize(line));
            }
        } catch (Exception ignored) {
            // 词库缺失时仍支持环境变量扩展词
        }
        for (String word : extraWords.split("[,，;；\\n]")) {
            String trimmed = normalize(word);
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        if (!wordsFile.isBlank()) {
            try (BufferedReader reader = java.nio.file.Files.newBufferedReader(
                    java.nio.file.Path.of(wordsFile), StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) set.add(normalize(line));
                }
            } catch (Exception ignored) {
                // 外部词表可选
            }
        }
        set.remove("");
        return set;
    }

    /** 归一化：小写、全角转半角、剔除空白与常用干扰符号，抵御简单拆字绕过。 */
    private static String normalize(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0xFF01 && c <= 0xFF5E) c = (char) (c - 0xFEE0);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    private record TokenCache(String token, long expiresAt) {
    }
}
