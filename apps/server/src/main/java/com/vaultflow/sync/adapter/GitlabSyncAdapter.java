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
import java.util.Base64;

/** GitLab Repository Files API 适配器：笔记与 manifest 以 JSON 文件存放于指定项目。 */
@Component
public class GitlabSyncAdapter extends AbstractManifestSyncAdapter {

    private final SyncProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GitlabSyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        super(objectMapper, properties);
        this.properties = properties;
    }

    @Override
    public String providerType() {
        return "GITLAB";
    }

    @Override
    public boolean testConnection() {
        if (!properties.isConfigured("GITLAB")) return false;
        String body = request("GET", URI.create(root() + "/user"), null);
        return body != null && body.contains("\"username\"");
    }

    @Override
    protected String readText(String key) {
        String body = request("GET", fileUri(key, true), null);
        if (body == null) return null;
        try {
            JsonNode node = objectMapper.readTree(body);
            return new String(Base64.getDecoder().decode(node.path("content").asText("").replace("\n", "")), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("GitLab 文件内容解析失败", e);
        }
    }

    @Override
    protected void writeText(String key, String text) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("file_path", key);
        body.put("branch", properties.getGitlab().getBranch());
        body.put("content", text);
        body.put("commit_message", "sync: " + key);
        boolean exists = readText(key) != null;
        // GitLab：新建 POST，更新 PUT
        request(exists ? "PUT" : "POST", fileUri(key, false), json(body));
    }

    @Override
    protected void deleteText(String key) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("branch", properties.getGitlab().getBranch());
        body.put("commit_message", "sync delete: " + key);
        request("DELETE", fileUri(key, false), json(body));
    }

    private String root() {
        String configured = properties.getGitlab().getApiRoot();
        return configured == null || configured.isBlank() ? "https://gitlab.com/api/v4" : trimSlash(configured);
    }

    private URI fileUri(String key, boolean withRef) {
        String project = URLEncoder.encode(properties.getGitlab().getProject(), StandardCharsets.UTF_8);
        String path = URLEncoder.encode(key, StandardCharsets.UTF_8);
        String url = root() + "/projects/" + project + "/repository/files/" + path;
        if (withRef) url += "?ref=" + URLEncoder.encode(properties.getGitlab().getBranch(), StandardCharsets.UTF_8);
        return URI.create(url);
    }

    private String request(String method, URI uri, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("PRIVATE-TOKEN", properties.getGitlab().getToken() == null ? "" : properties.getGitlab().getToken())
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("GitLab 请求失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("GitLab 请求被中断", e);
        }
        if (response.statusCode() == 404) return null;
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("GitLab API " + response.statusCode() + ": " + response.body());
        }
        return response.body();
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
