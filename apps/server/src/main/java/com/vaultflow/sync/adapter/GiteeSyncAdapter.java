package com.vaultflow.sync.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.sync.SyncProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.stream.Collectors;

/** Gitee Contents API 适配器：笔记与 manifest 以 JSON 文件存放于指定仓库。 */
@Component
public class GiteeSyncAdapter extends AbstractManifestSyncAdapter {

    private final SyncProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GiteeSyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        super(objectMapper, properties);
        this.properties = properties;
    }

    @Override
    public String providerType() {
        return "GITEE";
    }

    @Override
    public boolean testConnection() {
        if (!properties.isConfigured("GITEE")) return false;
        String body = request("GET", URI.create(root() + "/user?access_token=" + token()), null);
        return body != null && body.contains("\"login\"");
    }

    @Override
    protected String readText(String key) {
        String body = request("GET", contentsUri(key), null);
        if (body == null) return null;
        try {
            JsonNode node = objectMapper.readTree(body);
            return new String(Base64.getMimeDecoder().decode(node.path("content").asText("")), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Gitee 文件内容解析失败", e);
        }
    }

    @Override
    protected void writeText(String key, String text) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("message", "sync: " + key);
        body.put("content", Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
        body.put("branch", properties.getGitee().getBranch());
        body.put("access_token", token());
        String sha = existingSha(key);
        if (sha != null) body.put("sha", sha);
        request("POST", contentsUri(key), json(body));
    }

    @Override
    protected void deleteText(String key) {
        String sha = existingSha(key);
        if (sha == null) return;
        ObjectNode body = objectMapper.createObjectNode();
        body.put("message", "sync delete: " + key);
        body.put("sha", sha);
        body.put("branch", properties.getGitee().getBranch());
        body.put("access_token", token());
        request("DELETE", contentsUri(key), json(body));
    }

    private String existingSha(String key) {
        String body = request("GET", contentsUri(key), null);
        if (body == null) return null;
        try {
            return objectMapper.readTree(body).path("sha").asText(null);
        } catch (IOException e) {
            throw new IllegalStateException("Gitee 文件元信息解析失败", e);
        }
    }

    private String root() {
        String configured = properties.getGitee().getApiRoot();
        return configured == null || configured.isBlank() ? "https://gitee.com/api/v5" : trimSlash(configured);
    }

    private String token() {
        return properties.getGitee().getToken() == null ? "" : properties.getGitee().getToken();
    }

    private URI contentsUri(String key) {
        String encodedPath = Arrays.stream(key.split("/"))
                .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8))
                .collect(Collectors.joining("/"));
        String url = root() + "/repos/" + properties.getGitee().getRepo()
                + "/contents/" + encodedPath + "?access_token=" + token();
        return URI.create(url);
    }

    private String request(String method, URI uri, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Gitee 请求失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Gitee 请求被中断", e);
        }
        if (response.statusCode() == 404) return null;
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("Gitee API " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
