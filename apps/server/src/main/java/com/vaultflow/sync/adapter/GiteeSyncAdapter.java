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
    private volatile String diagnostic = "";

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
        diagnostic = "";
        if (!properties.isConfigured("GITEE")) {
            diagnostic = "缺少仓库（owner/repo）或私人令牌";
            return false;
        }
        String apiRoot = root();
        String repo = properties.getGitee().getRepo();
        String branch = properties.getGitee().getBranch();
        if (apiRoot.toLowerCase(java.util.Locale.ROOT).contains(".git")) {
            diagnostic = "「API 地址」填成了仓库克隆地址（.git），应填 Gitee REST API 根地址 https://gitee.com/api/v5";
            return false;
        }
        if (!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+") || repo.endsWith(".git")) {
            diagnostic = "「仓库」应填 owner/repo（不带 https:// 与 .git），例如 gaoshuai0419/vault-flow；当前为 " + repo;
            return false;
        }
        try {
            String user = request("GET", URI.create(apiRoot + "/user?access_token=" + queryToken()), null);
            if (user == null || !user.contains("\"login\"")) {
                diagnostic = "API 地址无效或返回 404，请确认填写 https://gitee.com/api/v5（不是仓库克隆地址）";
                return false;
            }
            JsonNode userNode = objectMapper.readTree(user);
            String login = userNode.path("login").asText("");
            String displayName = userNode.path("name").asText("");
            String repoInfo = request("GET", URI.create(apiRoot + "/repos/" + repo + "?access_token=" + queryToken()), null);
            if (repoInfo == null || !repoInfo.contains("\"full_name\"")) {
                // Gitee 对无权访问或路径错误的私有仓库统一返回 404 Not Found Project
                String owner = repo.substring(0, repo.indexOf('/'));
                String repoName = repo.substring(repo.indexOf('/') + 1);
                String account = login.isBlank() ? "" : "当前令牌属于 Gitee 账号「" + login + "」；";
                // 常见坑：Gitee 仓库页头部显示的是昵称（name），但 API 的 owner 是空间地址（login）
                if (!login.isBlank() && (!login.equalsIgnoreCase(displayName))
                        && displayName.equalsIgnoreCase(owner)
                        && !login.equalsIgnoreCase(owner)) {
                    String expected = login + "/" + repoName;
                    String candidate = request("GET", URI.create(apiRoot + "/repos/" + expected + "?access_token=" + queryToken()), null);
                    if (candidate != null && candidate.contains("\"full_name\"")) {
                        diagnostic = "「仓库」填成了页面显示的昵称 " + repo + "，应填空间地址 " + expected
                                + "（Gitee 头部显示的 " + displayName + " 是昵称，不是仓库路径）。已按 " + expected + " 验证可访问，请改填后重新测试";
                        return false;
                    }
                }
                if (!login.isBlank() && !login.equalsIgnoreCase(owner)) {
                    diagnostic = "令牌所属账号与仓库所有者不一致：" + account
                            + "但填写的仓库属于「" + owner + "」。请改用 " + owner + " 账号生成的私人令牌（勾选 repo 权限），"
                            + "或把仓库改为 " + login + " 账号下的仓库";
                } else {
                    diagnostic = account + "读取不到私有仓库 " + repo
                            + "（无权限时 Gitee 统一返回 404）。请确认仓库名无误，且生成令牌时勾选 repo 权限后重新粘贴";
                }
                return false;
            }
            String defaultBranch = objectMapper.readTree(repoInfo).path("default_branch").asText("");
            if (!defaultBranch.isBlank() && !defaultBranch.equals(branch)) {
                diagnostic = "令牌与仓库可用；仓库默认分支为 " + defaultBranch + "，当前填写 " + branch
                        + "。如该分支不存在，请把分支改为 " + defaultBranch;
            } else {
                diagnostic = "令牌、仓库与分支校验通过";
            }
            return true;
        } catch (RuntimeException e) {
            diagnostic = "Gitee API 请求失败：" + e.getMessage();
            return false;
        } catch (java.io.IOException e) {
            diagnostic = "Gitee 仓库信息解析失败：" + e.getMessage();
            return false;
        }
    }

    @Override
    public String diagnostic() {
        return diagnostic;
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

    private String queryToken() {
        return URLEncoder.encode(token(), StandardCharsets.UTF_8);
    }

    private URI contentsUri(String key) {
        String encodedPath = Arrays.stream(key.split("/"))
                .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8))
                .collect(Collectors.joining("/"));
        String url = root() + "/repos/" + properties.getGitee().getRepo()
                + "/contents/" + encodedPath + "?access_token=" + queryToken();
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
