package com.vaultflow.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/** OpenAI 兼容协议适配器（DeepSeek / Qwen / OpenAI 等）：LLM 对话、视觉 OCR、Whisper ASR。 */
@Component
public class OpenAiCompatibleAdapter implements AiCapabilityAdapter {

    private static final String CAPABILITY = "LLM/OCR/ASR";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final ObjectMapper mapper;
    private final HttpClient http;

    public OpenAiCompatibleAdapter(ObjectMapper mapper) {
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    @Override
    public String capability() {
        return CAPABILITY;
    }

    @Override
    public String ocrToMarkdown(byte[] image, String mimeType, String model, String baseUrl, String apiKey) {
        String safeMime = mimeType == null || mimeType.isBlank() ? "image/png" : mimeType;
        String dataUrl = "data:" + safeMime + ";base64," + Base64.getEncoder().encodeToString(image);
        ObjectNode text = mapper.createObjectNode();
        text.put("type", "text");
        text.put("text", "识别图片内容并输出 Markdown，只输出识别结果。");
        ObjectNode imageNode = mapper.createObjectNode();
        imageNode.put("type", "image_url");
        ObjectNode url = mapper.createObjectNode();
        url.put("url", dataUrl);
        imageNode.set("image_url", url);
        ArrayNode content = mapper.createArrayNode();
        content.add(text);
        content.add(imageNode);
        ObjectNode message = mapper.createObjectNode();
        message.put("role", "user");
        message.set("content", content);
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        ArrayNode messages = mapper.createArrayNode();
        messages.add(message);
        body.set("messages", messages);
        JsonNode json = postJson(baseUrl, "/chat/completions", apiKey, body);
        JsonNode choices = json.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) return "";
        JsonNode contentNode = choices.get(0).path("message").path("content");
        return contentNode.isMissingNode() ? "" : contentNode.asText();
    }

    @Override
    public String transcribeAudio(byte[] audio, String mimeType, String model, String baseUrl, String apiKey) {
        String boundary = "----VaultFlowBoundary" + System.currentTimeMillis();
        String filename = "audio" + extensionOf(mimeType);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try {
            writeAscii(body, "--" + boundary + "\r\n");
            writeAscii(body, "Content-Disposition: form-data; name=\"model\"\r\n\r\n");
            writeAscii(body, model + "\r\n");
            writeAscii(body, "--" + boundary + "\r\n");
            writeAscii(body, "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n");
            writeAscii(body, "Content-Type: " + (mimeType == null ? "audio/webm" : mimeType) + "\r\n\r\n");
            body.write(audio);
            writeAscii(body, "\r\n--" + boundary + "--\r\n");
        } catch (Exception e) {
            throw new IllegalStateException("语音请求体构造失败", e);
        }
        HttpRequest request = HttpRequest.newBuilder(uri(baseUrl, "/audio/transcriptions"))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        JsonNode json = send(request);
        JsonNode text = json.get("text");
        return text == null ? "" : text.asText();
    }

    @Override
    public String chat(String prompt, String model, String baseUrl, String apiKey) {
        ObjectNode message = mapper.createObjectNode();
        message.put("role", "user");
        message.put("content", prompt);
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        ArrayNode messages = mapper.createArrayNode();
        messages.add(message);
        body.set("messages", messages);
        JsonNode json = postJson(baseUrl, "/chat/completions", apiKey, body);
        JsonNode choices = json.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) return "";
        JsonNode content = choices.get(0).path("message").path("content");
        return content.isMissingNode() ? "" : content.asText();
    }

    @Override
    public String chatStream(String prompt, String systemPrompt, String model, String baseUrl,
                             String apiKey, java.util.function.Consumer<String> onDelta) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.put("stream", true);
        ArrayNode messages = mapper.createArrayNode();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            ObjectNode system = mapper.createObjectNode();
            system.put("role", "system");
            system.put("content", systemPrompt);
            messages.add(system);
        }
        ObjectNode message = mapper.createObjectNode();
        message.put("role", "user");
        message.put("content", prompt);
        messages.add(message);
        body.set("messages", messages);

        HttpRequest request = HttpRequest.newBuilder(uri(baseUrl, "/chat/completions"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        StringBuilder full = new StringBuilder();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("AI 流式接口返回 HTTP " + response.statusCode());
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) continue;
                    try {
                        JsonNode chunk = mapper.readTree(data);
                        JsonNode choices = chunk.path("choices");
                        if (!choices.isArray() || choices.isEmpty()) continue;
                        String delta = choices.get(0).path("delta").path("content").asText("");
                        if (!delta.isEmpty()) {
                            full.append(delta);
                            if (onDelta != null) onDelta.accept(delta);
                        }
                    } catch (Exception ignored) {
                        // 忽略无法解析的心跳/注释行
                    }
                }
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("AI 流式调用失败", e);
        }
        return full.toString();
    }

    private JsonNode postJson(String baseUrl, String path, String apiKey, ObjectNode body) {
        HttpRequest request = HttpRequest.newBuilder(uri(baseUrl, path))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        return send(request);
    }

    private JsonNode send(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("AI 接口返回 HTTP " + response.statusCode());
            }
            return mapper.readTree(response.body());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("AI 接口调用失败", e);
        }
    }

    private static URI uri(String baseUrl, String path) {
        String base = baseUrl == null || baseUrl.isBlank() ? "https://api.openai.com/v1" : baseUrl;
        return URI.create(trimSlash(base) + path);
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) throws Exception {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String extensionOf(String mimeType) {
        if (mimeType == null) return ".webm";
        if (mimeType.contains("wav")) return ".wav";
        if (mimeType.contains("mp3") || mimeType.contains("mpeg")) return ".mp3";
        if (mimeType.contains("ogg")) return ".ogg";
        if (mimeType.contains("m4a") || mimeType.contains("mp4")) return ".m4a";
        return ".webm";
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
