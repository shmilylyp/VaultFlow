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

/** GitHub Contents API 适配器：笔记与 manifest 以 JSON 文件形式存放在指定仓库。 */
@Component
public class GitHubSyncAdapter extends AbstractManifestSyncAdapter {

    private static final String API_ROOT = "https://api.github.com";

    private final SyncProperties properties;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public GitHubSyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        super(objectMapper, properties);
        this.properties = properties;
    }

    @Override
    public String providerType() {
        return "GITHUB";
    }

    @Override
    public boolean testConnection() {
        if (!properties.isConfigured()) return false;
        String body = request("GET", URI.create(API_ROOT + "/user"), null);
        return body != null && body.contains("\"login\"");
    }

    @Override
    protected String readText(String key) {
        String body = request("GET", contentsUri(key, true), null);
        if (body == null) return null;
        try {
            JsonNode node = objectMapper.readTree(body);
            String content = node.path("content").asText("");
            return new String(Base64.getMimeDecoder().decode(content), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("GitHub 文件内容解析失败", e);
        }
    }

    @Override
    protected void writeText(String key, String text) {
        String sha = existingSha(key);
        ObjectNode body = objectMapper.createObjectNode();
        body.put("message", "sync: " + key);
        body.put("content", Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
        body.put("branch", properties.getGithub().getBranch());
        if (sha != null) body.put("sha", sha);
        request("PUT", contentsUri(key, false), json(body));
    }

    @Override
    protected void deleteText(String key) {
        String sha = existingSha(key);
        if (sha == null) return;
        ObjectNode body = objectMapper.createObjectNode();
        body.put("message", "sync delete: " + key);
        body.put("sha", sha);
        body.put("branch", properties.getGithub().getBranch());
        request("DELETE", contentsUri(key, false), json(body));
    }

    private String existingSha(String key) {
        String body = request("GET", contentsUri(key, true), null);
        if (body == null) return null;
        try {
            return objectMapper.readTree(body).path("sha").asText(null);
        } catch (IOException e) {
            throw new IllegalStateException("GitHub 文件元信息解析失败", e);
        }
    }

    private URI contentsUri(String key, boolean withRef) {
        String encodedPath = Arrays.stream(key.split("/"))
                .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8))
                .collect(Collectors.joining("/"));
        String url = API_ROOT + "/repos/" + properties.getGithub().getRepo()
                + "/contents/" + encodedPath;
        if (withRef) {
            String ref = URLEncoder.encode(properties.getGithub().getBranch(), StandardCharsets.UTF_8);
            url += "?ref=" + ref;
        }
        return URI.create(url);
    }

    private String request(String method, URI uri, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + properties.getGithub().getToken())
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("GitHub 请求失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("GitHub 请求被中断", e);
        }
        if (response.statusCode() == 404) return null;
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("GitHub API " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }
}
